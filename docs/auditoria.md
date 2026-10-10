# Auditoría — TPV Bar La Terraza

- **Fecha:** 2026-10-09
- **Alcance:** auditoría de preparación para operar en una tablet Android conectada
  a la red del bar, con Epson TM-m30III + cajón APG ECD330B instalados.
- **Método:** lectura y comprobación directa en el sistema de ficheros, ejecución de
  las tareas de Gradle y de las dos herramientas de `tools/`. Todo hallazgo lleva
  evidencia `ruta:línea`.
- **Clasificación de cada hallazgo:**
  - **FALTA IMPLEMENTAR** — esperado, pertenece a una fase posterior.
  - **FALTA DECIDIR** — requiere una decisión o una acción humana.
  - **FALTA CONFIGURAR** — se resuelve con trabajo, sin decisión de producto.

---

## Resumen ejecutivo

La **estructura de carpetas declarada en la documentación no existe en el código**,
y la app **no es una app**: no hay `MainActivity`, ni clase `Application`, ni
directorio `res/`, ni icono de lanzador. No hay ninguna línea de código de
presentación. Compilar produce un APK vacío que no arranca.

Lo que **sí** está resuelto y bien hecho es la base: el dominio puro (`Cents`,
`VatRate`, `Cart`) con 28 pruebas en verde, y el esquema Room v1 exportado con 6
tablas y 11 índices que **coinciden exactamente** con lo documentado. La base de
datos es lo más sólido del proyecto.

Tres bloqueos reales para operar en el bar: (1) **no existe app**, sólo dominio y
esquema; (2) **no hay ninguna configuración de red** — la IP de la impresora está
sin decidir y **no hay mecanismo de descubrimiento** previsto en ninguna
documentación; (3) **el manifiesto** sólo declara dos permisos y le faltan la
cámara, la orientación, el modo kiosco y el whereabouts del token.

**¿Listo para empezar la fase 1?** Sí, con una condición: la fase 1 necesita
`MainActivity`, `res/` y los módulos Hilt que la propia documentación da por
pendientes. El dominio no hay que tocarlo. Hay 4 hallazgos críticos, 9 medios y
10 bajos.

> **Actualización del 2026-10-09.** Dos de los cuatro críticos están cerrados:
> **C4** (cifrado con SQLCipher) y **M8** (`shift_id` en `SaleEntity`), ambos
> resueltos mientras el esquema sigue en `version = 1`, que era el momento
> barato. También se han resuelto **M2**, **M9** y parte de **B7**. El cliente
> ha confirmado que es **autónomo** (RRSIF obligatorio desde el **1 de julio de
> 2027**) y que la impresora se conecta **por Wi-Fi**. Ver «Correcciones
> aplicadas» al final del documento.

---

## Tabla resumen de hallazgos

| # | Severidad | Tipo | Hallazgo |
|---|---|---|---|
| C1 | **Crítico** | FALTA IMPLEMENTAR | No existe punto de entrada de la app: sin `MainActivity`, sin `Application`, sin `res/`, sin icono |
| C2 | **Crítico** | FALTA CONFIGURAR | Sin configuración de red: IP de la impresora sin decidir y **ningún mecanismo de descubrimiento** |
| C3 | **Crítico** | FALTA CONFIGURAR | Manifiesto incompleto: faltan `CAMERA`, orientation, kiosco, y política para el token |
| C4 | **Crítico** | ~~FALTA DECIDIR~~ | Sin cifrado de la base: la doc promete SQLCipher y no está en el código — **✅ resuelto** |
| M1 | Medio | FALTA CONFIGURAR | La estructura de carpetas de `modulos.md` no existe; `desarrollo.md` no la menciona |
| M2 | Medio | FALTA CONFIGURAR | `proguard-rules.pro` no existe: R8 corre sin reglas del proyecto |
| M3 | Medio | FALTA CONFIGURAR | 5 dependencias declaradas y nunca usadas (Compose, Hilt, serialization, Turbine, mockk…) |
| M4 | Medio | FALTA CONFIGURAR | Sin `.github/`: no hay CI, pese a que el diseño define un pipeline |
| M5 | Medio | FALTA IMPLEMENTAR | Cero pruebas de la capa `data/db` (los DAOs no están verificados) |
| M6 | Medio | FALTA IMPLEMENTAR | El manifiesto no declara ninguna `Activity`, pero `testInstrumentationRunner` sí está declarado |
| M7 | Medio | FALTA IMPLEMENTAR | Sin cases de uso ni puertos: no hay forma de cerrar una venta |
| M8 | Medio | ~~FALTA DECIDIR~~ | `api.md` declara `ticket_number` como entero y `shift_id`, el modelo local como `TEXT` y sin `shift_id` — **✅ resuelto** |
| M9 | Medio | FALTA CONFIGURAR | `.gitignore` afirma que el repo real está un nivel arriba: es falso, ya no |
| B1 | Bajo | FALTA CONFIGURAR | `android.builtInKotlin=false` se cita en comentarios pero no está en `gradle.properties` |
| B2 | Bajo | FALTA CONFIGURAR | Sin `LICENSE` en un repositorio destined a distribución |
| B3 | Bajo | FALTA CONFIGURAR | Sin `.editorconfig` ni `detekt.yml`, pese a mencionarse en el diseño |
| B4 | Bajo | ~~FALTA DECIDIR~~ | Sin modelo de roles: `operator_id` es `TEXT` libre y no hay autenticación local — **parcialmente resuelto** |
| B5 | Bajo | FALTA IMPLEMENTAR | `PaymentMethod.OTHER` y `SaleStatus.REFUNDED` sin flujo que los produzca — **parcialmente resuelto** |
| B6 | Bajo | FALTA IMPLEMENTAR | Sin UI: `docs/ui-ux.md` y `docs/funciones.md` describen 5 pantallas inexistentes — **parcialmente resuelto** |
| B7 | Bajo | FALTA CONFIGURAR | `minSdk = 26` justificado por BLE, pero la impresora va por TCP |
| B8 | Bajo | FALTA IMPLEMENTAR | `Cents.percent()` usa `Double`, contradiciendo la promesa de "cero Double" |
| B9 | Bajo | FALTA IMPLEMENTAR | `VatRate.splitIncludingVat` usa `Double` en el cálculo fiscal |
| B10 | Bajo | FALTA IMPLEMENTAR | Sin normalización de IVA por tipo en el carrito |

---

## Detalle de hallazgos

### C1 — No existe punto de entrada de la app · CRÍTICO · FALTA IMPLEMENTAR

El APK que produce `assembleRelease` **no se puede abrir**. No hay ni una sola clase
de presentación ni de arranque en todo el repositorio.

Evidencia:

- `app/src/main/AndroidManifest.xml:1-6` — el manifiesto **no tiene elemento
  `<application>`**. No hay `android:name`, ni `android:label`, ni `android:icon`,
  ni ninguna `<activity>`.
- No existe `MainActivity`, ni clase `Application`, ni anotación `@HiltAndroidApp`.
  Búsqueda de `MainActivity|Application()|@HiltAndroidApp|android:label|android:theme|android:icon`
  sobre `*.kt` y `*.xml`: **0 resultados**.
- **No existe el directorio `app/src/main/res/`.** `find . -type d -name res`
  (excluyendo `build/`): **0 resultados**. Sin `strings.xml`, sin temas, sin iconos.
- `app/build.gradle.kts:65` declara `implementation(libs.androidx.activity.compose)`
  pero no hay ninguna `Activity` que lo use.

Consecuencia: instalado en la tablet, el APK no muestra nada. Es la fase 1 del
plan, así que **es esperado**, pero conviene que quede explícito que "compila"
hoy significa "compila un proyecto sin app", no "la app funciona".

### C2 — Sin configuración de red · CRÍTICO · FALTA CONFIGURAR

Para que la tablet encuentre la impresora no hay **nada**, ni en el código ni
decidido en la documentación.

Evidencia — el diseño técnico solo menciona la IP como literal suelto:

- `docs/diseno/2026-10-09-terraza-tpv-design.md:507` — `│  socket → IP:9100  │`.
  Es la **única** dirección de conexión del documento.
- `docs/diseno/2026-10-09-terraza-tpv-design.md:941` — «Diagnóstico previo y
  **dirección IP fija** antes del día de instalar».
- `docs/diseno/2026-10-09-terraza-tpv-design.md:966` — pregunta abierta nº 3:
  «¿En qué red está la impresora y qué IP tiene?».
- `docs/hardware.md:52` — «la impresora y la tablet tienen que estar en la misma
  red, con la impresora con **IP fija**».
- `docs/hardware.md:83-85` — las tres decisiones pendientes de instalación siguen
  sin responder.

Ausencias comprobadas por búsqueda en los 1004 líneas del documento de diseño y
en los 12 documentos de `docs/`:

- **Ningún mecanismo de descubrimiento**: sin mDNS, Bonjour, Zeroconf, SSDP, UPnP,
  ni búsqueda por subred. La palabra «descubrimiento» no aparece.
- **Sin nombre de host ni resolución DNS** para la impresora.
- **Sin entidad de configuración**: el esquema Room (§6.3 del diseño) **no tiene
  tabla `printers` ni `devices`**, así que la IP no tiene dónde persistirse. No hay
  claves de DataStore definidas.
- **Sin configuración de cleartext HTTP**. La impresora se habla por ESC/POS sobre
  TCP 9100, que es texto plano: hará falta `networkSecurityConfig` o
  `usesCleartextTraffic` para hablar con ella y con un backend en la LAN. No hay
  ningunastatement al respecto en toda la documentación.

Esto **no** es un fallo del diseño: es una decisión pendiente correctamente
registrada. Pero bloquea la fase 2 por completo, y conviene decidirla antes de
empezar a escribir el adaptador.

### C3 — Manifiesto incompleto · CRÍTICO · FALTA CONFIGURAR

`app/src/main/AndroidManifest.xml` tiene 6 líneas y solo dos permisos.

Evidencia y lo que falta:

- `app/src/main/AndroidManifest.xml:4-5` — solo `INTERNET` y `ACCESS_NETWORK_STATE`.
- **Falta `CAMERA`.** La fase 3 usa la cámara trasera con CameraX + ML Kit
  (`docs/hardware.md:75-79`, `docs/funciones.md:66-72`). Sin el permiso y sin
  solicitud en runtime, no hay escaneo.
- **Falta `screenOrientation`.** `docs/ui-ux.md:16-38` describe un layout de
  pantalla de venta en horizontal (carta a la izquierda, carrito a la derecha).
  Sin fijar la orientación, la tablet rota y el layout se rompe.
- **Falta el modo kiosco / lock-task.** `docs/runbook.md:78-79` y
  `docs/planificacion.md:63` describen la tablet como terminal fija en el bar, pero
  no hay `DevicePolicyManager`, `startLockTask` ni kiosk de ninguna clase. Sin
  esto, cualquier usuario puede salir de la app con el botón atrás.
- **Falta la política de pantalla encendida / batería.** `docs/runbook.md:78` — «Una
  tablet que se apaga a mitad del servicio es la avería más cara». No hay
  `FLAG_KEEP_SCREEN_ON` ni exención de optimización de batería, y `WorkManager`
  (necesario para la sincronización cada 15 min) **no debe funcionar con Doze
  activo**.
- **Falta `android:label`** con el nombre de la app, que aparece en el ticket
  (`docs/funciones.md:94` — «Datos del negocio (para el ticket)»).
- **Falta `android:allowBackup` explícito.** En un TPV con datos fiscales, el
  respaldo automático en la nube de Google es un riesgo que debería decidirse de
  forma consciente, no heredado por defecto.

### C4 — Sin cifrado de la base de datos · CRÍTICO · **RESUELTO**

> **Resuelto el 2026-10-09.** Decisión del cliente: cifrar. Implementado con
> SQLCipher y la passphrase envuelta por una clave AES del Android Keystore
> (`PassphraseManager.kt`). `PosDatabase.obtener()` pasa la
> `SupportOpenHelperFactory`. Ver «Correcciones aplicadas» al final del documento.

La documentación promete cifrado en cuatro sitios y el código no lo tiene.

Evidencia — la promesa:

- `docs/arquitectura.md:35` — «PERSISTENCIA LOCAL — Room (**SQLite cifrado con
  SQLCipher**)».
- `docs/diseno/2026-10-09-terraza-tpv-design.md:166` — misma frase.
- `docs/diseno/2026-10-09-terraza-tpv-design.md:654` — «Room + SQLCipher | Room se
  mantiene; **se cifra el fichero**».
- `docs/diseno/2026-10-09-terraza-tpv-design.md:751` — «SQLCipher, clave
  generada en el **Android Keystore**, no extraíble».
- `docs/api.md:185` — «Token en almacenamiento cifrado de Android».

Evidencia — la realidad en el momento de la auditoría:

- `gradle/libs.versions.toml:21` — `sqlCipher = "4.6.1"` declarado como versión…
- …pero **no existe ninguna entrada de biblioteca que lo use**, y
  `app/build.gradle.kts:75-77` solo añade `room-runtime`, `room-ktx` y
  `room-compiler`. **La versión está huérfana.**
- `PosDatabase` (`data/db/PosDatabase.kt:42`) no tenía ninguna llamada a
  `openHelperFactory`. La base era **SQLite sin cifrar**.

Consecuencia que se evitaba: las ventas, los importes y la cadena fiscal en curso
quedaban en texto plano en el almacenamiento de la tablet. `docs/legal.md:99-104`
ya razona con precaución sobre no guardar el PAN; el diseño afirmaba proteger la
base local y no lo hacía.

### M1 — La estructura de carpetas documentada no existe · MEDIO · FALTA CONFIGURAR

`docs/modulos.md:93-113` publica un árbol de carpetas completo como si fuera la
estructura del proyecto. Solo existen dos de sus entradas.

Evidencia — el árbol declarado frente al real:

| Declarado en `docs/modulos.md` | ¿Existe? |
|---|---|
| `domain/money/` | Sí |
| `domain/cart/` | Sí |
| `domain/venta/` | **No** |
| `domain/turno/` | **No** |
| `domain/producto/` | **No** |
| `application/puerto/` | **No** |
| `application/casos/` | **No** |
| `data/db/` | Sí |
| `data/remoto/` | **No** |
| `data/prefs/` | **No** |
| `ui/venta/`, `ui/inventario/`, `ui/caja/`, `ui/escaner/`, `ui/config/` | **No** |

El problema no es que falten (son fases futuras), sino que **`docs/desarrollo.md:116-128`
da una lista distinta de lo que falta**:

> | Falta | Cuándo |
> | `ui/` | Fase 1 |
> | `application/` | Fase 1 |
> | `data/remoto/` | Fase 5 |
> | Módulos Hilt | Fase 1 |

Esa lista **no menciona `domain/venta/`, `domain/turno/` ni `domain/producto/`**,
que el mismo repositorio declara en `modulos.md`. Un lector que se fíe de
`desarrollo.md` no sabrá que hay tres paquetes de dominio pendientes.

### M2 — `proguard-rules.pro` no existe · MEDIO · FALTA CONFIGURAR

`app/build.gradle.kts:31` lo referencia y el fichero no está.

Evidencia:
- `app/build.gradle.kts:31` — `proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")`.
- `ls app/*.pro` → «cannot access 'app/*.pro': No such file or directory».

Comportamiento real, comprobado ejecutando la tarea:

```
> Task :app:minifyReleaseWithR8
Supplied proguard configuration does not exist:
  C:\Users\yo\repo\LA_TERRAZA\app\proguard-rules.pro
BUILD SUCCESSFUL
```

Es **un aviso, no un error**: el release compila. Pero implica que **R8 corre sin
ninguna regla del proyecto**. Las librerías aportan sus propias reglas de
consumidor, así que Room y Hilt sobreviven; lo que **no** tiene reglas propias son
los serializadores de `kotlinx.serialization` (fase 5) y cualquier reflexión futura.
No es urgente, pero crear el fichero vacío antes de la fase 5 evita que la primera
clase `@Serializable` desaparezca en un APK de release y solo se detecte en el
bar.

### M3 — Dependencias declaradas y nunca usadas · MEDIO · FALTA CONFIGURAR

Cinco dependencias se compilan en cada build y no las usa ni una línea de código.
No rompen nada, pero **inflan el APK y falsean la sensación de avance**.

Evidencia (búsqueda en `app/src/main/` y `app/src/test/`, 0 resultados en todos los casos):

| Dependencia | Declarada en | ¿Usada? |
|---|---|---|
| Compose (`ui`, `material3`, `icons`, `bom`, `tooling`) | `app/build.gradle.kts:67-73` | **No** — no hay una sola línea con `androidx.compose` |
| Hilt (`hilt-android` + `ksp hilt-compiler`) | `app/build.gradle.kts:79-80` | **No** — ni `@Inject`, ni `@Module`, ni `@Provides`, ni `@HiltAndroidApp` |
| `kotlinx-serialization-json` | `app/build.gradle.kts:83` | **No** — ni `@Serializable` |
| `turbine` | `app/build.gradle.kts:86` | **No** — no hay ningún `Flow` en el dominio |
| `kotlinx-coroutines-test` | `app/build.gradle.kts:87` | **No** — ningún `runTest` |

Además, **en el catálogo y sin usar en ningún `build.gradle.kts`**:

- `gradle/libs.versions.toml:48` — `androidx-sqlite-bundled` (alias declarado, nunca aplicado).
- `gradle/libs.versions.toml:66` — plugin `kotlin-jvm`, nunca aplicado.
- `gradle/libs.versions.toml:27` — versión `mockk` declarada, sin alias de biblioteca.

Nota: `androidx.activity.compose` (línea 65) tampoco se usa todavía, pero es
correcto que esté — accompanies a la Activity de la fase 1.

### M4 — Sin CI · MEDIO · FALTA CONFIGURAR

El diseño define un pipeline completo que no existe.

Evidencia:
- `docs/diseno/2026-10-09-terraza-tpv-design.md:804-807` — el pipeline: «1. Commit
  → 2. Tests → 3. Lint ──► Detekt + ktlint → … 5. Distribución ► canal interno de
  Play».
- No existe `.github/` (`ls .github` → «No such file or directory»).
- No existe `detekt.yml` ni `.editorconfig`, pese a que el diseño los nombra.
- `docs/desarrollo.md:94-104` define una lista de comprobaciones previas a subir
  cambios, pero es manual.

Sin CI, la regla de `docs/planificacion.md:108-114` («Un cambio por fase… Un
`main` con la fase 3 a medias») depende de que alguien se acuerde.

### M5 — Cero pruebas de la capa de datos · MEDIO · FALTA IMPLEMENTAR

Las 28 pruebas cubren el dominio y nada más. **Los 5 DAOs no están verificados**,
y son donde vive el dato que no se puede recuperar.

Evidencia:
- Los tres ficheros de prueba están en `app/src/test/java/es/laterraza/tpv/domain/`.
  No existe `app/src/test/java/es/laterraza/tpv/data/`.
- `docs/desarrollo.md:52-53` afirma: «Las pruebas de `data/db` usan una base Room
  en memoria, así que los DAOs se verifican sin dispositivo». **Eso describe lo que
  debería pasar, no lo que pasa: no existe ninguna.**

Lo que queda sin probar, y es lo que más duele que falle:

- `Daos.kt:146` — `openShift()`: la garantía de «un solo turno abierto», que el
  propio comentario llama «una restricción de la base».
- `Daos.kt:106` — `recordSaleWithOutbox()`: la transacción que sostiene el modo sin
  conexión. **Si esta transacción no es atómica, se pierde una venta.** Es, con
  diferencia, el método más importante del proyecto y no tiene ni un test.
- `Daos.kt:52` — `decrementStock()`: la guarda `AND stock >= :qty` que evita stock
  negativo.

Es FALTA IMPLEMENTAR (fase 1), pero ** deserves prioridad dentro de esa fase**: son
tests de integración con base en memoria, sin emulador, y protegen pérdida de datos.

### M6 — `testInstrumentationRunner` sin instrumentación · MEDIO · FALTA IMPLEMENTAR

Evidencia:
- `app/build.gradle.kts:25` — `testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"`.
- **No existe `app/src/androidTest/`** (`ls app/src/` → solo `main/` y `test/`).
- No hay ninguna dependencia `androidx.test` ni Espresso declarada.

Inofensivo hoy, pero el runner apunta a una clase de una librería que no está en el
grafo de dependencias. Cuando alguien añada el primer test instrumentado, fallará
por dependencia ausente y perderá tiempo diagnosing algo que no es el problema.

### M7 — No hay forma de cerrar una venta · MEDIO · FALTA IMPLEMENTAR

Fase 1, esperado. Se documenta porque el hueco es total y define el trabajo de la
fase siguiente.

Evidencia:
- `docs/arquitectura.md:24` declara los puertos `CardPaymentPort`,
  `ReceiptPrinterPort`, `CashDrawerPort`, `BarcodePort`, `FiscalPort`, `SyncPort`.
  **Ninguno existe en el código.**
- `docs/modulos.md:58-68` muestra `PrinterPort` y `FiscalPort` con sus firmas.
  Ninguno existe.
- `docs/modulos.md:21` — casos de uso `RegistrarVenta`, `CerrarTurno`,
  `EscanearCodigo`, `Sincronizar`. Ninguno existe.
- El patrón `recordSaleWithOutbox` está implementado en `Daos.kt:106` pero **no hay
  nada que lo llame**: no hay capa de aplicación.

### M8 — Contrato API y modelo local no coinciden · MEDIO · **RESUELTO**

> **Resuelto el 2026-10-09.** Decisión del cliente: añadir `shift_id` ahora,
> mientras el esquema sigue en `version = 1`. Implementado en `SaleEntity` con
> clave foránea a `cash_shifts` e índice propio; `SaleDao.salesOfShift()` da el
> soporte que necesita el arqueo. La discrepancia de `ticket_number` se
> documenta abajo y se resuelve en el mapper de la fase 5.

`docs/api.md` y el esquema Room discrepan en dos puntos concretos.

Evidencia — el contrato (`docs/api.md:45-52`):

```json
"ticket_number": 1042,      ← entero
...
"shift_id": "...",          ← campo que no existe en el modelo local
```

Evidencia — el modelo local:

- `SaleEntity.kt:40` — `val ticketNumber: String`, y el esquema confirma
  `ticket_number TEXT NOT NULL` (`app/schemas/.../1.json`, tabla `sales`).
- `SaleEntity.kt` **no tenía ningún campo `shift_id`** (búsqueda de `shift` en el
  fichero: 0 resultados).

Consecuencias concretas:

1. **Tipo**: si el backend devuelve `1042` y el modelo es `String`, la conversión
   tiene que ser explícita en el mapper. No es grave, pero es una decisión que
   conviene fijar antes de escribir el cliente HTTP.
2. **La ausencia de `shift_id` en `SaleEntity` era un hueco de diseño serio.**
   `docs/funciones.md:10-12` dice que una venta sin turno se marca como tal, y
   `SaleEntity` no tenía ningún campo para marcarla. Tampoco había columna para
   el aviso «sin turno no hay arqueo posterior». Sin `shift_id` no se puede saber
   a qué turno pertenece una venta, y **el arqueo de la fase 4 depende de eso**
   (`CashShiftEntity.discrepancyCents` compara contra las ventas del turno).

**Cómo se resolvió.** `SaleEntity` tiene ahora `shiftId: String?`, con clave
foránea a `cash_shifts` (`onDelete = NO_ACTION`: no se puede borrar un turno que
ya tiene ventas) e índice propio, porque el arqueo las lista en cada cierre. Es
**nullable a propósito**: se puede cobrar sin turno abierto y esa venta es válida;
lo que ocurre es que queda fuera de todo arqueo posterior. `SaleDao.salesOfShift()`
excluye las ventas anuladas, que no han entrado en caja y harían aparecer un
descuadre que en realidad es una cancelación.

Se hizo ahora y no en la fase 1 porque `PosDatabase.kt` estaba en `version = 1`:
añadir columnas después habría exigido una `Migration`, que es exactamente lo que
este proyecto se obliga a no hacer a la ligera.

### M9 — Comentario del `.gitignore` desactualizado · MEDIO · FALTA CONFIGURAR

Evidencia:
- `.gitignore:38-48` — «El repositorio git real está un nivel arriba
  (`C:\Users\yo\repo`), y este fichero no se aplica a rutas de fuera. Para que estas
  reglas protegieran el repositorio entero habría que moverlas al `.gitignore` de la
  raíz, con prefijo `LA_TERRAZA/`.»

Realidad verificada: `git rev-parse --show-toplevel` →
`C:/Users/yo/repo/LA_TERRAZA`. **LA_TERRAZA es ahora su propio repositorio**, con
45 ficheros versionados, árbol limpio y su propio commit. El comentario describe
una situación que ya no existe y va a confundir a quien lea el fichero.

Lo que **sí** está bien y conviene preservar: `local.properties` está correctamente
excluido (`git check-ignore` lo confirma; no está en `git ls-files`), no hay
ningún keystore ni `.jks` versionado, y los esquemas Room sí están versionados
(`app/schemas/.../1.json`), como el propio `.gitignore:26-28` explica.

### B1 — `android.builtInKotlin` citado pero no presente · BAJO · FALTA CONFIGURAR

- `app/build.gradle.kts:3-4` — «Necesario porque `android.builtInKotlin=false`: KSP
  (Room, Hilt) no funciona con el Kotlin integrado de AGP 9».
- `app/build.gradle.kts:43` — «Con `android.builtInKotlin=false` vuelve el bloque
  clásico de Kotlin».
- `gradle/libs.versions.toml:4-7` — mismo argumento.

**La propiedad no está en `gradle.properties`.** El build funciona (verificado), así
que el valor por defecto de AGP 8.13 es el correcto, pero los comentarios describen
un ajuste que nadie ha hecho. Si alguien lo añade mal, o si sube AGP, la explicación
será engañosa.

### B2 — Sin `LICENSE` · BAJO · FALTA CONFIGURAR

No hay `LICENSE` en el repositorio, y `README.md:90` publica una URL de GitHub
(`https://github.com/SADOCKDOG/LA_TERRAZA.git`) que implica distribución. El
software propio de facturación sin licencia declarada es una ambigüedad legal
evitable.

### B3 — Sin `.editorconfig` ni `detekt.yml` · BAJO · FALTA CONFIGURAR

Ambos se nombran en `docs/diseno/2026-10-09-terraza-tpv-design.md:804` y no existen.
Menor: `docs/desarrollo.md:83-92` sí define convenciones, y se están respetando
(los comentarios explican «por qué», el dominio no importa Android). Es un hueco de
automatización, no de criterio.

### B4 — Sin modelo de roles · BAJO · FALTA DECIDIR

> **Parcialmente resuelto en la fase 1.** `operator_id` ya no existe: la venta
> guarda `employee_id`, un empleado de la tabla `employees`, y las cuentas, las
> líneas y la auditoría guardan quién las abrió, creó o anuló. De momento hay un
> solo empleado, el Encargado, sin PIN ni roles; eso llega con la caja (fase 4).

- `SaleEntity.kt:63` — `operator_id TEXT NOT NULL`: **texto libre**, sin tabla de
  usuarios ni FK.
- `docs/planificacion.md:52` — pregunta abierta nº 5: «¿Qué roles de usuario habrá?
  (camarero, encargado)». Sin respuesta.
- `docs/funciones.md:78` — «Toda corrección deja rastro **con usuario y hora**».
- `docs/api.md:192` — el backend «no tiene gestión de usuarios. Un local, una
  terminal».

Consecuencia: hoy no hay forma de **saber quién cobró una venta**. En el arqueo de
la fase 4 y ante una reclamación, `operator_id` será un string que nadie ha
validado. La decisión de «terminal única sin login» es defendible para un bar de
5 personas; lo que falta es **escribirla y romper la obligación de escribir
`operator_id` a mano**.

### B5 — Estados sin flujo que los produzca · BAJO · FALTA IMPLEMENTAR

> **Parcialmente resuelto en la fase 1.** `PaymentMethod` ya no existe: el
> método va en `sale_payments.method`, con los valores de `MetodoPago`, y no hay
> un «otro» genérico. Siguen sin flujo `SaleStatus.REFUNDED` (devoluciones) y la
> pantalla de intervención de `SyncState.FAILED`.

- `States.kt:22` — `PaymentMethod.OTHER`.
- `States.kt:36` — `SaleStatus.REFUNDED`.
- `States.kt:70` — `SyncState.FAILED`, documentado como «requiere intervención», sin
  ninguna pantalla de intervención.

`docs/funciones.md:61-64` describe la venta anulada pero **no documenta la
devolución**, que es lo que `REFUNDED` representa. Hueco menor de cobertura
documental.

### B6 — UI documentada e inexistente · BAJO · FALTA IMPLEMENTAR

> **Parcialmente resuelto en la fase 1.** Existen las pantallas del Core: Sala,
> Cuenta, Cobro en efectivo, Precuenta y Ticket. Faltan las de la comandera
> (fase 3), la caja (fase 4) y el cobro con tarjeta (fase 6).

`docs/ui-ux.md` y `docs/funciones.md` describen 5 pantallas con detalle real
(layout, densidad, estados de hardware, objetivos de 64 dp, TalkBack). Ninguna
existe. Es FALTA IMPLEMENTAR y la documentación es buena y utilizable; se anota
solo porque el tree de `docs/` puede leerse como descripción de lo que hay.

### B7 — `minSdk = 26` justificado por BLE que no se usa · BAJO · FALTA DECIDIR

> **Parcialmente resuelto.** El enlace a la impresora ya no está pendiente: es
> **Wi-Fi**, con ESC/POS sobre TCP 9100 (`docs/hardware.md`). El hallazgo se
> mantiene en pie por lo de BLE, que sigue sin cubrirse. Ver abajo.

- `app/build.gradle.kts:18-20` — «26 y no 24: BLE para lectores de tarjetas y suelo de
  seguridad razonable».
- `docs/hardware.md:29-31` — el diagrama mostraba el enlace a la impresora como
  «USB/BT/Red», **sin decidir cuál**. *Corregido: ahora dice Wi-Fi.*

ElSumUp Air queda fuera de alcance (`docs/hardware.md:9`), así que **no hay ningún
lector BLE que justifique `minSdk = 26`**. Sube el suelo de compatibilidad sin
necesidad. No es un problema (26 es razonable para una app de pago), pero el
razonamiento documentado y el hardware real no coinciden.

### B8 — `Cents.percent()` usa `Double` · BAJO · FALTA IMPLEMENTAR

- `Cents.kt:32-33` — `Cents(Math.round(value.toDouble() * percent / 100.0).toLong())`.

`docs/desarrollo.md:88` establece la convención «Céntimos enteros, **nunca
`Double`**», y `Cents.kt:6-7` afirma «No existe ningún `Double` en el dominio». El
resultado es correcto para importes realisticos (`Math.round` sobre un doble es
exacto hasta 2^53), y los tests lo cubren (`CentsTest.kt:50-61`). Pero es una
excepción no documentada a una regla escrita en mayúsculas. Lo mismo aplica a B9.

### B9 — `splitIncludingVat` usa `Double` en el punto de IVA · BAJO · FALTA IMPLEMENTAR

- `VatRate.kt:36` — `val netValue = Math.round(gross.value.toDouble() * 100.0 / (100 + percent))`.

Es el cálculo **fiscal** del sistema. La doc promete aritmética entera explícita
(`docs/modelo-datos.md:30` — «Con enteros: `500 * 100 / 121 = 413` céntimos»).
Correcto para importes reales, y la invariante `net + tax == gross` se verifica en
`VatRateTest.kt:48-62` sobre 9000 importes. Merece una nota, no un cambio.

### B10 — Sin normalización de IVA por tipo · BAJO · FALTA IMPLEMENTAR

`Cart.kt:99-102` suma las bases y las cuotas **línea a línea**. Es matemáticamente
correcto (`net + tax == gross` se cumple), pero **no agrupa por tipo de IVA**, que es
lo que exige el desglose del ticket. `docs/funciones.md` y `docs/ui-ux.md:35`
 («IVA incluido 2,15 €») no especifican el desglose por tipo, así que **no es una
inconsistencia con la documentación**: es una necesidad de la fase 1 que conviene
tener en la cabeza antes de escribir la pantalla de venta.

---

## Lo que está bien

Para no volver a revisarlo:

- **El dominio es sólido y está bien probado.** 28 tests en verde
  (`app/build/test-results/`: 28 tests, 0 fallos), verificado ejecutando
  `:app:testDebugUnitTest`.
- **La invariante `net + tax == gross` se comprueba en cada construcción**, no solo
  en los tests (`Cart.kt:104-111`, `VatRate.kt:60-64`). Es exactamente la decisión
  correcta para un sistema fiscal: el error se detecta al construir el carrito, no a
  las tres de la mañana en el arqueo.
- **El reparto de IVA se calcula como diferencia** (`VatRate.kt:39`), lo que hace la
  igualdad exacta por construcción en lugar de por suerte.
- **`VatRate` es un `value class` sobre `Int`, no un `enum`** (`VatRate.kt:15-16`),
  con el motivo escrito: un TPV que exige recompilar para cambiar un tipo de IVA no
  es operable. Correcto.
- **El esquema Room exportado coincide exactamente con la documentación.** Verificado
  contra `docs/modelo-datos.md:44-74`: 6 tablas, 11 índices, y los recuentos de
  columnas coinciden uno a uno (11/16/9/12/9/8). Es la clase de verificación que
  suele fallar y aquí no falla.
- **`recordSaleWithOutbox` está en una sola transacción** (`Daos.kt:105-110`), que es
  la propiedad que sostiene el modo sin conexión.
- **`decrementStock` hace la comprobación en el `WHERE`, no en un `if` de Kotlin**
  (`Daos.kt:51-52`). Dos cajas cobrando a la vez no pueden dejar stock negativo.
- **`openShift` comprueba e inserta en la misma transacción** (`Daos.kt:145-150`).
- **Sin `fallbackToDestructiveMigration()`**, con el motivo escrito a fondo en
  `PosDatabase.kt:9-29`. Es la decisión de diseño más importante del proyecto de
  persistencia.
- **`prev_huella` y la huella propia son campos separados** (`FiscalRecordEntity.kt:44-51`),
  lo que hace casi imposible invertir la cadena por accidente.
- **Los esquemas Room están versionados** (`.gitignore:26-28` lo justifica
  explícitamente) — es lo que permite escribir y probar la primera `Migration`.
- **La documentación distingue lo implementado de lo planificado sin ambiguüedad**:
  `docs/planificacion.md:12` marca la fase 0 y `README.md:9-11` dice «en
  construcción». Es raro y muy valioso.
- **`docs/legal.md:45-57` marca con precisión lo verificado en fuente oficial y lo
  que no**, y no escribe ninguna interpretación propia sobre el punto abierto.
- **El trapo de los drivers simulados está documentado como trapo**
  (`docs/diseno/...:101-106`: `delay(600)`, `random()`, bytes del cajón «sin
  asignar destino»). Nadie puede confundir el prototipo con el producto.
- **La documentación del hardware es utilizable tal cual**: bytes ESC/POS exactos
  (`0x1B 0x70 0x00 0x19 0xFA`, `GS V 66 0`), la advertencia de CP437 vs UTF-8, y la
  explicación de por qué el cajón no necesita integración aparte.
- **Las herramientas de `tools/` funcionan**: `scan_texto.py` → 38 ficheros, 0
  problemas; `check_enlaces.py` → 45 enlaces internos, 0 rotos.
- **El repositorio está limpio**: 45 ficheros versionados, sin `local.properties`,
  sin keystores, sin secretos.
- **El build funciona**: `:app:testDebugUnitTest` y `:app:assembleRelease`
  completan correctamente (con el `JAVA_HOME` correcto, ver más abajo).

---

## Dependencias externas pendientes

### Bloquean una fase concreta

| # | Dependencia | Bloquea | Estado | Dónde está registrada |
|---|---|---|---|---|
| 1 | **Proveedor de pago** (SDK + contrato) | Fase 6 | Sin elegir | `docs/planificacion.md:47` |
| 2 | **Asesor fiscal**: ¿autoriza software propio? | Fase 7 | Sin consultar | `docs/planificacion.md:48`, `docs/legal.md:110-113` |
| 3 | ~~**¿SL o autónomo?**~~ | Fase 7 | ✅ **Resuelto: autónomo.** La fecha límite es el **1 de julio de 2027** | `docs/planificacion.md`, `docs/legal.md` |
| 4 | ~~**¿En qué red está la impresora?**~~ / **¿qué IP tiene?** | Fase 2 | ✅ **Red decidida: Wi-Fi.** Falta solo la **IP** | `docs/hardware.md`, `docs/planificacion.md` |
| 5 | **Carta de productos y precios** | Fase 1 | Sin entregar | `docs/planificacion.md:53` |
| 6 | **NIF del negocio y datos fiscales del titular** | Fases 1 y 7 | Sin entregar | `docs/planificacion.md:51`, `docs/legal.md:114` |
| 7 | **Roles de usuario** (camarero, encargado) | Fase 4 | Sin decidir | `docs/planificacion.md:52` |

### Acciones de configuración que necesitan una persona

| # | Acción | Por qué no la puede hacer el código |
|---|---|---|
| A1 | **Asignar IP fija a la impresora** en el router (reserva DHCP) | Toca la configuración del router del bar |
| A2 | ~~**Confirmar el protocolo**~~ y **dar la IP de la impresora** | El protocolo ya está decidido (Wi-Fi). Solo falta la IP, que hay que leer del router o de la propia impresora |
| A3 | **Elegir cómo se guarda el token**: `EncryptedSharedPreferences` o DataStore + Keystore | Requiere `androidx.security` y decisión de modelo de amenaza |
| A4 | **Arreglar el `JAVA_HOME` global** de la máquina | El ADR documenta que apunta a un JBR dañado (`docs/adr/0001-stack-tecnologico.md:101-109`). Verificado: falla con «could not open `jbr\lib/jvm.cfg`». Mientras tanto hay que exportar `JAVA_HOME=/c/Program Files/Java/jdk-21.0.12` |
| A5 | **Proteger la tablet como terminal**: kiosco, pantalla encendida, exempted de Doze | Configuración del dispositivo + del sistema operativo |

### Nota sobre el estado de la nube

El backend **no existe**. `docs/api.md:3-5` lo asume explícitamente («el backend
todavía no exista»). El contrato está bien definido —principios, idempotencia,
cuarentena en 422, códigos de estado, tabla de reintentos— y `docs/arquitectura.md:688-710`
dibuja el despliegue (Hetzner + Cloudflare Tunnel, sin puertos abiertos). **La
fase 5 es trabajo real, no integración**: hay que escribirlo entero.

---

## Nota sobre el orden sugerido

Si el objetivo es **tener algo vendiendo en el bar lo antes posible**, el orden de
ataque que menos bloqueos tiene es:

1. ~~Cerrar **C4** (cifrado) y **M8** (`shift_id` en `SaleEntity`)~~ — **hecho el
   2026-10-09.** Ambos tocaban el esquema, y `PosDatabase` estaba en
   `version = 1`; cuanto más tarde se cerraran, más cara sería la `Migration`.
2. Cerrar la decisión **C2** (IP de la impresora + mecanismo de descubrimiento) —
   bloquea la fase 2 entera. El enlace ya está decidido (**Wi-Fi**); queda la IP
   y el método de descubrimiento.
3. Fase 1: `MainActivity`, `res/`, módulos Hilt (**C1**, **C3**), más las pruebas
   de `data/db` (**M5**), que son baratas y protegen pérdida de ventas.
4. Fases 2 y 3 con el hardware delante, que es donde el diseño demuestra su valor.

---

## Correcciones aplicadas

Registro de lo que se cambió **después** de esta auditoría, para que no vuelva a
contarse como pendiente.

### 2026-10-09 — Cuatro decisiones del cliente y dos correcciones

| Decisión del cliente | Respuesta | Qué se hizo |
|---|---|---|
| ¿Cifrar la base de datos? | **Sí** | Resuelve **C4**. `net.zetetic:sqlcipher-android` en `libs.versions.toml`, `implementation(libs.sqlcipher.android)`, `PassphraseManager.kt` y `openHelperFactory` en `PosDatabase.obtener()` |
| ¿`shift_id` en `SaleEntity` ahora? | **Sí** | Resuelve **M8**. Columna `shift_id` nullable, FK a `cash_shifts` con `NO_ACTION`, índice propio y `SaleDao.salesOfShift()` |
| ¿Cómo se conecta la impresora? | **Por Wi-Fi** | Actualiza **B7** parcialmente y la acción **A2**. El protocolo no cambia: ya era ESC/POS sobre TCP 9100 |
| ¿SL o autónomo? | **Autónomo** | Cierra la dependencia 3. El RRSIF es obligatorio desde el **1 de julio de 2027**, no desde el 1 de enero |

Correcciones de documentación y de limpieza posteriores a esta auditoría:

| # | Qué se corrigió |
|---|---|
| M2 | `app/proguard-rules.pro` creado con las reglas de `kotlinx.serialization`. R8 ya no avisa de que la configuración del proyecto no existe |
| M9 | El `.gitignore` ya no afirma que el repositorio real está un nivel arriba. Este repositorio **es** LA_TERRAZA |
| M1 | `docs/desarrollo.md` incluye la estructura de carpetas que faltaba, y `modulos.md` ya no afirma que la base está «pendiente de decidir» |

**Lo que sigue abierto** y no se ha tocado: **C1** (no existe `MainActivity`, ni
`Application`, ni `res/`), **C2** (falta la IP de la impresora y un mecanismo de
descubrimiento), **C3** (manifiesto incompleto) y el resto de medios y bajos que
no aparecen en la tabla anterior.

Las fases 6 y 7 pueden seguir bloqueadas: no bloquean nada de lo anterior.