# Fase 7, entrega 1: exportar la copia de seguridad y el aviso — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que el encargado fije una contraseña de copias y exporte, con «Guardar como», una copia cifrada y completa de la base de la caja a la carpeta que elija (Drive, pendrive o la tablet), con «Última copia» a la vista y un aviso tras el Z cuando pasen más de 7 días.

**Architecture:** Las reglas (nombre del fichero, días, aviso, contraseña y cabecera) son funciones puras del dominio. Tres puertos aíslan Android: `AlmacenCopias` (contraseña y última copia en preferencias, la contraseña cifrada con el Keystore), `FotoCifrada` (la foto de la base con `sqlcipher_export` en una conexión aparte, comprobada antes de soltarla) y `DestinoCopia` (escribir y releer por el `ContentResolver`). Los casos de uso los usa una pestaña nueva de Gestión, «Copias», y el último paso del cierre de caja.

**Tech Stack:** Kotlin, Room/SQLCipher (`net.zetetic:sqlcipher-android` 4.6.1, esquema 17 sin cambios), Hilt, Compose M3 (`ActivityResultContracts.CreateDocument`), `SharedPreferences`, JUnit/Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-25-fase7-copias-1-exportar-design.md`

## Global Constraints

- Esquema sin cambios: sigue en `version = 17`. Sin dependencias nuevas (tampoco de pruebas).
- Nada por red: la app no envía nada; el fichero lo escribe el `ContentResolver` en la carpeta que elige el encargado.
- La contraseña de las copias y la «Última copia» viven **fuera de la base**, en las preferencias `copias`; la contraseña, cifrada con `CifradorKeystore`. Nunca en claro en preferencias, registros (`Log`), el Registro de Gestión, mensajes ni ficheros.
- La copia es **toda la base** (todas las tablas), cifrada con SQLCipher y la contraseña de las copias, precedida de la cabecera en claro `LTCOPIA;formato=1;esquema=<N>\n` (ASCII). Nada de datos del bar en claro.
- La foto no puede retener la escritura de la base: se hace en una **conexión SQLCipher propia** sobre `terraza.db`, no en la de Room; un cobro no espera más de 1 s por ella.
- Los temporales van en `cacheDir/copias/` y se borran siempre, también si algo falla.
- «Copia guardada» solo si lo escrito en el destino se relee y su SHA-256 coincide con el del temporal ya comprobado.
- Contraseña: mínimo **8** caracteres, escrita dos veces.
- Nombre propuesto: `laterraza-copia-AAAA-MM-DD-HHMM.ltcopia`, hora de `Europe/Madrid`. Tipo MIME `application/octet-stream`.
- Aviso: días naturales de `Europe/Madrid` entre la fecha de la última copia y hoy; **más de 7** o ninguna copia → aviso. Solo en la caja (Core), cuando el cierre ya terminó (paso «Hecho»).
- Textos exactos (pestaña y aviso):
  - Pestaña «Copias».
  - «Última copia: dd/MM/yyyy HH:mm · <fichero>» / «Aún no hay ninguna copia».
  - Campos «Contraseña de las copias» y «Repítela»; botones «Guardar contraseña» / «Cambiar contraseña».
  - Errores «Mínimo 8 caracteres» y «Las dos contraseñas no coinciden».
  - Texto fijo «Apúntala fuera de la tablet: si la tablet se rompe, sin ella la copia no sirve.»
  - Mensajes «Contraseña guardada» y «Contraseña cambiada. Las copias anteriores siguen con la contraseña antigua.»
  - Sin contraseña: «Fija la contraseña de las copias para poder exportar.»
  - Botón «Exportar copia»; mientras dura, «Exportando…».
  - «Copia guardada: <fichero>» / «No se pudo guardar la copia. Prueba otra vez o elige otra carpeta.»
  - Aviso: «Hace N días que no hay copia» o «Aún no hay ninguna copia de seguridad». Para el encargado, «Exportar ahora» y «Más tarde». Para otro, «El encargado la hace en Gestión › Copias.» y «Entendido».
  - Evento del Registro «Copia exportada».
- Cancelar el «Guardar como» no muestra nada ni apunta nada.
- Solo el encargado ve la pestaña y usa los casos de Copias (`exigirEncargado`); el aviso lo ve quien cierra.
- Textos y comentarios en español con tildes. Ficheros con LF.
- Pruebas: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.12"; ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug` (PowerShell). Nunca dos Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (mensaje en fichero, `git commit -F`). Sin amend, reset, push, force push ni `git clean -x`. No tocar `wip/agp9-android-studio`.
- Prohibido usar adb, leer `PRIVATE/`, `keystore.properties` o `local.properties`, y descargar binarios.

## Review Focus

1. Un cobro durante la exportación: la venta entra entera o no entra, y el cobro no se bloquea (tarea 3: conexión propia, transacción de lectura; tarea 7: en el bar).
2. Disco lleno o destino que falla a mitad de escritura: mensaje de error, «Última copia» sin cambiar y sin temporales (tarea 2).
3. El encargado renombra el fichero en el «Guardar como»: «Última copia» y el Registro llevan el nombre real, no el propuesto (tareas 2 y 3).
4. Cambio de hora y medianoche: una copia de las 00:30 de Madrid cuenta en el día de Madrid, no en UTC (tarea 1).
5. Contraseña con espacios, tildes o «ñ»: se guarda tal cual y la copia se abre con ella (tareas 1 y 3).

---

### Task 1: Reglas de las copias (dominio puro)

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/copias/Copias.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/copias/CopiasTest.kt`

**Interfaces:**
- Produces:
  - `const val MINIMO_CONTRASENA = 8`, `const val DIAS_AVISO = 7`, `const val EXTENSION_COPIA = "ltcopia"`, `const val FORMATO_COPIA = 1`, `val ZONA_COPIAS: ZoneId = ZoneId.of("Europe/Madrid")`.
  - `fun nombreCopia(ts: Long, zona: ZoneId = ZONA_COPIAS): String`.
  - `fun diasSinCopia(ultimaTs: Long?, ahora: Long, zona: ZoneId = ZONA_COPIAS): Int?` (null sin copia; días naturales).
  - `fun necesitaAviso(dias: Int?): Boolean` (null o > 7).
  - `enum class ErrorContrasena { CORTA, NO_COINCIDEN }`, `fun validarContrasena(una: String, otra: String): ErrorContrasena?` (sin recortar; cuenta caracteres, no bytes).
  - `data class CabeceraCopia(val formato: Int, val esquema: Int)`, `fun cabeceraCopia(esquema: Int): ByteArray`, `fun leerCabecera(bytes: ByteArray): CabeceraCopia?` (null si no empieza por `LTCOPIA;`, o si le falta el salto de línea o algún campo).

- [ ] **Step 1: Pruebas que fallan** (`CopiasTest`):
  - `nombreCopia` del 25/11/2026 13:30 de Madrid → `"laterraza-copia-2026-11-25-1330.ltcopia"`; las 00:30 del 1/11 en Madrid (23:30 UTC del 31/10) → `…-2026-11-01-0030…` (Review Focus 4).
  - `diasSinCopia`: null → null; copia hoy → 0; ayer a las 23:59 y ahora a las 00:01 → 1; hace 8 días → 8; a través del cambio de hora de octubre siguen siendo días naturales.
  - `necesitaAviso`: null → true, 7 → false, 8 → true, 6 → false.
  - `validarContrasena`: `"1234567"` → `CORTA`; `"12345678"`/`"12345679"` → `NO_COINCIDEN`; `"año pañuelo"`/igual → null; `"ñ ñ ñ ñ "` (8 caracteres con espacios) → null (Review Focus 5).
  - `cabeceraCopia(17)` = bytes ASCII de `"LTCOPIA;formato=1;esquema=17\n"`; `leerCabecera` de eso seguido de bytes cualquiera → `CabeceraCopia(1, 17)`; de `"SQLite format 3"` → null; de cabecera sin `\n` → null.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*domain.copias.CopiasTest"` → FAIL (no compila).
- [ ] **Step 3: Implementar** con `java.time` y `Locale.ROOT`.
- [ ] **Step 4:** mismo comando → PASS.
- [ ] **Step 5: Commit** («Copias: reglas del nombre, los días, la contraseña y la cabecera»).

---

### Task 2: Casos de uso de las copias

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/application/copias/Copias.kt` (puertos y casos de uso)
- Modify: `app/src/main/java/es/laterraza/tpv/application/Puertos.kt` (`TipoEvento.COPIA_EXPORTADA = "BACKUP_EXPORTED"`, `TipoEntidad.COPIA = "backup"`)
- Modify: `app/src/test/java/es/laterraza/tpv/application/Fakes.kt` (falsos de los tres puertos y su sitio en `Escenario`)
- Test: `app/src/test/java/es/laterraza/tpv/application/copias/CopiasCasosTest.kt`

**Interfaces:**
- Consumes: tarea 1; `SesionEncargado`/`exigirEncargado`, `SesionTablet.actor()`, `esEncargado(empleadoId)`, `AuditLog`, `Clock`, `IdGenerator`, `nuevoEvento`.
- Produces:
  - `data class UltimaCopia(val ts: Long, val fichero: String)`.
  - `interface AlmacenCopias { suspend fun hayContrasena(): Boolean; suspend fun contrasena(): String?; suspend fun guardarContrasena(contrasena: String); suspend fun ultima(): UltimaCopia?; suspend fun apuntarUltima(copia: UltimaCopia) }`.
  - `interface FicheroCopia : AutoCloseable { val sha256: String; fun abrir(): java.io.InputStream; override fun close() }` (cerrar = borrar el temporal).
  - `interface FotoCifrada { suspend fun crear(contrasena: String): FicheroCopia }` (lanza si no puede; lo que devuelve ya está comprobado y lleva la cabecera).
  - `interface DestinoCopia { suspend fun escribir(destino: String, copia: FicheroCopia); suspend fun sha256(destino: String): String; suspend fun nombre(destino: String): String? }` (`destino` = URI en texto).
  - `sealed class ErrorCopias(mensaje: String, causa: Throwable? = null) : Exception(mensaje, causa)` con `class SinContrasena`, `class Contrasena(val error: ErrorContrasena)` y `class NoGuardada(causa: Throwable? = null)`; los mensajes son los textos de la pantalla (Global Constraints).
  - `data class EstadoCopias(val hayContrasena: Boolean, val ultima: UltimaCopia?)`.
  - `class ConsultarCopias` → `suspend operator fun invoke(): EstadoCopias`.
  - `class FijarContrasenaCopias` → `suspend operator fun invoke(una: String, otra: String): Boolean` (true si ya había una: es un cambio).
  - `class ExportarCopia` → `suspend operator fun invoke(destino: String, nombrePropuesto: String): UltimaCopia`.
  - `data class AvisoCopia(val dias: Int?, val puedeExportar: Boolean)`, `class AvisoCopiaTrasCierre` → `suspend operator fun invoke(): AvisoCopia?` (null si no toca).
- `ExportarCopia`: `exigirEncargado`; sin contraseña → `SinContrasena`; `foto.crear(...)` dentro de `use {}`; `destino.escribir`; si `destino.sha256(destino) != copia.sha256` → `NoGuardada`; cualquier otra excepción del destino o de la foto → `NoGuardada` (con la causa, sin la contraseña en el mensaje); solo al final `apuntarUltima(UltimaCopia(reloj.ahora(), destino.nombre(destino) ?: nombrePropuesto))` y el evento `COPIA_EXPORTADA` (entidad `COPIA`, id = el fichero, datos `{"fichero": <fichero>}`).
- `AvisoCopiaTrasCierre`: no exige encargado; `necesitaAviso(diasSinCopia(...))`; `puedeExportar = esEncargado(sesionTablet.actor().empleadoId)`.

- [ ] **Step 1: Pruebas que fallan** (`CopiasCasosTest`, con los falsos):
  - Consultar sin nada → `EstadoCopias(false, null)`; sin encargado → el error de permiso de siempre.
  - Fijar: `"1234567"` → `Contrasena(CORTA)` y nada guardado; distintas → `NO_COINCIDEN`; primera vez → false y guardada; segunda → true.
  - Exportar sin contraseña → `SinContrasena`, la foto no se crea.
  - Exportar bien → `UltimaCopia(ts del reloj, nombre que da el destino)`, apuntada, un evento `COPIA_EXPORTADA` con `{"fichero": …}`, y el falso de la foto cerrado (Review Focus 3: el destino da `"mi-copia.ltcopia"` y el propuesto era otro → se apunta `"mi-copia.ltcopia"`).
  - El destino falla al escribir (Review Focus 2) o devuelve otro SHA → `NoGuardada`, sin `apuntarUltima`, sin evento, y el fichero cerrado.
  - La foto falla → `NoGuardada`, nada apuntado.
  - Ningún evento ni mensaje de error contiene la contraseña.
  - Aviso: sin copia → `AvisoCopia(null, …)`; copia de hace 8 días → `AvisoCopia(8, …)`; hace 7 → null; `puedeExportar` true con el encargado en la sesión de la tablet y false con un camarero.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*CopiasCasosTest"` → FAIL.
- [ ] **Step 3: Implementar** los puertos, los casos (con `@Inject constructor`) y los falsos.
- [ ] **Step 4:** mismo comando → PASS; y la batería completa en verde.
- [ ] **Step 5: Commit** («Copias: casos de uso de la contraseña, la exportación y el aviso»).

---

### Task 3: Adaptadores Android y Hilt

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/data/copias/AlmacenCopiasAndroid.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/copias/DestinoCopiaAndroid.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/copias/FotoCifradaSqlcipher.kt`
- Create: `app/src/main/java/es/laterraza/tpv/di/CopiasModule.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/copias/AlmacenCopiasAndroidTest.kt`, `DestinoCopiaAndroidTest.kt` (Robolectric)

**Interfaces:**
- Consumes: los puertos de la tarea 2; `Cifrador`/`CifradorKeystore`; `PassphraseManager.claveEnBruto(PassphraseManager.obtener(context))`; `PosDatabase.NOMBRE_BASE`; `cabeceraCopia`.
- Produces: las tres implementaciones enlazadas como `@Singleton` en `CopiasModule`.

`AlmacenCopiasAndroid(prefs, cifrador)`: preferencias `copias` (`const val PREFERENCIAS = "copias"`); la contraseña cifrada en Base64, como `AlmacenPinAndroid`; la última copia en claro (no es secreta); `commit()`.

`DestinoCopiaAndroid(contentResolver)`: `escribir` copia `copia.abrir()` a `openOutputStream(uri, "wt")`; `sha256` relee con `openInputStream`; `nombre` lee `OpenableColumns.DISPLAY_NAME` (null si no hay).

`FotoCifradaSqlcipher(context)`, en `Dispatchers.IO`:
1. Borra lo que quede en `cacheDir/copias/` y crea `foto.db` y `copia.ltcopia` ahí.
2. Abre una conexión propia `net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(<ruta de terraza.db>, <clave en bruto>, null, OPEN_READWRITE, null)`; nunca la de Room.
3. `ATTACH DATABASE '<foto.db>' AS copia KEY '<contraseña con las comillas simples dobladas>'` (fuera de transacción).
4. `BEGIN`. En WAL, esto es una foto de lectura que no retiene al escritor.
   - `SELECT sqlcipher_export('copia')`.
   - `PRAGMA copia.user_version = <user_version de main>`.
   - Para cada tabla de `main.sqlite_master` (`type='table'` y nombre que no empiece por `sqlite_`), `count(*)` en `main` y en `copia` iguales; si no, falla.
   - `COMMIT`. Si aparece `SQLITE_BUSY`, reintenta hasta 3 veces con 200 ms de espera.
5. `DETACH` y cierra.
6. Comprueba la copia: la abre aparte con la contraseña en solo lectura, `PRAGMA user_version` = 17 y `PRAGMA quick_check` = `ok`.
7. Escribe `copia.ltcopia` = `cabeceraCopia(17)` + los bytes de `foto.db`, calcula su SHA-256 y borra `foto.db`.
8. Devuelve un `FicheroCopia` cuyo `close()` borra `copia.ltcopia`.
9. Si falla en cualquier punto, borra los temporales y relanza **sin** la contraseña en el mensaje.

Esta clase usa la librería nativa de SQLCipher y no se puede probar en la JVM: se comprueba en el bar (tarea 7). Mide su duración y la escribe en el log (sin datos).

- [ ] **Step 1: Pruebas que fallan:**
  - `AlmacenCopiasAndroidTest`: sin nada → `hayContrasena` false, `ultima` null; guardar `"año pañuelo"` y leerla → igual; lo guardado en las preferencias no contiene el texto de la contraseña (con un `Cifrador` falso que invierte los bytes); `apuntarUltima` y `ultima` → iguales tras recrear el almacén.
  - `DestinoCopiaAndroidTest`: con un `Uri.fromFile` en un directorio temporal, `escribir` y `sha256` → el SHA del `FicheroCopia` falso; un `Uri` que no se puede abrir → lanza.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*data.copias.*"` → FAIL.
- [ ] **Step 3: Implementar** las tres clases y `CopiasModule`.
- [ ] **Step 4:** mismo comando → PASS; batería completa y `assembleDebug` en verde (Hilt resuelve).
- [ ] **Step 5: Commit** («Copias: adaptadores de Android, foto cifrada con SQLCipher y Hilt»).

---

### Task 4: Pestaña «Copias» en Gestión

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/CopiasPantalla.kt`, `CopiasViewModel.kt`
- Modify: `GestionPantalla.kt` (`Pestana.COPIAS("Copias")` al final; parámetro `copias: CopiasViewModel` y `exportarCopia: Boolean = false`), `GestionViewModel.kt` (`CasosGestion` con los casos de la tarea 2), `RegistroViewModel.kt` (`queEs` → «Copia exportada»; «Después:» = el fichero), `ui/core/Navegacion.kt` (`Destino.Gestion(val pestana: Pestana? = null, val exportarCopia: Boolean = false)`), `MainActivity.kt` (crear el modelo y pasarlo)
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/gestion/CopiasPantallaTest.kt` (Robolectric, con `Escenario`)

**Interfaces:**
- Consumes: los casos de la tarea 2 en `CasosGestion`.
- Produces: `CopiasViewModel(casos: CasosGestion)` con `estado: StateFlow<VistaCopias>`, `abrir()`, `guardarContrasena(una, otra)`, `exportar(destino: String)`, `nombrePropuesto(): String`; `CopiasPantalla(vm, exportarAlAbrir: Boolean)` que lanza `rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream"))` con `vm.nombrePropuesto()`. Con `exportarAlAbrir` y contraseña fijada, lanza el «Guardar como» una sola vez al abrir; sin contraseña, solo enseña el formulario con «Fija la contraseña de las copias para poder exportar.».

- [ ] **Step 1: Pruebas que fallan** (`CopiasPantallaTest`):
  - Sin nada → «Aún no hay ninguna copia», «Fija la contraseña de las copias para poder exportar.», el texto fijo de apuntarla, y «Exportar copia» desactivado.
  - Contraseña corta → «Mínimo 8 caracteres»; distintas → «Las dos contraseñas no coinciden».
  - Buena → «Contraseña guardada», botón «Cambiar contraseña» y «Exportar copia» activo; cambiarla → «Contraseña cambiada. Las copias anteriores siguen con la contraseña antigua.»
  - `vm.exportar("file:///…")` bien → «Copia guardada: <fichero>» y «Última copia: 25/11/2026 13:30 · <fichero>»; con el destino falso fallando → «No se pudo guardar la copia. Prueba otra vez o elige otra carpeta.» y la última copia sin cambiar.
  - La contraseña no aparece en ningún nodo de texto tras guardarla.
  - El Registro enseña «Copia exportada» con «Después:» el fichero.
  - `Pestana.COPIAS` es la última y se titula «Copias».
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*CopiasPantallaTest"` → FAIL.
- [ ] **Step 3: Implementar.** Los campos de contraseña con `PasswordVisualTransformation`; los errores bajo el campo; mientras exporta, el botón dice «Exportando…» y está desactivado.
- [ ] **Step 4:** mismo comando → PASS; batería completa en verde.
- [ ] **Step 5: Commit** («Copias: pestaña de Gestión para la contraseña y la exportación»).

---

### Task 5: Aviso tras el cierre de caja

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/caja/CajaViewModel.kt` (`PasoCierre.Hecho(val numeroZ: Int, val avisoCopia: AvisoCopia? = null)`; tras `cerrarTurno`, pide `casos.avisoCopia()`; si falla, sin aviso)
- Modify: `CasosDeCaja` (en el mismo fichero o donde viva: `avisoCopia: suspend () -> AvisoCopia?` con `AvisoCopiaTrasCierre`)
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/caja/CierreCaja.kt` (`PasoHecho` enseña el aviso; nuevo parámetro `alExportarCopia: () -> Unit`)
- Modify: `MainActivity.kt` (`alExportarCopia` = `navegacion.ir(Destino.Gestion(Pestana.COPIAS, exportarCopia = true))`)
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/caja/AvisoCopiaCierreTest.kt` (Robolectric)

**Interfaces:**
- Consumes: `AvisoCopiaTrasCierre`, `AvisoCopia` (tarea 2); `Destino.Gestion(..., exportarCopia)` y `Pestana.COPIAS` (tarea 4).

- [ ] **Step 1: Pruebas que fallan** (`AvisoCopiaCierreTest`):
  - Cierre con la última copia de hace 8 días y el encargado → en el paso hecho, el número del Z de siempre y «Hace 8 días que no hay copia», «Exportar ahora» y «Más tarde»; «Exportar ahora» llama a `alExportarCopia`; «Más tarde» termina como hoy sin apuntar nada.
  - Sin ninguna copia y un camarero que cierra → «Aún no hay ninguna copia de seguridad», «El encargado la hace en Gestión › Copias.», «Entendido» y **sin** «Exportar ahora».
  - Copia de hace 7 días → el paso hecho igual que hoy, sin aviso.
  - Si consultar el aviso lanza, el cierre termina igual y sin aviso (el Z ya está hecho).
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*AvisoCopiaCierreTest"` → FAIL.
- [ ] **Step 3: Implementar.** El aviso va en el mismo diálogo del paso hecho, debajo del número del Z; no cambia el orden de impresión ni del cajón.
- [ ] **Step 4:** mismo comando → PASS; batería completa en verde (las pruebas existentes del cierre siguen pasando).
- [ ] **Step 5: Commit** («Copias: aviso tras el cierre de caja»).

---

### Task 6: Documentación

**Files:**
- Modify: `docs/planificacion.md`. La fila y el estado de la **fase 7** pasan a «Copias y avisos locales»: sus cuatro entregas (§1 de la spec), esta en curso, y lo aparcado (servidor, sincronización, alertas fuera del bar, ventas desde casa). Hay que quitar «Sincronización real y alerta que suena» como entregable y ajustar el apartado «Monitorización» y la frase de «Solo dos cosas dependen de terceros» si ya no encajan.
- Modify: `docs/runbook.md`. Sección nueva «Copias de seguridad»:
  - fijar y cambiar la contraseña;
  - exportar a Drive (el propietario con su cuenta), a un pendrive o a la tablet;
  - el aviso tras el Z;
  - qué hacer si se olvida la contraseña (las copias viejas no se abren: fijar otra y exportar ya);
  - que la importación llega en la entrega 2.

  En «No hay conexión a internet» se quitan «Informes en la nube», «Respaldo remoto» y «La copia consolidada» si ya no aplican, y en «Desinstalar y reinstalar» se añade «exportar una copia».
- Modify: `docs/funciones.md`: la pestaña Copias y el aviso.
- Modify: `docs/legal.md`: la copia lleva datos personales, va cifrada con la contraseña de las copias y queda en una carpeta del propietario; no hay encargado del tratamiento externo.

- [ ] **Step 1:** Escribir los cambios; ningún enlace interno roto (comprobar con el script de enlaces que se usó en entregas anteriores o con una búsqueda de anclas).
- [ ] **Step 2: Commit** («Documentación: fase 7 redefinida y copias de seguridad»).

---

### Task 7: Pruebas en el bar (las hace el controlador, no un subagente)

Solo en la **app de pruebas** (`es.laterraza.tpv.debug`) y con permiso del titular, porque cerrar la caja imprime el Z. Su caja sigue abierta desde las pruebas de la fase 8 y aún no tiene ninguna copia.

0. Cerrar la caja de pruebas como encargado (imprime el Z): sale «Aún no hay ninguna copia de seguridad» con «Exportar ahora» y «Más tarde». «Exportar ahora» lleva a Gestión › Copias, que pide fijar la contraseña.
1. Gestión › Copias: fijar contraseña (corta y distintas dan error; buena, «Contraseña guardada»).
2. Exportar a **Descargas de la tablet** → «Copia guardada: …», «Última copia: …», «Copia exportada» en el Registro.
3. Con `adb pull` de esa copia y Python en el ordenador:
   - empieza por `LTCOPIA;formato=1;esquema=17\n`;
   - no contiene `SQLite format 3`, ni `Cliente 0001`, ni el NIF de pruebas `00000000T`;
   - pesa lo esperado.

   Se borra después de la tablet y del ordenador.
4. Abrir la caja de pruebas otra vez y, mientras exporta, cobrar algo (comanda y ticket se imprimen, con aviso): el cobro no espera y la duración de la foto en el log es razonable.
5. Exportar a **Drive** (la cuenta que decida el titular): el fichero aparece en Drive.
6. Cancelar el «Guardar como»: no sale nada.
7. Cerrar otra vez la caja de pruebas (imprime el Z): con la copia de hoy, sin aviso. El aviso para un camarero queda cubierto por las pruebas automáticas (nunca se desinstala ni se borran datos para verlo).
