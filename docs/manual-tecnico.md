# Manual técnico de configuración

Cómo montar, configurar, actualizar y mantener TizaPOS. Es para quien
administra el sistema: se supone que sabes de ordenadores, no que conozcas el proyecto.

> **Revisión:** 2026-12-31. Describe la **versión 0.11.0** (`versionCode` 19, base en el esquema 19), **pendiente de publicar**. La
> caja real tiene la 0.10.0 (`versionCode` 18, esquema 18) desde el 2026-12-31. Qué trae cada versión: [Versiones](versiones.md).
> Está contrastado con el código, pero **los comandos no se han ejecutado paso a paso, tal como están aquí, en un
> dispositivo**.

Qué hay en cada documento:

| Necesitas | Documento |
|---|---|
| Usar la app en el día a día | Manuales del [camarero](manuales/camareros.md) y del [encargado](manuales/encargado.md) |
| Montar la red, las impresoras y la app en un bar | [Manual de instalación](manuales/instalacion.md) |
| Regenerar los PDF de esos tres manuales | `python tools/manuales/generar_pdf.py` (necesita `pip install markdown` y Edge o Chrome) |
| Montarla, configurarla o actualizarla | Este manual |
| Algo ha fallado en el bar | [Runbook](runbook.md) |
| Saber qué trae cada versión | [Versiones](versiones.md) |
| Tocar el código | [Desarrollo](desarrollo.md) y [Arquitectura](arquitectura.md) |
| Detalle de impresoras, cajón y equipos | [Hardware](hardware.md) |

Si un documento y el código no coinciden, manda el código.
Los comandos son para PowerShell 7 en Windows 11, desde la raíz del repositorio. Lo que va
entre `<...>` es un marcador que sustituyes tú.

## Índice

1. [Antes de tocar nada](#1-antes-de-tocar-nada)
2. [Arquitectura en una página](#2-arquitectura-en-una-página)
3. [Hardware y requisitos](#3-hardware-y-requisitos)
4. [Red local y puertos](#4-red-local-y-puertos)
5. [Entorno de desarrollo](#5-entorno-de-desarrollo)
6. [Las dos apps: release y debug](#6-las-dos-apps-release-y-debug)
7. [Compilar](#7-compilar)
8. [Firma de release y custodia de la clave](#8-firma-de-release-y-custodia-de-la-clave)
9. [Primera instalación](#9-primera-instalación)
10. [Puesta en marcha inicial](#10-puesta-en-marcha-inicial)
11. [Impresoras ESC/POS y cajón](#11-impresoras-escpos-y-cajón)
12. [Comanderas](#12-comanderas)
13. [Permisos de Android, batería y arranque](#13-permisos-de-android-batería-y-arranque)
14. [Base de datos, cifrado y migraciones](#14-base-de-datos-cifrado-y-migraciones)
15. [Copias de seguridad y recuperación](#15-copias-de-seguridad-y-recuperación)
16. [Release a la tablet de producción](#16-release-a-la-tablet-de-producción)
17. [Actualizar las comanderas y protocolo LAN](#17-actualizar-las-comanderas-y-protocolo-lan)
18. [SumUp sandbox (solo debug)](#18-sumup-sandbox-solo-debug)
19. [Pruebas, CI y enlaces](#19-pruebas-ci-y-enlaces)
20. [Diagnóstico](#20-diagnóstico)
21. [Seguridad](#21-seguridad)
22. [VERI*FACTU (en desarrollo)](#22-verifactu-en-desarrollo)
23. [Ficheros CSV: la carta y los fichajes](#23-ficheros-csv-la-carta-y-los-fichajes)
24. [La carta en la web](#24-la-carta-en-la-web)

## 1. Antes de tocar nada

Todos los datos del bar (ventas, cierres, carta, personal, fiado, stock) viven **solo dentro de la
app real, en la tablet de la caja**. No hay servidor ni nube. Lo único que puede salir es la carta, hacia la web del bar
([sección 24](#24-la-carta-en-la-web)).

Sobre la tablet de producción, **nunca**:

| Nunca | Por qué |
|---|---|
| Desinstalar `es.laterraza.tpv` | Borra la base de datos con todas las ventas |
| `adb shell pm clear es.laterraza.tpv` o «Borrar datos» en Ajustes | Igual |
| `gradlew connectedAndroidTest` (o `connectedCheck`) con la tablet conectada | Instala y **desinstala** paquetes en todos los dispositivos conectados. Las pruebas del proyecto corren en la JVM y no lo necesitan |
| `gradlew uninstallAll`, `uninstallRelease` | Desinstalan |
| Instalar sobre la app real un APK de otra rama o con un esquema de base mayor | La base migra hacia delante y no hay vuelta atrás |
| Restablecer la tablet de fábrica | Se pierde la clave del Keystore: la base ya no se puede abrir |
| `git clean -x` en el repositorio | Borra los ficheros ignorados, incluidos el almacén de firma y `keystore.properties` |

Si algo parece exigir desinstalar la caja, para y lee
[Desinstalar y reinstalar](runbook.md#desinstalar-y-reinstalar).

## 2. Arquitectura en una página

Una sola app Android con dos roles, que se elige la primera vez que se abre:

- **Caja (Core)**: la tablet de la barra. Tiene la base de datos, cobra, imprime, abre el cajón y
  sirve una API HTTPS a las comanderas.
- **Comandera**: el móvil de un camarero. No tiene base de ventas; pide las cosas a la caja.

```mermaid
flowchart LR
    subgraph LAN["Wi-Fi / red local del bar"]
        M1["Móvil<br/>rol Comandera"]
        M2["Móvil<br/>rol Comandera"]
        subgraph T["Tablet de barra: rol Caja (Core)"]
            UI["Interfaz Compose"]
            SRV["Servidor HTTPS :8443<br/>Ktor + certificado propio"]
            REP["Reparto del APK :8080<br/>HTTP, solo 5 min a demanda"]
            COLA["Cola de impresión"]
            DB[("terraza.db<br/>Room + SQLCipher")]
        end
        PB["Impresora de barra<br/>Epson TM-m30III"]
        PC["Impresora de cocina<br/>(opcional)"]
    end
    CAJ["Cajón APG"]

    M1 -->|"HTTPS 8443"| SRV
    M2 -->|"HTTPS 8443"| SRV
    SRV -.->|"anuncio mDNS/NSD<br/>_laterraza._tcp"| M1
    M1 -.->|"HTTP 8080<br/>primera instalación"| REP
    UI --> DB
    SRV --> DB
    COLA --> DB
    COLA -->|"ESC/POS TCP 9100"| PB
    COLA -->|"ESC/POS TCP 9100"| PC
    PB -->|"RJ-11, pulso 24 V"| CAJ
```

El servicio no depende de internet. El detalle está en [Arquitectura](arquitectura.md) y en los
[ADR](adr/).

## 3. Hardware y requisitos

| Elemento | Requisito |
|---|---|
| Tablet de la caja | Android 8.0 o posterior (`minSdk` 26; la app compila para API 36). Siempre enchufada, idealmente con SAI |
| Móviles comandera | Android 8.0 o posterior, en el Wi-Fi del bar. Para emparejar por QR hacen falta Google Play Services (e internet la primera vez, para descargar el escáner); sin ellos se empareja con código |
| Impresora de barra | ESC/POS por red (TCP 9100). En uso: Epson TM-m30III |
| Impresora de cocina | Opcional, ESC/POS por red. Sin ella, todo sale por la impresora de caja |
| Cajón | Electromecánico, conectado por RJ-11 **a la impresora de caja**, no a la tablet. En uso: APG ECD330B |
| Router | Wi-Fi sin aislamiento de clientes, con reservas DHCP |
| Datáfono | Opcional. Sin conectar, la tarjeta se registra como cobro manual. Conectado: uno de Comercia con la InStore Payment REST API activada, en la misma Wi-Fi y con dirección reservada (sin probar aún con uno real) |
| PC de mantenimiento | Windows 11, JDK, Android SDK, cable USB |

Modelos, referencias y decisiones de compra: [Hardware](hardware.md).

## 4. Red local y puertos

| Puerto | Quién escucha | Quién conecta | Protocolo | Cuándo |
|---|---|---|---|---|
| 8443/TCP | Tablet (caja) | Comanderas | HTTPS con certificado autofirmado, fijado por huella en cada móvil | Mientras la app de la caja está en marcha |
| 8080/TCP | Tablet (caja) | Navegador del móvil | HTTP sin cifrar, ruta `/tizapos.apk` | Solo con **Gestión › Dispositivos › Repartir la app** abierto, 5 minutos como máximo |
| 9100/TCP | Impresoras | Tablet (caja) | ESC/POS en crudo | Al imprimir y en los sondeos de estado. El puerto es configurable por impresora |
| mDNS/NSD | Tablet (caja) | Comanderas | Servicio `_laterraza._tcp` | Sirve para que los móviles reencuentren la caja si cambia de IP |

Hacia internet solo hay una conexión de salida, y solo si se activa: HTTPS (443) de la tablet a la web del bar
([sección 24](#24-la-carta-en-la-web)). No necesita abrir nada en el router.

Configuración del router:

1. Reserva DHCP para la tablet de la caja y para cada impresora.
2. Tablet, móviles e impresoras en la **misma subred**. Desactiva el aislamiento de clientes
   (*AP isolation*) en esa red. No uses la red de invitados.
3. No abras ningún puerto hacia internet. Ninguno de estos servicios está pensado para eso.
4. Las impresoras solo admiten IP privada (`10.x`, `172.16-31.x`, `192.168.x`): la app valida la IP.

Comprobar desde el PC, conectado a la misma red:

```powershell
Test-NetConnection <ip-tablet> -Port 8443
Test-NetConnection <ip-impresora> -Port 9100
```

`TcpTestSucceeded : True` indica que el puerto responde.

## 5. Entorno de desarrollo

Versiones fijadas en [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) y
[`app/build.gradle.kts`](../app/build.gradle.kts). No subas una sin leer el
[ADR 0001](adr/0001-stack-tecnologico.md).

| Componente | Versión |
|---|---|
| JDK | 17 o posterior (bytecode 17; CI usa Temurin 21) |
| Gradle | 9.5.0, por el wrapper. No se instala |
| Android Gradle Plugin | 8.13.0 (**no** 9.x) |
| Kotlin / KSP | 2.2.20 / 2.2.20-2.0.4 |
| Android SDK | Plataforma API 36, más `platform-tools` (adb) y `build-tools` (apksigner) |
| Python | Solo para las herramientas de `tools/`. CI usa 3.12 |

Pasos:

1. Instala un JDK y el Android SDK (con Android Studio es lo más rápido).
2. Define las variables de usuario y abre una terminal nueva:

   ```powershell
   [Environment]::SetEnvironmentVariable('JAVA_HOME', '<ruta-al-jdk>', 'User')
   [Environment]::SetEnvironmentVariable('ANDROID_HOME', "$env:LOCALAPPDATA\Android\Sdk", 'User')
   ```

3. Comprueba:

   ```powershell
   & "$env:JAVA_HOME\bin\java.exe" -version
   & "$env:ANDROID_HOME\platform-tools\adb.exe" version
   ```

   El resto del manual escribe `adb` a secas; añade `platform-tools` al `PATH` o usa la ruta completa.

4. Clona y crea `local.properties` en la raíz (git lo ignora). La ruta va **con barras `/`**: con
   `\` el build falla.

   ```powershell
   git clone https://github.com/SADOCKDOG/tizapos-android.git
   cd tizapos-android
   "sdk.dir=$($env:ANDROID_HOME -replace '\\','/')" | Set-Content local.properties
   ```

   El comando crea el fichero de cero: no lo ejecutes si ya tienes uno con otras claves.

5. Verifica el entorno:

   ```powershell
   .\gradlew.bat :app:testDebugUnitTest
   ```

### Ramas y worktrees

Para trabajar en una rama sin mover la carpeta principal se usa un *worktree* de git. Van **dentro del repositorio**, en
`.claude/worktrees/<nombre>`, y no en carpetas al lado:

```powershell
git fetch origin
git worktree add .claude/worktrees/<nombre> -b <rama> origin/main
git worktree list
git worktree remove .claude/worktrees/<nombre>     # al terminar
```

- `git worktree remove` se niega si quedan cambios sin guardar, pero **los ficheros ignorados los borra sin avisar**:
  `local.properties`, `keystore.properties`, un `PRIVATE/` o un `.jks` que hayas copiado ahí. Sácalos antes.
- La carpeta se ignora en `.git/info/exclude`, que **no viaja con el repositorio**. En un clon nuevo, añade allí la línea
  `.claude/worktrees/`.
- Un worktree nuevo **no trae los ficheros ignorados**: ni `local.properties` ni `keystore.properties`. Sin el primero, el SDK
  sale de `ANDROID_HOME` y no hay claves de SumUp. Sin el segundo, la release sale **sin firmar**.
- `storeFile` se resuelve desde la raíz del worktree: si es una ruta relativa, ahí no encontrará el `.jks`.
- No lances dos Gradle a la vez.

## 6. Las dos apps: release y debug

Del mismo código salen dos apps que **pueden convivir en la misma tablet**, cada una con sus datos.

| | Release (la del bar) | Debug (la de pruebas) |
|---|---|---|
| `applicationId` | `es.laterraza.tpv` | `es.laterraza.tpv.debug` |
| Nombre visible | **TizaPOS** | **TizaPOS pruebas** |
| Fondo del icono | Azul | Morado |
| Firma | Clave propia del proyecto | Clave de depuración de cada PC |
| R8 (minificado) | Sí | No |
| Base recién creada | Sin carta ni mesas, salvo que exista `carta-sala.json` | Carta y sala de ejemplo, salvo que exista `carta-sala.json` |
| Arranca al encender la tablet | Sí (`ArranqueReceiver`, solo en el manifiesto de release) | No |
| Cobro integrado con tarjeta (SumUp sandbox) | No existe en el APK | Sí, si se compiló con las tres claves |
| Carpeta externa | `/sdcard/Android/data/es.laterraza.tpv/files/` | `/sdcard/Android/data/es.laterraza.tpv.debug/files/` |

### Cómo distinguirlas

Desde la 0.8.0, por el nombre y el color del icono.

> **Atención.** Una vez abiertas son iguales: dentro no sale ningún rótulo de «pruebas». Antes de la 0.8.0 también el
> nombre y el icono eran los mismos.

- Con adb, qué hay instalado y cuál está en pantalla:

  ```powershell
  adb shell pm list packages es.laterraza
  adb shell dumpsys activity activities | Select-String 'ResumedActivity'
  ```

  La línea de `ResumedActivity` lleva `es.laterraza.tpv/...` (real) o `es.laterraza.tpv.debug/...` (pruebas).
- Sin PC: por los datos (carta de ejemplo frente a la carta del bar). No es infalible.
- Recomendación: en el escritorio de la tablet deja solo el icono de la real, o mete el de
  pruebas en una carpeta rotulada.
- **No tengas las dos abiertas a la vez**: ambas usan el puerto 8443 y la segunda se queda sin
  comanderas. Ver [La caja real y la de pruebas a la vez](runbook.md#la-caja-real-y-la-de-pruebas-a-la-vez).

### Nombres internos que no cambian

La app se llamó «La Terraza TPV» hasta la 0.7.0. Estos nombres siguen siendo los de entonces **a propósito**:

| Nombre | Si se cambiara |
|---|---|
| `applicationId` y paquete `es.laterraza.tpv` | Android la vería como otra app: sin datos y sin móviles |
| `terraza.db`, y las claves y preferencias `terraza_…` | No se abriría la base, o se perderían el PIN y los emparejamientos |
| Cabecera `LTCOPIA` y extensión `.ltcopia` | No se abrirían las copias ya hechas |
| Anuncio `_laterraza._tcp`, prefijo `terraza:1` del QR y rutas `/lan/v1/…` | Los móviles con una versión anterior no encontrarían la caja |
| Alias `la-terraza` y certificado de la firma | Android rechazaría la actualización |
| Acción `es.laterraza.tpv.BORRAR_PIN` | Fallaría el procedimiento de olvido del PIN |

## 7. Compilar

```powershell
# App de pruebas
.\gradlew.bat :app:assembleDebug
# Resultado: app\build\outputs\apk\debug\app-debug.apk

# App del bar (necesita keystore.properties para salir firmada)
.\gradlew.bat :app:assembleRelease
# Resultado firmado:  app\build\outputs\apk\release\app-release.apk
# Sin firma:          app\build\outputs\apk\release\app-release-unsigned.apk  (no se puede instalar)
```

La versión está en `app/build.gradle.kts`, bloque `defaultConfig`: hoy `versionCode = 19`,
`versionName = "0.11.0"`. Se suben en cada versión que se publica: [sección 16](#16-release-a-la-tablet-de-producción).
En la app se ve en la barra de **Gestión** y, en el móvil, en la sala, bajo el nombre del camarero.

## 8. Firma de release y custodia de la clave

Android solo instala una actualización encima de una app si está firmada con **la misma clave**.
Perder la clave equivale a no poder actualizar la caja sin borrar sus datos.

El build lee `keystore.properties` de la raíz, con cuatro campos (`storeFile`, `storePassword`,
`keyAlias`, `keyPassword`). La plantilla es
[`keystore.properties.example`](../keystore.properties.example).

**Instalación ya existente** (lo normal): recupera el `.jks` y su contraseña de la copia de custodia,
colócalo en la ruta de `storeFile` y crea `keystore.properties` a partir de la plantilla. **No generes
una clave nueva.**

**Proyecto desde cero, sin ninguna caja instalada**: crea la clave una sola vez, siguiendo
[Desarrollo › Firmar release](desarrollo.md#firmar-release).

Comprobar la firma de un APK:

```powershell
$bt = Get-ChildItem "$env:ANDROID_HOME\build-tools" | Sort-Object Name | Select-Object -Last 1
& "$($bt.FullName)\apksigner.bat" verify --print-certs app\build\outputs\apk\release\app-release.apk
```

Custodia:

- El `.jks` y su contraseña, en **dos sitios fuera de este PC** (por ejemplo, un USB guardado y un
  gestor de contraseñas).
- Nunca en git, en chats, en correos ni en CI. `.gitignore` excluye `*.jks`, `*.keystore`,
  `keystore.properties` y `PRIVATE/`.
- Comprueba de vez en cuando que la copia de custodia firma de verdad.
- Si se pierde: [Se ha perdido la clave de firma](runbook.md#se-ha-perdido-la-clave-de-firma).

## 9. Primera instalación

Solo para una tablet **que no tiene la app**. Si ya la tiene, ve a la
[sección 16](#16-release-a-la-tablet-de-producción).

1. En la tablet: activa **Opciones de desarrollador** y **Depuración por USB**. En Xiaomi/MIUI,
   también «Instalar vía USB» y «Depuración USB (ajustes de seguridad)».
2. Pon bien la fecha, la hora y la zona horaria (Europe/Madrid), y conéctala al Wi-Fi del bar.
3. Conecta por USB, acepta la huella del PC en la tablet y comprueba que aparece:

   ```powershell
   adb devices
   ```

   Si hay más de un dispositivo o emulador, añade `-s <serie>` a **todos** los comandos `adb`.

4. Confirma que la app no está ya instalada (no debe salir `package:es.laterraza.tpv` a secas):

   ```powershell
   adb shell pm list packages es.laterraza
   ```

5. Instala la release firmada:

   ```powershell
   adb install app\build\outputs\apk\release\app-release.apk
   ```

6. Opcional, **antes de abrir la app**: si tienes la carta y la sala preparadas en un
   `carta-sala.json`, cópialo a la carpeta de la app.

   ```powershell
   adb shell mkdir -p /sdcard/Android/data/es.laterraza.tpv/files
   adb push <ruta-local>\carta-sala.json /sdcard/Android/data/es.laterraza.tpv/files/carta-sala.json
   ```

   Solo se lee mientras la base no tenga ningún producto ni ninguna zona con mesas. Un fichero no
   válido no carga nada a medias: la app muestra los errores. El formato está en
   `app/src/main/java/es/laterraza/tpv/data/seed/FicheroCarta.kt`.

7. Sigue con la [puesta en marcha](#10-puesta-en-marcha-inicial).

### Sin estrenar, y el bar de ejemplo

Una caja está **sin estrenar** si no hay PIN del encargado, ni productos, ni zonas con mesas, ni ventas, Z, fiado o registros
fiscales, ni nada en el Registro salvo apagados, ni una copia lista para entrar. Se calcula en cada arranque (`SinEstrenar`); no se guarda. Solo entonces sale **¿Cómo quieres empezar?** y se puede
importar una copia sin PIN. Con `carta-sala.json` no sale: la caja ya tiene carta.

El **ejemplo** es una base normal con la fila `demo_mode = 1` en `settings`, que se escribe la primera, en la misma transacción
que lo demás. De ella salen la banda, el aviso de los papeles (en `ColaImpresion.documento` y en la hoja de prueba) y el permiso para borrarlo. Los datos están en `app/src/main/assets/demo/`.

**Borrar la demostración** es lo único de la app que elimina una base. Lo comprueba dos veces, la segunda en la propia base, justo
antes: sin `demo_mode = 1` no toca nada. Olvida el PIN, deja una orden (`no_backup/borrar-demostracion`) y reinicia; la base se
borra al arrancar, antes de que nada la abra. Mientras exista la orden la app no abre ninguna base: si se corta, termina en
el siguiente arranque. Conserva el rol, la clave de la base y el certificado. **No escribas nunca esa fila a mano en la base de un bar.**

## 10. Puesta en marcha inicial

En la tablet, por este orden:

1. **Elegir rol.** Abre la app y pulsa **Caja (Core)** → **Usar como caja**. El rol no se puede
   cambiar después desde la app. (Una instalación que ya tiene base de datos no pregunta.)
2. **Permiso de notificaciones** (Android 13 o posterior): aceptar.
3. **¿Cómo quieres empezar?** Para un bar nuevo, **Empezar de cero**. Lo demás:
   [Sin estrenar, y el bar de ejemplo](#sin-estrenar-y-el-bar-de-ejemplo). Después, el **PIN del encargado**.
   De 4 a 6 cifras. Si se olvida: [Olvido del PIN](runbook.md#olvido-del-pin-del-encargado).
4. **Gestión › Datos del bar.** Nombre comercial, titular, NIF, dirección y teléfono. El NIF y el
   titular son obligatorios. La pantalla enseña cómo sale en el ticket. Hazlo antes de la primera venta.
5. **Gestión › Impresoras.** Ver [sección 11](#11-impresoras-escpos-y-cajón).
6. **Gestión › Sala.** Zonas, mesas (de una en una o con **Nueva serie**) y, en **Puestos**, la
   impresora principal y la de respaldo de cada puesto. La zona de barra, sin mesas, se crea sola.
7. **Gestión › Stock**, antes que la carta: desde la 0.5.0 un producto nuevo de la carta **no se guarda sin su referencia
   a inventario**. Da de alta los productos de inventario o cárgalos con **Más › Importar géneros**
   ([cómo](runbook.md#importar-géneros-de-una-vez)); después, el [recuento](runbook.md#hacer-un-recuento) y los
   [costes](runbook.md#el-coste-medio-cuánto-cuesta-lo-que-hay), en ese orden.
8. **Gestión › Carta.** Familias, productos con su IVA, puesto, pase, formatos con precio y referencia a inventario
   ([cómo](runbook.md#dar-de-alta-un-producto-en-la-carta)). Lo que entra con `carta-sala.json` llega sin referencia: se
   vende igual y sale en «Sin referencia (n)». Revisa también **Gestión › Calendario** (franjas de Comidas y Cenas, que
   deciden qué se ofrece con y sin cocina).
9. **Gestión › Personal.** Da de alta a cada empleado con su PIN.
10. **Gestión › Permisos.** Revisa qué puede hacer cada rol. Ver
    [Interruptores de Permisos](runbook.md#interruptores-de-gestión--permisos).
11. **Gestión › Dispositivos.** Emparejar los móviles: [sección 12](#12-comanderas).
12. **Gestión › Copias.** Fija la contraseña de las copias, apúntala fuera de la tablet y exporta
    la primera copia: [sección 15](#15-copias-de-seguridad-y-recuperación).
13. **Prueba de extremo a extremo**, avisando antes a quien esté en el bar porque imprime papel
    y puede abrir el cajón: abrir caja, abrir una mesa desde un móvil, enviar una comanda y ver
    que sale por su impresora. Un cobro en la app real **es una venta real**, con su número de
    ticket: haz las pruebas de cobro en la app de pruebas.

Para cobrar tiene que haber una **caja abierta** (turno). Ver
[Abrir la caja](runbook.md#abrir-la-caja).

## 11. Impresoras ESC/POS y cajón

**Gestión › Impresoras › Añadir impresora.**

| Campo | Valor |
|---|---|
| Nombre | El que la identifique, p. ej. «Barra» |
| IP | La reservada en el router. Solo IPv4 privada |
| Puerto | 9100 salvo que la impresora diga otra cosa |
| Columnas | 48 o 42 para papel de 80 mm, 40 para matricial de 76 mm, 33 para rollo de 58 mm |
| Tiene cajón | Sí en la impresora a la que va enchufado el RJ-11 |

Después:

1. **Usar para caja** en la impresora de la barra: es la que saca tickets, precuentas, cierres y
   abre el cajón.
2. **Imprimir de prueba** en cada impresora. Comprueba acentos, `ñ` y `€`, que las líneas no se
   parten y que corta. Si no cuadra el ancho, cambia **Columnas**.
3. **Gestión › Sala › Puestos**: principal y respaldo de cada puesto. Un puesto sin principal
   imprime en la de caja. Principal y respaldo no pueden ser la misma.
4. Prueba la apertura del cajón desde la app (avisando antes: se abre de verdad).

Notas:

- La codificación es PC858 (`ESC t 19`) y el pulso del cajón `ESC p 0 25 250`; están en el código,
  no se configuran. Detalle y ajuste del rollo de 58 mm en [Hardware](hardware.md).
- Si la impresora no contesta, cada trabajo se intenta 3 veces (0 s, 2 s, 5 s). Si contesta que no tiene papel, que la tapa
  está abierta o que hay un error, se espera hasta 2 minutos a que se arregle. Después queda **caída**: las comandas salen por
  la de respaldo del puesto, si la hay, y lo que no sale queda en **Tickets › Sin imprimir**.
- **Sondeo.** El estado se consulta al arrancar la app y, después, cada 30 s, pero solo el de las impresoras que lo
  necesitan. No imprime nada:
  - Las **caídas**: si responden que están listas, dejan de estarlo y vuelven a recibir trabajos.
  - Las que **no estaban listas** sin haber caído (apagada al abrir la app, sin papel, tapa abierta): solo se pone al día su
    aviso, no cambia por dónde sale nada. A la que tiene algo por imprimir no se le pregunta, para no chocar con el envío.

  A una impresora que está lista no se la sondea: si se apaga, se sabrá al imprimir. El código está en
  `application/impresion/ColaImpresion.kt`.
- Averías: [La impresora no imprime](runbook.md#la-impresora-no-imprime) y
  [El cajón no abre](runbook.md#el-cajón-no-abre).

## 12. Comanderas

Requisitos: la caja en marcha, el móvil en el Wi-Fi del bar y el empleado dado de alta con PIN.

1. **Instalar la app en el móvil.** En la tablet, **Gestión › Dispositivos › Repartir la app**; en
   el móvil, abrir el QR o el enlace `http://<ip-tablet>:8080/tizapos.apk`. Los avisos de Android
   y de Play Protect están paso a paso en
   [Instalar la app en un móvil nuevo](runbook.md#instalar-la-app-en-un-móvil-nuevo).
   La tablet reparte **el APK que tiene instalado**: hazlo desde la app real. **No copies el APK a
   Descargas ni a ninguna carpeta de la tablet**: primero se instala en la caja (por USB, encima, como
   en la [sección 16](#16-release-a-la-tablet-de-producción)) y es la caja la que reparte lo instalado.
2. En el móvil, abrir la app y elegir **Comandera**.
3. **Emparejar.** En la tablet, **Gestión › Dispositivos › Emparejar comandera**, nombre del móvil,
   empleado por defecto, **Mostrar QR**.
   - Con cámara: escanear el QR.
   - Sin cámara: **Emparejar con código**, escribir dirección y código, y **comparar la huella** que
     enseña el móvil con la de la tablet antes de confirmar.
4. En la tablet, **Aceptar** la solicitud.
5. En el móvil, elegir al camarero y poner su PIN.

El código caduca a los 5 minutos y sirve una vez. Para dar de baja un móvil:
**Gestión › Dispositivos › Revocar**. Si se reinstala la caja o se restaura en otra tablet, hay
que **volver a emparejar todos los móviles**.

Más casos: [Comanderas en el runbook](runbook.md#comanderas).

## 13. Permisos de Android, batería y arranque

Permisos declarados en `app/src/main/AndroidManifest.xml`:

| Permiso | Para qué | ¿Hay que hacer algo? |
|---|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Red local: servidor, cliente e impresoras. Y el envío de la carta a la web, si se activa | No |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Mantener el servidor de comanderas vivo con la pantalla apagada | No |
| `POST_NOTIFICATIONS` | Notificación de la caja | **Aceptarlo** en Android 13+ |
| `RECEIVE_BOOT_COMPLETED` | Arranque al encender (solo tiene efecto en release) | No |
| `REQUEST_INSTALL_PACKAGES` | Que la comandera pueda instalar la actualización, **después de que se confirme en Android** | En cada móvil, permitir «instalar aplicaciones desconocidas» para la app |

No pide cámara ni almacenamiento: el QR lo lee el escáner de Google Play Services y las copias se
guardan con el selector de archivos de Android.

Ajustes recomendados en la tablet de la caja (dependen del fabricante):

- Batería de la app **sin restricciones** y, si existe, «inicio automático» permitido.
- Actualizaciones automáticas del sistema fuera del horario de servicio.
- Tablet siempre enchufada. La app avisa en la Sala si hay turno abierto y está desenchufada.

Comportamiento del arranque:

- Al encender la tablet, la app real levanta el servidor y muestra «Toca para abrir la caja». Si
  hay PIN o patrón de bloqueo, **no ocurre hasta desbloquearla**.
- **No arranca sola** después de actualizar la app ni después de «Forzar detención»: hay que abrirla.
- Prueba obligatoria tras la instalación: reiniciar la tablet, desbloquearla, ver la notificación
  **sin abrir la app** y comprobar que un móvil conecta.

Ver [El Core está apagado o colgado](runbook.md#el-core-está-apagado-o-colgado).

## 14. Base de datos, cifrado y migraciones

- Fichero `terraza.db`, en el almacenamiento privado de la app. Room 2.7.1 sobre SQLCipher 4.6.1.
- La clave son 32 bytes aleatorios generados en la primera apertura y guardados cifrados con una
  clave AES-GCM del **Android Keystore**, que no se puede exportar
  (`data/db/PassphraseManager.kt`).
- Consecuencia: **copiar `terraza.db` a otro aparato no sirve de nada**. La única copia útil es la
  que exporta la app (`.ltcopia`).
- `android:allowBackup="false"`: la copia de Google no incluye la app.
- **Esquema actual: versión 19** (`data/db/PosDatabase.kt`), con 18 migraciones encadenadas, de 1 → 2 a 18 → 19, en
  `data/db/Migraciones.kt` y los esquemas exportados en `app/schemas/`.
- Las migraciones se aplican solas al abrir la app actualizada. No hay
  `fallbackToDestructiveMigration()`: si falta una migración, la app no abre antes que borrar datos.
- **No hay vuelta a un esquema anterior.** Antes de instalar una release que sube el esquema, copia
  exportada y fuera de la tablet.
- Regla al desarrollar: subir `version` exige su migración, su esquema exportado y su caso en
  `MigracionTest` (se ejecuta en `testDebugUnitTest`). Ver [Modelo de datos](modelo-datos.md).

| Esquema | Qué añadió |
|---|---|
| 1 | Carta, sala, cuentas y ventas |
| 2 y 3 | Gestión de la carta (franjas, agotados, ajustes) y nombres de formato maestros |
| 4, 5 y 6 | Nombre de la mesa en la cuenta, datos del bar y emisor de cada venta, y baja de pases |
| 7 | Impresoras y cola de impresión |
| 8 | Comanderas emparejadas |
| 9 | Turno de caja, arqueo y cierre Z |
| 10 | Fichaje y vigencia de los empleados |
| 11 y 12 | Fiado, y su pago con justificante |
| 13, 14 y 15 | Productos de stock y su libro, referencias a inventario (escandallos), mermas y recuentos |
| 16 y 17 | Número de operación de la tarjeta manual e intentos de cobro integrado |
| 18 (desde la 0.4.0) | Familias, proveedores y ubicaciones del stock, rendimiento, detalle del consumo (en uso desde la 0.7.0, solo para los lotes elaborados) y el disparador de venta única |
| 19 (desde la 0.11.0) | Descripción, «Fuera de carta» y «Alérgenos revisados» en los productos, «Se ve en la web» en las familias y `daily_offers`, los platos fuera de carta que se ofrecen hoy |

Las versiones 0.4.1 a 0.10.0 **no cambian el esquema**. Detalle del 19:
[modelo de datos](modelo-datos.md#carta-en-la-web-y-fuera-de-carta-versión-19-de-la-base).

### El disparador de venta única, y por qué no es un índice

`tr_stock_movements_venta_unica` (constante `SQL_VENTA_UNICA`) rechaza un segundo apunte `VENTA` de la misma venta y el mismo
producto de stock, para que una venta no se descuente dos veces. Solo mira los apuntes nuevos.

Lo natural sería un índice único parcial (`... WHERE kind = 'VENTA'`), pero **impediría abrir la base**. Al acabar de migrar,
Room compara las tablas, las columnas y los índices reales con los declarados en `@Entity`; si sobra o falta un índice, da la
migración por mala y la app no abre. `@Entity` no sabe declarar índices parciales, así que no hay forma de que coincidan. Los
disparadores no los compara.

Reglas para quien toque el esquema:

- **Ningún índice creado a mano que no esté en `@Entity`**, tampoco «solo para ir más rápido».
- Copia los `CREATE` del `createSql` del esquema exportado.
- Lo que Room no conoce (el disparador y las filas de serie de familias y ubicaciones) hay que ponerlo en **dos sitios**: la
  migración, para las bases que ya existen, y `PosDatabase.ESTADO_INICIAL`, para las nuevas.

## 15. Copias de seguridad y recuperación

No hay copia automática. La hace el encargado desde la app.

**Exportar** (se puede en pleno servicio):

1. **Gestión › Copias**. La primera vez, fijar la contraseña (mínimo 8 caracteres) y **apuntarla
   fuera de la tablet**. No se puede recuperar.
2. **Exportar copia** y elegir destino en el «Guardar como» de Android: Drive o un pendrive. Se
   propone `tizapos-copia-AAAA-MM-DD-HHMM.ltcopia`. Las de antes de la 0.8.0 empiezan por `laterraza-copia-` y se importan igual.
3. Comprobar que el fichero está en el destino. Si es Drive, que ha terminado de subir.

Frecuencia: como mínimo semanal (la app avisa en el cierre Z si han pasado más de 7 días) y
**siempre antes de actualizar la app**.

El `.ltcopia` contiene la base entera, cifrada con esa contraseña, con una cabecera en claro que
indica formato y versión de esquema.

> **La cabecera no lleva la versión de la app, solo el esquema.** Una copia hecha con la 0.6.0 (esquema 18) la acepta sin
> avisar una 0.4.x o una 0.5.x, pero esas versiones no entienden los apuntes «Coste cambiado» y no pueden leer el libro de
> esos productos. Impórtala siempre con la 0.6.0 o una posterior. Lo mismo pasa con una copia de la **0.7.0**: la 0.6.0 y las
> anteriores no conocen los apuntes `PRODUCCION` («Elaboración»). Impórtala con la 0.7.0 o una posterior.

**Recuperación si se pierde o se rompe la tablet:**

1. Tablet nueva: [primera instalación](#9-primera-instalación) con la misma release o una posterior
   (una copia de un esquema más nuevo que la app se rechaza; el resto no se avisa). No copies `carta-sala.json`.
2. Abrir, **Caja (Core)**, crear el PIN del encargado. **No hagas ninguna venta**: solo se puede
   importar en una caja sin ventas, sin cierres Z, sin fiado y sin registros fiscales.
3. **Gestión › Copias › Importar copia**, fichero y contraseña.
4. Escribir los **últimos números emitidos** de ticket, Z y justificante, para no repetir numeración.
   **El último papel impreso no siempre es el último emitido**: la caja asigna el número antes de
   imprimir, y puede haber un cobro cuyo papel no llegó a salir. Acredítalos con el historial
   (**Tickets**, los cierres, los justificantes) y con lo pendiente de imprimir, si todavía lo tienes.
   **Si no puedes acreditarlos, no los adivines**: consulta antes de importar. Un número repetido es peor
   que un hueco en la numeración, aunque el hueco habrá que poder explicarlo. Los rangos que enseña el
   Registro ayudan a conciliar, pero no reconstruyen las operaciones perdidas.
   Después **Importar** y esperar a que la app se reinicie.
   Tras el reinicio, **antes de operar**, comprueba en **Gestión › Registro** el evento **Copia
   importada** y que están los datos esperados (carta, personal, último ticket). Que la app se reinicie
   por sí sola no confirma que la restauración haya salido bien.
5. Reservar en el router la IP de la tablet nueva, revisar impresoras, **emparejar otra vez todos
   los móviles** y exportar una copia nueva.

Lo posterior a la última copia se pierde. El procedimiento completo, con los mensajes de error:
[Restaurar una copia en una tablet nueva](runbook.md#restaurar-una-copia-en-una-tablet-nueva).

## 16. Release a la tablet de producción

La caja no se actualiza sola: se instala por USB, **encima**, y fuera del horario de servicio.

### Preparar la versión

En la rama del cambio, antes de fusionar:

1. Sube `versionCode` (siempre, de uno en uno) y `versionName` en `app/build.gradle.kts`.
2. Escribe la nota de la versión en [Versiones](versiones.md), en lenguaje del bar, y di si cambia la base.
3. Añade su fila a la tabla de [Publicar una versión nueva](runbook.md#publicar-una-versión-nueva): versión, `versionCode`,
   commit de `main` y qué trae. El commit se conoce al fusionar: complétalo después.
4. Abre la PR contra `main` y espera la [CI](#19-pruebas-ci-y-enlaces) en verde. GitHub no bloquea la fusión: no fusiones en
   rojo.
5. Ya en `main`, compila la release firmada en el PC ([sección 7](#7-compilar)) y comprueba la firma
   ([sección 8](#8-firma-de-release-y-custodia-de-la-clave)). CI no la fabrica.
6. Si la versión sube el esquema, [ensáyala en el emulador](#ensayo-en-el-emulador).
7. Guarda el instalable validado en `PRIVATE/versiones/` como `tizapos-<versionName>-<commit>.apk`. Esa carpeta está fuera
   de git: es el APK que se vuelve a instalar si hace falta y el punto de partida del siguiente ensayo.

### Ensayo en el emulador

**Obligatorio si cambia el esquema.** Las pruebas de la JVM y la app de pruebas no bastan: hay que instalar el **APK release
candidato, firmado, encima de la versión que tiene la caja**, con la base cifrada y datos ficticios.

```powershell
adb devices                                                     # el emulador sale como emulator-5554 o parecido
adb -s <emulador> install PRIVATE\versiones\<apk-de-la-versión-instalada-en-la-caja>
# Abrir, elegir Caja, crear el PIN y meter datos inventados: carta, stock, una venta cobrada y un cierre
adb -s <emulador> install -r app\build\outputs\apk\release\app-release.apk
# Abrir otra vez y comprobar que arranca y que está todo
```

Usa siempre `-s <emulador>`, y mejor con la tablet desconectada. No metas ahí una copia del bar.

### Antes

- [ ] El cambio está fusionado en `main` y la CI está en verde.
- [ ] Estás en `main`, al día y sin cambios locales en el código (`git status`).
- [ ] `versionCode` es mayor que el instalado, y la nota y la fila del runbook están escritas.
- [ ] Sabes si la versión sube el esquema de la base y, si lo sube, el ensayo en el emulador ha salido bien.
- [ ] Tienes identificado el APK exacto que vas a instalar: paquete, versión, certificado y huella (hash).
- [ ] Pruebas en verde en local:

  ```powershell
  .\gradlew.bat :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug
  ```

- [ ] Release compilada, y `apksigner verify --print-certs` da **el mismo certificado** que la versión anterior.
- [ ] Sin cuentas abiertas y caja cerrada (Z hecho). Mira **Tickets › Sin imprimir**, pero ojo: solo
      enseña los trabajos que **fallaron hoy**, no todo lo pendiente. Lo que no se vea ahí también puede
      salir por la impresora al arrancar: avisa en el bar antes.
- [ ] **Copia `.ltcopia` exportada hoy**, fuera de la tablet, y su contraseña a mano.
- [ ] Anotado el último ticket, el último Z y la versión instalada:

  ```powershell
  adb shell dumpsys package es.laterraza.tpv | Select-String 'versionCode|versionName|lastUpdateTime'
  ```

- [ ] App de pruebas cerrada en la tablet.

### Instalar

```powershell
adb devices                     # solo la tablet de la caja; si hay más, usa -s <serie>
adb install -r app\build\outputs\apk\release\app-release.apk
```

`-r` reinstala conservando los datos. **No copies el APK a la tablet** para abrirlo desde el almacenamiento:
se instala con `adb install -r`, y es lo instalado lo que después reparte la caja a los móviles. Si adb contesta `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (firma
distinta) o `INSTALL_FAILED_VERSION_DOWNGRADE`, **para**: corrige el APK. La solución nunca es
desinstalar.

### Después

- [ ] **Abrir la app a mano** (tras actualizar no arranca sola) e identificarse.
- [ ] `versionName`, `versionCode` y `lastUpdateTime` son los nuevos (mismo comando `dumpsys` de arriba).
- [ ] Están la carta, las mesas, el personal y el historial: el último ticket y el último Z son los anotados.
- [ ] **Gestión › Fiscal › Comprobar la cadena** dice que está bien.
- [ ] **Gestión › Impresoras**: estado correcto. Prueba de impresión, avisando antes.
- [ ] Un móvil conecta, pide PIN y ve la sala.
- [ ] Reinicio de la tablet: la notificación sale sola tras desbloquear.
- [ ] Copia nueva exportada con la versión nueva.
- [ ] Al pasar a la 0.6.0: [lo que se ve nada más actualizar](runbook.md#nada-más-actualizar-a-la-060) (productos «Sin
      coste» y costes puestos a mano que hay que revisar).
- [ ] Al pasar a la 0.7.0: nada cambia hasta apuntar el primer lote. Entonces hay que
      [cambiar las referencias](runbook.md#elaborar-salsas-fondos-y-guisos-hechos-en-casa) que llevaban los productos sueltos.
- [ ] Al pasar a la 0.11.0: **Gestión › Carta en la web** dice «Apagada». [Qué cambia en la base](runbook.md#al-instalar-encima-esquema-18--19).

**No hay vuelta atrás instalando la versión anterior**: Android rechaza un `versionCode` menor. Lo normal es corregir y
publicar otra versión. La salida extrema, desinstalar e importar una copia anterior, pierde todo lo hecho después de ella:
[Publicar una versión nueva](runbook.md#publicar-una-versión-nueva).

## 17. Actualizar las comanderas y protocolo LAN

Los móviles se actualizan **desde la caja**, sin internet ni tienda: comparan su `versionCode` con el de la app instalada
en la tablet y descargan ese mismo APK por el servidor 8443. Cómo funciona:

1. El móvil pregunta la versión (`GET /lan/v1/version`) al abrir la app, al llegar al PIN y cada vez que vuelve a conectar
   con la caja.
2. Si el camarero toca **Actualizar**, descarga el APK (`GET /lan/v1/app.apk`). Solo se sirve a móviles emparejados, dos a la
   vez como mucho; un tercero ve «La caja está ocupada: inténtalo en un momento».
3. Comprueba el tamaño y la huella SHA-256 contra lo que dijo la caja. Si no coinciden, borra el fichero y avisa.
4. Android pide confirmar la instalación. La primera vez hay que autorizar «instalar aplicaciones desconocidas».
5. Al instalar, la app se cierra. Hay que **abrirla a mano y volver a poner el PIN**; se conservan el emparejamiento y lo que
   no se había enviado.

Los avisos de cada pantalla y qué hacer si falla: [Actualizar un móvil](runbook.md#actualizar-un-móvil). Los móviles con
`versionCode` 1 no tienen el actualizador: pasan por USB una última vez.

| Situación | Qué ve el móvil |
|---|---|
| Caja con `versionCode` mayor, mismo protocolo | Banda «Hay una versión nueva». Opcional |
| Caja con `PROTOCOLO_LAN` mayor | «Hay que actualizar». No manda órdenes hasta hacerlo |
| Caja con `PROTOCOLO_LAN` menor | «Hay que actualizar la caja». Hay que instalar la release en la tablet |
| Mismo `versionCode` y protocolo | Nada, **aunque el APK sea distinto** |

Reglas:

- **Sube `versionCode` en cada release.** Si no lo subes, los móviles se quedan con la versión vieja sin avisar.
- **`PROTOCOLO_LAN`** (`app/src/main/java/es/laterraza/tpv/domain/lan/Versiones.kt`, hoy `1`) se sube
  solo si un cambio rompe la compatibilidad móvil-caja. Añadir rutas no la rompe.
- Antes de subir `PROTOCOLO_LAN` por primera vez hay dos avisos pendientes, descritos en
  [Publicar una versión nueva](runbook.md#publicar-una-versión-nueva).
- Orden: primero la caja, después los móviles.

## 18. SumUp sandbox (solo debug)

Sirve para probar el cobro integrado con tarjeta contra un comercio de pruebas. **No tiene nada que
ver con la caja real**, cuyo APK no incluye ni el adaptador ni las claves.

1. Añade a `local.properties` (ignorado por git) las tres claves, con tus valores:

   ```properties
   sumup.apiKey=<clave-secreta-del-comercio-sandbox>
   sumup.merchantCode=<codigo-del-comercio-sandbox>
   sumup.readerId=<id-del-lector-virtual>
   ```

2. Recompila e instala la app de pruebas. Si falta alguna de las tres, no aparece el botón
   **Tarjeta** y el resto funciona igual.
3. Ten abierto el lector virtual de SumUp en el navegador: solo está en línea con la pestaña abierta.

> **El APK de debug lleva la clave dentro y se puede extraer.** No lo compartas, no lo adjuntes a
> nada y no uses «Repartir la app» desde una app de pruebas compilada con claves. Usa solo claves
> de sandbox.

Procedimiento y script de consola: [Desarrollo](desarrollo.md#probar-el-cobro-contra-el-sandbox-de-sumup).

## 19. Pruebas, CI y enlaces

Hay **más de 3.000 pruebas** y todas corren en la JVM (JUnit y Robolectric). **No necesitan tablet ni emulador.**

```powershell
.\gradlew.bat :app:testDebugUnitTest       # incluye migraciones y aceptación
.\gradlew.bat :app:testReleaseUnitTest     # variante del bar (excluye MigracionTest)
python -I tools/check_enlaces.py           # enlaces internos de los .md
python -I tools/inventario/test_generar_generos.py -v
```

Las de la web del bar (`web/pruebas/`) van aparte: [Probar la carta en la web](desarrollo.md#probar-la-carta-en-la-web).

Informe de fallos: `app\build\reports\tests\`.

**SQLite nativo.** `app/src/test/resources/robolectric.properties` fija `sqliteMode=NATIVE`: las pruebas usan el SQLite de
verdad, también en Windows. **No lo quites.** Con el antiguo de Robolectric, Room se saltaba la comparación de índices tras
migrar, y una migración mala pasaba las pruebas y no habría abierto en la tablet
([por qué](#el-disparador-de-venta-única-y-por-qué-no-es-un-índice)). Aun así, las pruebas van **sin SQLCipher**: la base
cifrada solo se prueba en un Android, y de ahí el [ensayo en el emulador](#ensayo-en-el-emulador).

`check_enlaces.py` comprueba que existen los ficheros enlazados, **no las anclas** (`#seccion`): esas hay que mirarlas a
mano. Lánzalo desde la raíz del worktree en el que trabajas.

GitHub Actions, en cada PR a `main` y también a mano desde **Actions**:

| Workflow | Fichero | Qué ejecuta |
|---|---|---|
| Comprobaciones | `.github/workflows/comprobaciones.yml` | Enlaces y pruebas del generador de géneros. En toda PR |
| Pruebas | `.github/workflows/pruebas.yml` | Pruebas de debug y release y `assembleDebug`. Se salta si la PR solo toca `docs/` o `.md` |

CI no firma, no publica y no usa secretos. No bloquea la fusión: no fusiones en rojo. Ver
[Pruebas en GitHub](desarrollo.md#pruebas-en-github).

## 20. Diagnóstico

Primero mira la app: **Gestión › Registro** (quién hizo qué, apagados de la caja),
**Gestión › Impresoras** y **Tickets › Sin imprimir** resuelven la mayoría de los casos.

### adb de solo lectura

Ninguno de estos comandos cambia nada en la tablet:

```powershell
adb devices -l
adb shell pm list packages es.laterraza
adb shell dumpsys package es.laterraza.tpv | Select-String 'versionCode|versionName|firstInstallTime|lastUpdateTime'
adb shell dumpsys activity services es.laterraza.tpv     # ¿está en marcha ServicioCore?
adb shell dumpsys battery
adb shell date
adb shell ip -f inet addr show wlan0                     # IP de la tablet
```

### Logs

```powershell
# Todo lo de la app real, mientras está en marcha
$appPid = (adb shell pidof es.laterraza.tpv).Trim()
adb logcat -d --pid=$appPid

# Solo las etiquetas más útiles
adb logcat -d -s LaTerrazaApp ServidorLan ColaImpresion NsdCaja Copias CadenaFiscal VigiaApagado ArranqueReceiver ServicioCore AndroidRuntime

# En un móvil: la actualización y la conexión con la caja
adb logcat -d -s Actualizacion CanalEventos NsdCaja AndroidRuntime
```

`-d` vuelca y sale. No uses `logcat -c`: borra las pistas. Un volcado puede contener datos del bar;
no lo publiques.

### Problemas típicos

| Síntoma | Mira primero | Más |
|---|---|---|
| Ningún móvil conecta | ¿App real abierta? ¿Está abierta también la de pruebas? `Test-NetConnection <ip-tablet> -Port 8443` | [Una comandera no conecta](runbook.md#una-comandera-no-conecta) |
| Un móvil no reencuentra la caja tras cambiar la IP | Aislamiento de clientes en el router, reserva DHCP | [La IP de la tablet ha cambiado](runbook.md#la-ip-de-la-tablet-ha-cambiado) |
| No imprime | `Test-NetConnection <ip-impresora> -Port 9100`, IP, papel | [La impresora no imprime](runbook.md#la-impresora-no-imprime) |
| No deja cobrar | ¿Hay caja abierta? ¿Quién está identificado? | [Abrir la caja](runbook.md#abrir-la-caja) |
| No arranca sola al encender | ¿Desbloqueada? ¿Recién actualizada o con la detención forzada? | [El Core está apagado o colgado](runbook.md#el-core-está-apagado-o-colgado) |
| Un aviso de impresora no se quita | Espera medio minuto: el [sondeo](#11-impresoras-escpos-y-cajón) es cada 30 s | [La impresora no imprime](runbook.md#la-impresora-no-imprime) |
| Un producto sale «Sin coste» o sin margen | Está a 0 € en Stock o le falta la referencia | [El coste medio](runbook.md#el-coste-medio-cuánto-cuesta-lo-que-hay) |
| Los móviles no ven la versión nueva | ¿Se subió `versionCode`? | [Sección 17](#17-actualizar-las-comanderas-y-protocolo-lan) |
| La carta de la web no se actualiza | **Gestión › Carta en la web**: dice qué falla | [La carta en la web](runbook.md#la-carta-en-la-web) |
| La app no abre la base de datos | **No reinstalar ni borrar datos.** Guarda el logcat | [Error «la base de datos no se puede abrir»](runbook.md#error-la-base-de-datos-no-se-puede-abrir) |
| PIN del encargado olvidado | Procedimiento por USB | [Olvido del PIN](runbook.md#olvido-del-pin-del-encargado) |

## 21. Seguridad

| Tema | Cómo está | Qué te toca |
|---|---|---|
| Datos en reposo | Base cifrada con SQLCipher, clave envuelta por el Keystore | Bloqueo de pantalla en la tablet |
| Caja ↔ comanderas | HTTPS con certificado propio fijado por huella; emparejamiento con aceptación en la caja | Comparar la huella al emparejar con código. Revocar móviles perdidos |
| Reparto del APK | **HTTP sin cifrar** en 8080, sin autenticación, solo con esa pantalla abierta (riesgo aceptado en el [ADR 0002](adr/0002-core-y-comanderas.md)) | Abrirlo solo el tiempo justo y con gente de confianza en el Wi-Fi |
| Impresoras | ESC/POS en claro y sin autenticación: cualquiera en esa red puede imprimir o abrir el cajón | Wi-Fi del bar con contraseña propia; clientes del bar en otra red |
| PIN | De 4 a 6 cifras, derivado con PBKDF2, con espera tras fallos | Un PIN por persona, sin compartir |
| Borrado del PIN del encargado | Receptor protegido con el permiso `DUMP`: se lanza por adb y queda en el Registro | **Desactivar la depuración USB** cuando no se esté manteniendo la tablet: con ella y acceso físico se puede borrar el PIN |
| Carta en la web | Apagada de fábrica. Solo HTTPS, sin seguir redirecciones. Cada envío va firmado; la clave no viaja y solo sirve para cambiar la carta. Lista cerrada de campos | Clave en papel, fuera de git y de los mensajes. [Cambiarla](runbook.md#cambiar-la-clave) si se pierde la tablet |
| Copias | Cifradas con la contraseña de las copias | Contraseña fuera de la tablet y distinta de los PIN |
| Clave de firma | Fuera de git | [Custodia](#8-firma-de-release-y-custodia-de-la-clave). Quien la tenga puede publicar una actualización que lea los datos |
| Repositorio | Sin secretos ni datos del bar | Nada de IP reales, claves, NIF, nombres, fotos ni ficheros `carta-sala.json` o `generos.json` en git, issues o PR |

## 22. VERI*FACTU (en desarrollo)

**La app instalada en la caja no envía nada a la AEAT, no imprime QR y no emite facturas
VERI\*FACTU.** Solo existe una *cadena fiscal de ensayo*: cada ticket guarda un registro
con la huella encadenada, que se revisa en **Gestión › Fiscal**. Ver
[La cadena fiscal de ensayo](runbook.md#la-cadena-fiscal-de-ensayo).

El envío a la AEAT, el QR y la serie F se desarrollan en la rama
`codex/fase8-verifactu-implementation` (PR #54, borrador, sin fusionar). Allí funcionan solo en la
app de pruebas, con datos inventados y una AEAT simulada o, con certificado y autorización del
titular, contra el entorno de pruebas de la AEAT. Su procedimiento está en el runbook de esa rama,
sección «Facturas y envíos a la AEAT (solo en la app de pruebas)».

Para quien mantiene el sistema:

- **No instales esa rama sobre `es.laterraza.tpv`.** Salió de `main` cuando la base estaba en el 17 y usa los esquemas 18 y
  19 para sus propias tablas: **su 18 no es el 18 de la caja**. Antes de seguir con ella hay que unirle `main` y renumerar
  sus dos migraciones a **20 y 21** (la 19 es de la 0.11.0), con sus esquemas exportados y sus pruebas. También se quedó en el `versionCode` 2.
- Las copias y las bases de la app de pruebas hechas con esa rama antes de renumerar no sirven después.
- Activarlo en la caja real no será un ajuste: hará falta otra release, con certificado, declaración
  responsable, prueba correcta en el entorno de la AEAT y autorización del titular.
- Contexto legal y plazos: [Documentación legal](legal.md).

## 23. Ficheros CSV: la carta y los fichajes

La app saca dos CSV, los dos solo para el encargado y con su apunte en el Registro:

| Fichero | De dónde sale | Qué lleva |
|---|---|---|
| `carta_AAAA-MM-DD.csv` | **Gestión › Carta › Más › Exportar carta** | Lo que está a la venta: una fila por cada producto de inventario de cada formato, o una sola si no tiene referencia |
| `fichajes_….csv` | **Gestión › Fichajes › Exportar › Guardar CSV** | Los tramos de trabajo del periodo |

Las columnas de la carta son, por orden: Familia, Producto, Formato, Precio, IVA, Puesto, Pase, Estado, Producto de
inventario, Cantidad, Unidad, Coste por unidad y Rendimiento (esta última, desde la 0.6.0). Desde la 0.11.0 van detrás
Descripción, Fuera de carta, Alérgenos revisados y Se ve en la web, vacías si tienen el valor de fábrica. El coste es el actual: el medio
si hay existencias y, si no, el de la última compra.

- **Formato:** UTF-8 con BOM, separador `;` y fin de línea CRLF, para que Excel en español lo abra bien.
- **Dónde queda:** en la carpeta **Descargas** de la tablet. Si ya hay uno con ese nombre, Android le añade « (1)». Necesita
  **Android 10 o posterior**, aunque el resto de la app funcione desde el 8.
- **Es solo de salida.** El CSV de la carta no se puede importar. Lo que sí se importa es `generos.json`, y solo para el
  stock ([cómo](runbook.md#importar-géneros-de-una-vez)).
- **Lleva datos del bar** (precios, costes, jornadas): no lo subas a git ni lo adjuntes a una PR.

Cómo pasarlo al ordenador: [Exportar y sacar el CSV de la tablet](runbook.md#exportar-y-sacar-el-csv-de-la-tablet).

## 24. La carta en la web

Desde la 0.11.0. La caja envía su carta a la web del bar por HTTPS y la página la lee. Qué ve cada uno:
[Funciones](funciones.md#gestión--carta-en-la-web-0110). Instalar el receptor, la clave y las averías:
[Runbook](runbook.md#la-carta-en-la-web).

### Las piezas

| Pieza | Dónde | Qué hace |
|---|---|---|
| `ArmarCartaPublica` | `application/web/CartaPublica.kt` | Convierte la carta en `CartaPublica`, una lista cerrada de campos |
| `PublicadorCarta` | `application/web/PublicadorCarta.kt` | Decide cuándo se envía. Vive en `ServicioCore`, solo con el rol de caja |
| `CarteroHttp` | `data/web/CarteroHttp.kt` | Firma y envía, con hilos propios |
| `ConfigWebFichero` | `data/web/ConfigWebFichero.kt` | Dirección, clave cifrada con el Keystore, número y hora del último envío. Fuera de la base |
| `recibir.php` | `web/carta/` | El receptor: comprueba y guarda `carta.json` |
| `carta.js`, `carta.css` | `web/carta/` | La página. `web/generar.py` las mete dentro de `carta/index.html` |

### El publicador

- Mira la carta, el calendario, los agotados, lo ofrecido hoy y el paso de los minutos. Solo envía si cambia lo que se publica.
- Agrupa los cambios de 3 segundos y late cada 5 minutos. La página da la carta por caducada a los 15.
- Tras un fallo pasajero espera 10 s, 30 s, 1 min y después 5 min. Envía siempre la última carta, no las intermedias.
- No se reintentan solos una clave mala, una dirección no permitida ni una carta rechazada: hace falta corregir algo o «Enviar ahora».
- Al apagar envía `{"version":1,"apagada":true}` y lo reintenta hasta que llega. Mientras, conserva la dirección y la clave.
- Los nombres se recortan a 200 caracteres. Si la carta pasa de 256 KB pierde primero las descripciones y después los últimos productos.
- **No mantiene despierta la tablet.** Con la pantalla apagada y sin cargador, Android puede retrasar el envío. Enchufada debería ir a su
  hora; está **por comprobar en la tablet**.

### La firma

| Cabecera | Valor |
|---|---|
| `X-Carta-Numero` | Entero que siempre crece. Parte de la hora en milisegundos |
| `X-Carta-Firma` | `hex(HMAC-SHA256(clave, numero + "\n" + cuerpo))`, en minúsculas |

- **La clave no viaja nunca.** Quien vea un envío no puede hacer otro, y uno repetido se rechaza por su número.
- Son 28 caracteres de `ABCDEFGHJKLMNPQRSTUVWXYZ23456789`: 26 al azar (130 bits) y 2 de comprobación, que detectan un error al teclear.
- Si la tablet va por detrás (reloj atrasado o tablet nueva), el receptor contesta 409 con su último número y la caja sigue desde ahí.
- `web/pruebas/vector.json` fija un ejemplo, que comprueban las dos partes.

### El receptor

| Respuesta | Qué significa |
|---|---|
| 200 | Guardada |
| 401 | Firma, número o cabeceras mal |
| 405 · 413 · 422 | No es un POST · más de 256 KB · la forma no es la esperada |
| 409 | Número igual o menor que el último |
| 500 | Falta `clave.php`, no vale o no se puede escribir en la carpeta. No dice cuál, a propósito |
| 503 | Ocupado: reintentar |

No usa base de datos ni librerías. Comprueba el tamaño, la firma y la forma **antes** de tocar nada. Las causas del 500 están en la cabecera
de `recibir.php`.

**Por qué no usa `flock`.** El disco del hosting está en red (NFS), y en la prueba en el servidor real `flock` no impidió que dos envíos se
pisaran: `carta.json` quedó a 0 bytes y el receptor, atascado. Por eso:

- **El cerrojo es una carpeta**, `.carta.cerrojo`: crear una carpeta es atómico también en NFS. Uno abandonado se toma pasado un minuto.
- **Cada envío escribe en su propio temporal**, `.carta.tmp.*`, lo relee y lo renombra ya completo. Aunque fallase el cerrojo, `carta.json`
  sería siempre una carta entera.
- **El último número está en dos sitios**, `carta.json` y `.carta.numero`, y vale el mayor. Si uno se daña, el otro sigue parando los
  repetidos y el siguiente envío repone los dos.

No cambies esto por `flock` aunque funcione en tu PC: un disco local no reproduce el fallo.

### La página

- Pregunta cada 30 segundos mientras está a la vista. Si falla, espera cada vez más, hasta 5 minutos.
- La antigüedad es la cabecera `Date` menos `Last-Modified`, no la hora del móvil. Si el servidor no manda las dos, no dice qué hay.
- Con una carta de más de 15 minutos, o de edad desconocida, tampoco afirma ningún alérgeno, y al pie pone el día de sus precios
  (`generada`, en hora de Madrid).
- Sin JavaScript, sin `carta.json` o con una carta dañada o apagada, queda la carta fija que lleva dentro.
- Los textos se ponen siempre como texto, nunca como HTML. La página lleva una CSP con el hash de su propio código: **hay que subirla tal
  como sale**.

### Pruebas con la caja

El bar de ejemplo y la app de pruebas solo envían a direcciones locales. En la release, `http` solo vale para la propia tablet y para
`10.0.2.2`, el PC visto desde el emulador; en la red del bar hace falta `https`.
