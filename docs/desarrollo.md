# Desarrollo

## Requisitos

| Herramienta | Versión | Comprobación |
|---|---|---|
| JDK | 17 o superior | `java -version` |
| Android SDK | API 36 | `sdkmanager --list` |
| Gradle | 9.5.0 (vía wrapper) | No hay que instalarlo |

El JDK, el Android SDK y Gradle forman un triángulo cerrado de versiones. No se
pueden subir versiones sin comprobar las tres. Ver
[ADR 0001](adr/0001-stack-tecnologico.md).

## Montar el entorno

```bash
git clone https://github.com/SADOCKDOG/LA_TERRAZA.git
cd LA_TERRAZA
```

Crear `local.properties` con la ruta al SDK:

```properties
sdk.dir=C:/Users/tu-usuario/AppData/Local/Android/Sdk
```

> ⚠️ **Barras oblicuas, siempre.** En Windows, `C:\Users\...` rompe el build con
> un error de «etiqueta del volumen no correcta». La causa no es la ruta: AGP lee
> este fichero con `java.util.Properties`, que interpreta la `\U` como escape y
> borra el separador. El resultado es `C:Users...`, que ya no es absoluta. Va
> documentado con detalle en el ADR porque costó días encontrarlo.

### Claves de los proveedores de pago

Para probar el cobro con tarjeta (fase 6), las claves de desarrollo van **también
en `local.properties`**, que está ignorado por git:

```properties
sumup.apiKey=<clave-secreta-del-sandbox>   # sup_sk_..., del comercio sandbox
sumup.merchantCode=<codigo-del-comercio-sandbox>
sumup.readerId=<id-del-lector-virtual-solo>
comercia.apiKey=...        # cuando Comercia la entregue
```

> ⚠️ **Nunca** en `build.gradle.kts`, en el código ni en un fichero versionado.
> Este repositorio es público. Los valores de arriba son marcadores: cada uno pone los
> suyos, solo en su `local.properties`. En el Core de producción las claves se
> introducirán en Gestión y se guardarán cifradas con el Android Keystore (entrega 3,
> con Comercia). Ver [ADR 0003](adr/0003-cobro-con-tarjeta.md).

Las tres `sumup.*` (entrega 2 de la fase 6) las lee Gradle y las pasa a `BuildConfig` **solo en la
variante debug** (`SUMUP_API_KEY`, `SUMUP_MERCHANT_CODE`, `SUMUP_READER_ID`):

- **Solo la app de pruebas** (`es.laterraza.tpv.debug`) las usa. La **release no lleva
  adaptador de SumUp ni esos campos** (una prueba lo comprueba), así que la caja real no ofrece
  «Tarjeta» y su pantalla de cobro no cambia.
- Con las **tres** puestas, la app de pruebas enseña **«Tarjeta»** en el cobro. Si falta alguna
  (o el fichero no las tiene), no hay datáfono y todo lo demás funciona igual.
- Hay que **volver a compilar** la app de pruebas tras cambiarlas: van dentro del APK de
  pruebas, que solo debe ir a la tablet de pruebas.
- Para que el lector esté **ONLINE**, el **Virtual Solo** debe estar **abierto en una pestaña del
  navegador** (ver abajo); si no, el cobro no llega al lector.

La documentación interna del bar (albaranes, números de serie y de comercio,
borradores de correo) vive en `PRIVATE/`, también ignorada por git.

### Probar el cobro contra el sandbox de SumUp

`tools/sumup_sandbox.py` hace las mismas llamadas que hará el adaptador de
SumUp, sin la app ni dependencias: solo Python y las claves de
`local.properties`.

1. En el panel de SumUp, entrar en el **comercio sandbox** y crear allí una
   clave **secreta** (`sup_sk_...`). La pública (`sup_pk_...`) es para widgets
   web y la API responde 401.
2. Abrir [virtual-solo.sumup.com](https://virtual-solo.sumup.com) y emparejar el
   lector virtual con el comercio sandbox. **Solo está ONLINE mientras la
   pestaña está abierta**; con ella cerrada, el cobro devuelve `READER_OFFLINE`.
3. Lanzar las órdenes:

```bash
python tools/sumup_sandbox.py                    # comercios y lectores
python tools/sumup_sandbox.py cobrar 100         # 1,00 EUR al lector
python tools/sumup_sandbox.py estado <client_transaction_id>
python tools/sumup_sandbox.py cancelar <reader_id>
```

Tras `cobrar`, el lector virtual muestra el importe y se aprueba con **Pay**. Con la app de pruebas
y las tres claves puestas, se hace lo mismo desde la pantalla de cobro con **Tarjeta** (ver el
[runbook](runbook.md#cobrar-con-tarjeta-integrada-solo-en-la-app-de-pruebas)); el `readerId` es el
del lector que lista el primer comando.

| Situación | Qué pasa |
|---|---|
| Importe de 11,00 EUR (`cobrar 1100`) | El sandbox lo rechaza adrede |
| Dos cobros en menos de 60 s | `READER_BUSY` |
| Recargar la pestaña del lector virtual | Puede emparejarse como lector nuevo; borrar el viejo en el panel |

> La Cloud API **no** permite consultar un checkout por su id (404). El
> resultado es la transacción que crea, y se busca por el
> `client_transaction_id` que devuelve `cobrar`. El adaptador hace lo mismo en
> `queryStatus`. Tampoco admite una referencia propia ni una clave de idempotencia al crear el
> checkout, así que si se pierde la respuesta solo queda «Resolver a mano».

```bash
./gradlew :app:testDebugUnitTest    # dominio, casos de uso, Room, interfaz y aceptación
./gradlew :app:testReleaseUnitTest  # comprueba que release arranca con la base vacía
./gradlew :app:assembleDebug        # APK
./gradlew clean                     # cuando algo raro pasa
```

En Windows: `gradlew.bat` en lugar de `./gradlew`.

## Qué se puede probar sin hardware

Casi todo:

| Se prueba en la JVM | Necesita hardware |
|---|---|
| `money` — céntimos, IVA, redondeo | Impresoras (fase 2) |
| `cart` — líneas, descuentos, totales | Comanderas en la red del bar (fase 3) |
| `data/db` y repositorios Room — base en memoria con Robolectric | Datáfono DX4000 (fase 6) |
| `domain/sala`, `cuenta`, `venta` y los casos de uso, con dobles en memoria | |
| ViewModels del Core y maqueta del ticket | |
| Recorrido completo de la fase 1 (`AceptacionFase1Test`, en `testDebug`) | |
| API local Core ↔ comandera, con el servidor en un puerto local | Cámara (opcional) |
| Cobro con tarjeta contra `FakeCardPayment` y el adaptador de SumUp con un servidor HTTP falso | |

Las pruebas de `data/db` usan una base Room en memoria sobre Robolectric, sin
SQLCipher, así que los DAOs y los repositorios se verifican sin dispositivo. La
prueba de aceptación está en `app/src/testDebug/` porque usa `SemillaDebug`, que
solo existe en debug. El cobro con tarjeta se prueba de verdad contra el
**sandbox de SumUp** sin datáfono físico.

## Probar en el dispositivo

La app no se puede depurar sin `local.properties` y sin firma. Para una
terminal real:

1. Activar **Opciones de desarrollador** en la tablet.
2. **Depuración por USB** activada.
3. Conectar y aceptar la huella RSA.
4. `./gradlew :app:installDebug`

En una tablet sin acceso a Google Play Services, ML Kit **bundled** funciona;
la variante que usa Play Services no. Ver [Hardware](hardware.md).

## Firmar release

La versión de release (`es.laterraza.tpv`, la del bar) se firma con una clave
propia. **Si la clave se pierde, release no se puede actualizar**: la única
salida es desinstalar, y desinstalar borra la base con las ventas (ver
[runbook](runbook.md#se-ha-perdido-la-clave-de-firma)).

1. Crear el almacén una sola vez, desde la raíz del repositorio. Las
   contraseñas las pide `keytool`; con PKCS12 la de la clave es la misma que la
   del almacén.

       mkdir -p PRIVATE/firma
       keytool -genkeypair -v -storetype PKCS12 -keystore PRIVATE/firma/release.jks -alias la-terraza -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=La Terraza TPV"

2. Copiar `keystore.properties.example` como `keystore.properties` y escribir
   la contraseña en `storePassword` y `keyPassword`.
3. **Hacer la copia de seguridad** del `.jks` y de la contraseña (USB guardado
   en el bar o gestor de contraseñas). Nunca en git, en el chat ni en servicios
   de terceros.
4. Compilar y comprobar la firma:

       ./gradlew :app:assembleRelease
       apksigner verify app/build/outputs/apk/release/app-release.apk

Sin `keystore.properties`, release se compila sin firmar
(`app-release-unsigned.apk`) y las pruebas funcionan igual.

> **No usar `git clean -x` en este repositorio.** Borra los ficheros ignorados:
> `PRIVATE/` entero, con el almacén de firma, y `keystore.properties`.

## Qué se escribe y en qué orden

Cada caso de uso se escribe con su prueba primero, y la prueba falla antes de
escribir el código. El orden habitual:

1. La prueba del dominio, en `app/src/test/`.
2. El dominio, hasta que la prueba pasa.
3. El DAO, con prueba de integración.
4. El caso de uso, que orquesta puerto y adaptador.
5. La pantalla, que solo llama al caso de uso.

**La pantalla no contiene reglas de negocio.** Si aparece un `if` sobre precios
o IVA en un `ViewModel` o en una función `Compose`, está en el sitio
equivocado.

## Convenciones

| Regla | Motivo |
|---|---|
| Dominio sin imports de Android | Si se puede probar en 10 ms sin emulador, merece la pena |
| Céntimos enteros, nunca `Double` | Ver [Modelo de datos](modelo-datos.md) |
| `value class` para importes y estados | Tipado fuerte sin coste de boxing |
| Los puertos los declara el dominio | Invertir eso invierte la arquitectura |
| Sin `fallbackToDestructiveMigration()` | Puede borrar el histórico fiscal |
| Comentarios que explican **por qué** | El *qué* ya está en el código |

## Comprobaciones antes de subir cambios

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug   # todo en verde
python -I tools/check_enlaces.py                                               # 0 enlaces rotos
python -I tools/inventario/test_generar_generos.py -v                          # OK
```

Es lo mismo que pasa GitHub en cada PR ([Pruebas en GitHub](#pruebas-en-github)).

El escáner de texto (`python tools/scan_texto.py app` y `python tools/scan_texto.py docs`;
lee una sola carpeta por vez) se pasa a mano: existe
porque el texto en castellano de este repositorio se ha escrito en muchos sitios y
se han colado caracteres de otros alfabetos varias veces. Avisa también de
caracteres que se usan a propósito (`›`, `▾`, `⋮`), así que hay que mirar sus avisos
en los ficheros tocados, no esperar cero.

## Pruebas en GitHub

Cada PR a `main` lanza dos flujos, que salen en la propia PR en verde o en rojo:

| Flujo | Qué hace | Cuándo | Tarda |
|---|---|---|---|
| **Comprobaciones / Python** | Enlaces de la documentación y pruebas del generador de géneros | En toda PR | Un par de minutos |
| **Pruebas / Gradle** | Pruebas de debug y de release, y el APK de pruebas | Si la PR toca algo fuera de `docs/` y de los `.md` | Unos 15-20 minutos |

Los dos se pueden lanzar a mano desde la pestaña **Actions** de GitHub (**Run workflow**).
Si llega un cambio nuevo a la misma PR, la ejecución anterior se cancela.

- **Solo comprueba.** No firma, no fabrica la release y no instala nada: la release
  firmada se sigue haciendo en el PC ([Firmar release](#firmar-release)). No usa ningún
  secreto ni `keystore.properties` ni `local.properties`, y solo ve lo que está en git:
  nada de `PRIVATE/` ni datos del bar.
- **Avisa, pero no bloquea.** Con el repositorio privado en el plan gratuito, GitHub no
  deja exigir el verde para fusionar. **No fusionar una PR en rojo.**
- **Si sale en rojo:** abrir la ejecución desde la PR y ver el paso que falla. Si son las
  pruebas, descargar el adjunto **informes-pruebas** (se guarda 7 días) y reproducirlo en
  el PC con el mismo comando de arriba. Arreglarlo en la rama con un commit nuevo (sin
  amend ni force push); la PR se vuelve a comprobar sola.
- **Minutos.** El plan gratuito trae unos 2.000 al mes para repositorios privados. Una PR
  de código gasta unos 15-20; una de documentación, un par.
- **Caché.** Gradle y los binarios de Android de Robolectric se guardan entre ejecuciones.
  GitHub solo comparte entre PR la caché guardada desde `main`: lanzar **Pruebas** a mano
  sobre `main` de vez en cuando la deja lista para las siguientes PR. Robolectric descarga
  esos binarios en los servidores de GitHub, no en el PC.

Los flujos están en `.github/workflows/` (`pruebas.yml` y `comprobaciones.yml`).

## Estructura de ramas

| Rama | Qué contiene |
|---|---|
| `main` | Lo que está desplegado |
| `fase/N-descripcion` | El trabajo de una fase |

Un cambio por fase. Un `main` con la fase 3 a medias y la 2 sin cerrar es un
`main` que nadie sabe qué versión tiene.

## Lo que todavía no hay

Estos directorios están **declarados pero vacíos**, y es deliberado:

| Falta | Cuándo |
|---|---|
| `data/impresion/` | Fase 2 |
| `data/lan/`, `ui/comandera/` | Fase 3 |
| `domain/turno/` | Fase 4 |
| `domain/inventario/` | Fase 5 |
| `data/pago/` | Fase 6 |
| `data/remoto/` (sincronización) | Fase 7 |
| `res/` (icono y cadenas traducibles) | Cuando haga falta un icono propio |

No se crean vacíos para «dejar la estructura lista». Una carpeta vacía sugiere
que hay algo dentro que revisar y no lo hay.

Ver [Arquitectura](arquitectura.md) y [Runbook](runbook.md).

## Estado de desarrollo VERI*FACTU

La integración directa AEAT en Kotlin está en desarrollo en la rama
`codex/fase8-verifactu-implementation`. La [SPEC aprobada](superpowers/specs/2026-12-11-fase8-fiscal-2-verifactu-directo-design.md)
y el [Plan con el avance por tarea](superpowers/plans/2026-12-11-fase8-fiscal-2-verifactu-directo.md) describen el alcance.
T1–T9 tienen implementación local; de la aceptación final (T10) faltan medir el QR con regla, el otro ancho de papel y el entorno de la AEAT.

Las pruebas de `app/src/androidTest` son solo para el emulador: se compilan con `:app:assembleDebugAndroidTest`, se instalan con
`adb -s <emulador> install -r` y se lanzan con `am instrument`. **No usar `connectedAndroidTest`:** corre en todos los
dispositivos conectados y al acabar desinstala la app de pruebas con sus datos. No está lista para uso fiscal real.

Las pruebas automatizadas hasta T6 usan datos sintéticos, XSD locales y, para el transporte, no hay una llamada
real: la app de pruebas usa una AEAT de mentira mientras no se abra una sesión. El 2026-12-15 se reejecutaron las suites completas sobre la rama: 2.999 pruebas debug y 2.955 release,
ambas sin fallos, errores ni omitidas. El fix round previo había ejecutado además 123 pruebas focales, sin
fallos. Los XML de JUnit generados y el detalle se documentan en el [informe T6](superpowers/reviews/2026-12-15-fase8-verifactu-t6.md). Estos resultados no prueban impresora física,
comunicación con AEAT ni cumplimiento fiscal integral.

**Dispositivos y privacidad:** Samsung es el Core operativo y Medium Phone el emulador para datos sintéticos;
no se necesita tercer dispositivo. No usar `adb`, datos reales del bar, secretos ni endpoints de producción para
las tareas pendientes. La prueba externa AEAT, si se autoriza más adelante, requiere certificado de pruebas,
datos sintéticos y autorización expresa en ese momento. La producción permanece deshabilitada.

Consultar también el [estado de las fases](planificacion.md#estado-de-la-fase-8) y la
[revisión de trabajo de subagentes](superpowers/reviews/2026-12-15-fase8-verifactu-subagentes.md).
