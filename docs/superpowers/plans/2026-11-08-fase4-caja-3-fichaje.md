# Fase 4, entrega 3: fichaje — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** llevar el registro de jornada de los camareros con un botón Fichar en la tablet, dar fechas de vigencia a los temporales, que el encargado corrija con motivo sin borrar nada y exportar a papel y CSV.

**Architecture:** un dominio puro (`domain/personal/Fichaje.kt`) define el tramo de trabajo, sus versiones, la vigencia por jornada de negocio y las comprobaciones (sin solapes, sin horas futuras, salida posterior). Una tabla nueva `work_periods` guarda los tramos como versiones: corregir o anular inserta una fila nueva y marca la anterior como sustituida; solo se escribe sobre una fila para cerrar un tramo abierto o marcarla sustituida. La vigencia (`valid_from`/`valid_to` en `employees`) se aplica en un único predicado que usan las listas, la sesión de la tablet y las sesiones del móvil.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Hilt/KSP, Room/SQLCipher (esquema de la versión 9 a la 10), JUnit 4, Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-08-fase4-caja-3-fichaje-design.md`

## Global Constraints

- Todo el texto visible, los comentarios y los mensajes de commit, en español con tildes; ficheros en UTF-8 con LF.
- Esquema de Room de la versión 9 a la 10 con `MIGRACION_9_10`, que no borra nada. Sin dependencias nuevas.
- Se ficha solo en la tablet, con nombre y PIN de la ficha. El encargado (`ENCARGADO_ID`) no ficha. El móvil no ficha y las comanderas no cambian.
- Varias entradas y salidas por jornada; un tramo es de la jornada de negocio de su entrada (`jornadaDe` con `Ajuste.INICIO_JORNADA`).
- Fichar no abre la sesión de la tablet. Entrar en la tablet sin tramo abierto muestra «No has fichado la entrada» con **Fichar ahora** y **Seguir sin fichar**; no bloquea.
- Salida olvidada: el tramo queda «Sin salida»; no se inventan horas.
- Vigencia por jornada de negocio: «Desde» (por defecto hoy) y «Hasta» (opcional; vacío = indefinido). Fuera de ella no aparece en «¿Quién eres?», Fichar ni el móvil, y pierde la sesión.
- Motivos de corrección (lista fija): «Olvidó fichar», «Fichó a otra hora», «Fichaje por error», «Otro» (nota obligatoria).
- Corregir y anular crean una versión nueva; la anterior queda sustituida. Nada se borra.
- CSV en Descargas, separado por punto y coma, UTF-8 con BOM; nombre `fichajes_2026-11.csv` o `fichajes_2026-11-01_2026-11-30.csv`.
- Todo lo de esta entrega va al Registro (fichar, corregir, anular, añadir, cambiar vigencia, exportar).
- Sin IP real, MAC, SSID, número de serie ni huella real en código, documentos o commits.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest --tests '<patrón>'`. Antes de cada commit, `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest` y `./gradlew :app:assembleDebug`, en primer plano y nunca dos Gradle a la vez. `ComanderaViewModelTest > un fallo al cargar los empleados…` es intermitente conocida: si falla solo esa, relanzar una vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- No leer `keystore.properties` ni credenciales. Los subagentes no usan `adb`.

## Contexto del código (comprobado)

Rutas bajo `app/src/main/java/es/laterraza/tpv/` (`P/`) y `app/src/test/java/es/laterraza/tpv/` (`T/`).

- **Empleados:** `Empleado(id, nombre, rol, activo, tienePin)` en `P/domain/personal/Empleado.kt`; `EmployeeEntity(id, name, role, pin_hash, is_active)` en `P/data/db/SalaEntities.kt:69`; puerto `EmpleadosRepository` en `P/application/personal/Puertos.kt:8` (`observar`, `todos`, `empleado`, `insertar`, `actualizar`, `cambiarPin`, `pinHash`). Casos en `P/application/personal/Empleados.kt`: `ConsultarEmpleados` (`invoke()` para Gestión, `activos()` para listas de entrada), `AltaEmpleado(nombre, pin, repetido)`, `CambiarPinEmpleado`, `BajaEmpleado` (llama a `tablet.expulsar(id)`), `RecuperarEmpleado`; `nombresParaPapel(fichas)`. Todos exigen `exigirEncargado(sesion, QUE)` y registran con `nuevoEvento(ids, ts, actor, TipoEvento.X, TipoEntidad.EMPLEADO, id, datos)`.
- **Puntos que hoy deciden si un empleado puede entrar** (`activo && id != CAMARERO_ID`): `P/application/personal/SesionTablet.kt:59` (`ComprobarPinEmpleado`), `P/application/personal/Dispositivos.kt:64` y `P/application/lan/Emparejamientos.kt:156` (sesiones del móvil), y `ConsultarEmpleados.activos()`.
- **Sesión de la tablet:** `SesionTablet` (`P/application/personal/SesionTablet.kt:96`): `entrar(empleadoId, pin): Operador`, `salir(motivo)`, `expulsar(empleadoId)`, `comprobar()`, `operador: StateFlow<Operador?>`. `ComprobarPinEmpleado(empleadoId, pin, dispositivoId): Operador` comprueba el PIN con el bloqueo compartido sin abrir sesión (útil para Fichar).
- **Pantallas de la tablet:** `P/ui/core/acceso/AccesoViewModel.kt` y `AccesoPantalla.kt` («¿Quién eres?»), `P/ui/comandera/QuienEresComun.kt` (lista + teclado). Menú del nombre en `P/ui/core/sala/SalaPantalla.kt` (`PACO ▾` › Cambiar de persona). Diálogos de tablet con el modificador `dialogoDeTablet` (toques que cuentan).
- **Gestión:** `GestionPantalla.kt` con `ScrollableTabRow`, pestañas con su `ViewModel` (`VentasCamareroPantalla/ViewModel` es el ejemplo más reciente de pestaña con selector de día y rango). `PersonalGestionPantalla.kt` / `PersonalGestionViewModel.kt`. `RegistroViewModel.kt` (`queEs`, `nombreDeAjuste`, `linea`). `casosGestion(e)` en `T/ui/core/gestion/CasosDePrueba.kt`.
- **Jornada:** `jornadaDe(ts, horaInicio, zona): LocalDate` en `P/domain/caja/Caja.kt:20`; `leerHora(ajustes.valor(Ajuste.INICIO_JORNADA))` (ver `P/application/caja/VentasPorCamarero.kt:67`).
- **Aviso de reloj:** no se guarda hoy; `GestionViewModel.revisarReloj()` compara `ventas.ultimaVentaTs()` con la hora (`MARGEN_RELOJ_MS`). Para el tramo se guarda `clock_suspect` calculado al fichar con la misma regla, tomando el mayor de la última venta y del último tramo.
- **Impresión:** `TipoTrabajo` en `P/domain/impresion/Trabajo.kt:7`; `TrabajoImpresion.deCaja(id, tipo, origenId, ts, creadoPor)`; ruta a la impresora de caja en `Trabajo.kt:121`; el contenido se maqueta al imprimir en `P/application/impresion/ColaImpresion.kt` (ver `INFORME_X`, que guarda el turno en `origenId` y calcula al imprimir). `PedirInformeX` (`P/application/caja/CasosCaja.kt:197`) es el modelo: trabajo + evento en la misma transacción.
- **Migraciones:** `P/data/db/Migraciones.kt` (`MIGRACION_8_9` en la línea 203), `PosDatabase.kt:87` (`version = 9`, lista `addMigrations` en la 141), esquemas exportados en `app/schemas/.../9.json`; prueba en `T/data/MigracionTest.kt` (`ayudante.runMigrationsAndValidate(nombre, 9, true, MIGRACION_8_9)`).

## Estructura de ficheros

- `P/domain/personal/Fichaje.kt` (nuevo): `Tramo`, `EstadoTramo`, `OrigenTramo`, `MotivoCorreccion`, `Vigencia`, comprobaciones y totales.
- `P/domain/personal/Empleado.kt`: `validoDesde`, `validoHasta`.
- `P/data/db/FichajeEntities.kt` (nuevo): `WorkPeriodEntity`, `WorkPeriodDao`; `SalaEntities.kt`: columnas nuevas de `EmployeeEntity`.
- `P/data/db/Migraciones.kt`: `MIGRACION_9_10`; `PosDatabase.kt`: versión 10.
- `P/data/repo/RoomTramosRepository.kt` (nuevo); el repositorio de empleados mapea la vigencia.
- `P/application/personal/Fichajes.kt` (nuevo): puerto `TramosRepository` y casos `Fichar`, `EstadoFichaje`, `CorregirTramo`, `AnularTramo`, `AnadirTramo`, `ConsultarTramos`.
- `P/application/personal/Empleados.kt`: vigencia en `ConsultarEmpleados`, `AltaEmpleado` y `CambiarVigencia`.
- `P/application/personal/ExportarFichajes.kt` (nuevo): CSV y trabajo de impresión; puerto `GuardarDescarga` con implementación en `P/data/`.
- `P/ui/core/acceso/FicharDialogo.kt` (nuevo), cambios en `AccesoPantalla`, `AccesoViewModel` y `SalaPantalla`.
- `P/ui/core/gestion/FichajesPantalla.kt` y `FichajesViewModel.kt` (nuevos); cambios en `PersonalGestionPantalla/ViewModel`, `GestionPantalla`, `RegistroViewModel`.

---

### Task 1: Dominio del fichaje y vigencia

**Files:**
- Create: `P/domain/personal/Fichaje.kt`
- Modify: `P/domain/personal/Empleado.kt`
- Test: `T/domain/personal/FichajeTest.kt`

**Interfaces:**
- Produces:

```kotlin
enum class EstadoTramo { VIGENTE, ANULADO }
enum class OrigenTramo { FICHADO, ANADIDO }

enum class MotivoCorreccion(val texto: String, val pideNota: Boolean = false) {
    OLVIDO("Olvidó fichar"),
    OTRA_HORA("Fichó a otra hora"),
    ERROR("Fichaje por error"),
    OTRO("Otro", pideNota = true),
}

/** Una versión de un tramo. La vigente es la que no está [sustituido]. */
data class Tramo(
    val id: String,
    val empleadoId: String,
    val jornada: LocalDate,
    val entrada: Long,
    val salida: Long?,           // null = abierto («Sin salida» si no es de la jornada en curso)
    val origen: OrigenTramo,
    val relojSospechoso: Boolean,
    val sustituyeA: String?,     // id de la versión anterior
    val sustituido: Boolean,
    val estado: EstadoTramo,
    val motivo: MotivoCorreccion?,
    val nota: String?,
    val corregidoPor: String?,
    val corregidoTs: Long?,
) {
    val abierto: Boolean get() = salida == null && estado == EstadoTramo.VIGENTE
    fun minutos(): Long = if (estado == EstadoTramo.ANULADO || salida == null) 0 else (salida - entrada) / 60_000
}

// Empleado: añadir
//   val validoDesde: LocalDate = LocalDate.MIN,
//   val validoHasta: LocalDate? = null,

/** Puede entrar, fichar y salir en listas en [jornada]: activo, no genérico y dentro de su vigencia. */
fun Empleado.vigenteEn(jornada: LocalDate): Boolean

/** Texto de estado para Personal: «Indefinido», «Hasta el 08/11», «Vencido el 01/11», «Desde el 10/11». */
fun Empleado.estadoVigencia(jornada: LocalDate): String

sealed interface ErrorTramo { val mensaje: String }
// SalidaAntesDeEntrada, HoraFutura, Solape(conId), MotivoSinNota

/** Errores de un tramo nuevo o corregido frente a los demás vigentes del mismo empleado (excluido [ignorarId]). */
fun erroresTramo(entrada: Long, salida: Long?, ahora: Long, otros: List<Tramo>, ignorarId: String?): List<ErrorTramo>

/** Suma de minutos por jornada de los tramos vigentes y no anulados. */
fun minutosPorJornada(tramos: List<Tramo>): Map<LocalDate, Long>
```

- [ ] **Step 1: Pruebas** en `FichajeTest`:
  - `vigenteEn`: indefinido; con hasta (la jornada del hasta sí, la siguiente no); antes del desde no; inactivo no; `CAMARERO_ID` no.
  - `estadoVigencia`: los cuatro textos con fechas `dd/MM`.
  - `erroresTramo`: salida antes de la entrada; salida en el futuro; entrada en el futuro; solape con un tramo vigente (también con uno abierto, que se trata como abierto hasta `ahora`); sin solape con un anulado ni con uno sustituido; `ignorarId` excluye la versión que se corrige.
  - `minutos` y `minutosPorJornada`: varios tramos en una jornada; anulados y abiertos suman 0; sustituidos no cuentan.
  - `MotivoCorreccion.OTRO.pideNota` y los textos exactos.
- [ ] **Step 2:** ejecutar `--tests '*FichajeTest*'` y ver que falla por no compilar.
- [ ] **Step 3: Implementar.** `Empleado` gana `validoDesde`/`validoHasta` con valores por defecto, para que nada de lo existente cambie. Ajustar los usos de `Empleado(...)` que pasen argumentos posicionales si los hubiera.
- [ ] **Step 4:** pasar la prueba, la suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Fichaje: tramos, vigencia y comprobaciones».

---

### Task 2: Esquema 10 y repositorios

**Files:**
- Create: `P/data/db/FichajeEntities.kt`, `P/data/repo/RoomTramosRepository.kt`
- Modify: `P/data/db/SalaEntities.kt` (`EmployeeEntity`), `P/data/db/Migraciones.kt`, `P/data/db/PosDatabase.kt`, el repositorio Room de empleados y su mapeo, el módulo Hilt de repositorios, `P/application/personal/Fichajes.kt` (solo el puerto)
- Test: `T/data/MigracionTest.kt`, `T/data/RoomTramosRepositoryTest.kt`, prueba del repositorio de empleados

**Interfaces:**
- Consumes: `Tramo`, `EstadoTramo`, `OrigenTramo`, `MotivoCorreccion`, `Empleado.validoDesde/validoHasta` (Task 1).
- Produces:

```kotlin
interface TramosRepository {
    suspend fun insertar(t: Tramo)
    /** Única escritura sobre un tramo abierto: su salida. */
    suspend fun cerrar(id: String, salida: Long)
    /** Marca una versión como sustituida al insertar la siguiente. */
    suspend fun marcarSustituido(id: String)
    suspend fun tramo(id: String): Tramo?
    /** El tramo vigente y abierto de [empleadoId], el más reciente, o null. */
    suspend fun abierto(empleadoId: String): Tramo?
    /** Versiones vigentes (no sustituidas) de [empleadoId] (o de todos si es null) entre jornadas, ambas incluidas. */
    suspend fun vigentes(empleadoId: String?, desde: LocalDate, hasta: LocalDate): List<Tramo>
    /** Todas las versiones de un tramo, de la original a la vigente. */
    suspend fun historial(id: String): List<Tramo>
    suspend fun ultimoTs(): Long?
    fun observar(empleadoId: String?, desde: LocalDate, hasta: LocalDate): Flow<List<Tramo>>
}
```

- [ ] **Step 1: Pruebas.**
  - `MigracionTest`: crear la base en la versión 9 con empleados (uno inactivo), ventas y un Z, migrar con `runMigrationsAndValidate(nombre, 10, true, MIGRACION_9_10)` y comprobar:
    - que los empleados conservan sus datos, con `valid_from` igual a la fecha de la migración y `valid_to` NULL;
    - que existe `work_periods`;
    - que las ventas y el Z siguen intactos.
  - `RoomTramosRepositoryTest` (base en memoria):
    - `insertar` / `abierto` / `cerrar`;
    - `vigentes` excluye las versiones sustituidas;
    - `historial` en orden;
    - el rango por jornada;
    - `ultimoTs`.
  - Repositorio de empleados: guarda y lee `validoDesde`/`validoHasta`.
- [ ] **Step 2:** ejecutarlas y ver que fallan.
- [ ] **Step 3: Implementar.**
  - `EmployeeEntity`: `valid_from TEXT NOT NULL DEFAULT ''` (ISO `yyyy-MM-dd`) y `valid_to TEXT`. Al leerla, `''` se trata como `LocalDate.MIN`.
  - `WorkPeriodEntity` (`work_periods`), con índices por `employee_id` y `business_date`, y clave ajena a `employees`. Columnas:
    - `id`, `employee_id`, `business_date`;
    - `clock_in`, `clock_out` (nullable);
    - `origin`, `clock_suspect`;
    - `replaces_id`, `superseded`;
    - `status`, `reason`, `note`;
    - `corrected_by`, `corrected_ts`.
  - `MIGRACION_9_10`:
    - `ALTER TABLE employees ADD COLUMN valid_from TEXT NOT NULL DEFAULT ''`;
    - `UPDATE employees SET valid_from = ?`, con la fecha local de hoy calculada en la migración a partir de `System.currentTimeMillis()` y la zona del sistema;
    - `ALTER TABLE employees ADD COLUMN valid_to TEXT`;
    - `CREATE TABLE work_periods …` y sus índices, idénticos a lo que genera Room. Hay que copiarlos del `10.json` exportado.
  - Versión 10 en `PosDatabase` y la migración en `addMigrations`.
  - Exportar `app/schemas/.../10.json`, que la compilación genera, y añadirlo al commit.
- [ ] **Step 4:** pasar las pruebas, la suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Fichaje: esquema 10 con vigencia y tramos».

---

### Task 3: Casos de uso del fichaje y la vigencia

**Files:**
- Modify: `P/application/personal/Fichajes.kt` (casos), `P/application/personal/Empleados.kt`, `P/application/personal/SesionTablet.kt:59`, `P/application/personal/Dispositivos.kt:64`, `P/application/lan/Emparejamientos.kt:156`, `TipoEvento` (en `P/application/Puertos.kt` o donde esté), `T/application/Fakes.kt` (fake de `TramosRepository`)
- Test: `T/application/personal/FicharTest.kt`, `T/application/personal/CorreccionesTramoTest.kt`, `T/application/personal/VigenciaTest.kt`

**Interfaces:**
- Consumes: Task 1 y `TramosRepository` (Task 2); `ComprobarPinEmpleado`, `SesionTablet.expulsar`, `jornadaDe`, `Ajuste.INICIO_JORNADA`, `SaleRepository.ultimaVentaTs()`.
- Produces:

```kotlin
data class ResultadoFichaje(val tramo: Tramo, val esEntrada: Boolean, val salidaPendiente: LocalDate?)

class Fichar @Inject constructor(/* tx, tramos, empleados, comprobarPin, ajustes, ventas, auditoria, reloj, zona, ids */) {
    /** Comprueba el PIN con el bloqueo compartido (sin abrir sesión). Sin tramo abierto de la jornada en curso abre uno;
     *  con uno abierto, lo cierra. Un abierto de una jornada anterior se deja «Sin salida» y se avisa en [salidaPendiente]. */
    suspend operator fun invoke(empleadoId: String, pin: String): ResultadoFichaje
}

class EstadoFichaje @Inject constructor(/* tramos, reloj, ajustes, zona */) {
    /** El tramo abierto de la jornada en curso, o null (lo usa «Fichar entrada/salida» y el aviso al entrar). */
    suspend operator fun invoke(empleadoId: String): Tramo?
}

class CorregirTramo { suspend operator fun invoke(id: String, entrada: Long, salida: Long?, motivo: MotivoCorreccion, nota: String?): String }
class AnularTramo   { suspend operator fun invoke(id: String, motivo: MotivoCorreccion, nota: String?): String }
class AnadirTramo   { suspend operator fun invoke(empleadoId: String, entrada: Long, salida: Long, motivo: MotivoCorreccion, nota: String?): String }
class ConsultarTramos { fun observar(empleadoId: String?, desde: LocalDate, hasta: LocalDate): Flow<List<Tramo>>; suspend fun historial(id: String): List<Tramo> }

class CambiarVigencia { suspend operator fun invoke(id: String, desde: LocalDate, hasta: LocalDate?) }
// AltaEmpleado.invoke(nombre, pin, repetido, desde: LocalDate = hoy, hasta: LocalDate? = null)
// ConsultarEmpleados.activos(): además vigenteEn(jornada de hoy); nuevo puedenFichar(): activos sin el encargado
```

- [ ] **Step 1: Pruebas.**
  - **`FicharTest`:**
    - Fichar la entrada y luego la salida.
    - Dos tramos en una jornada.
    - Un tramo de 20:00 a 02:00, que es de la jornada de la entrada.
    - Con un abierto de ayer: abre uno nuevo, devuelve `salidaPendiente` = ayer y el de ayer sigue abierto.
    - PIN incorrecto: queda `EMPLEADO_PIN_FALLIDO` y bloquea tras los mismos intentos que hoy.
    - El encargado no ficha (`SinPermiso` o `TransicionInvalida` con un texto claro).
    - Fuera de su vigencia no ficha.
    - `relojSospechoso` es verdadero si la hora es anterior a la última venta o al último tramo, menos el margen.
    - En el Registro quedan los eventos `FICHAJE_ENTRADA` y `FICHAJE_SALIDA`.
  - **`CorreccionesTramoTest`:**
    - Corregir crea una versión con `sustituyeA` y deja la anterior `sustituido`.
    - El historial va de la original a la vigente.
    - Anular crea una versión `ANULADO`.
    - Añadir crea un tramo con origen `ANADIDO`.
    - El motivo es obligatorio, y con «Otro» la nota también.
    - Se rechazan los solapes, las horas futuras y una salida anterior a la entrada.
    - Solo el encargado puede hacerlo.
    - Los eventos del Registro son `TRAMO_CORREGIDO`, `TRAMO_ANULADO` y `TRAMO_ANADIDO`, con el antes y el después.
  - **`VigenciaTest`:**
    - `activos()` y `puedenFichar()` excluyen a los vencidos y a los que aún no han empezado.
    - Con `Alta` con `hasta` y `CambiarVigencia` queda en el Registro `EMPLEADO_VIGENCIA` con el antes y el después.
    - Un vencido pierde la sesión de la tablet al comprobarse (`SesionTablet.comprobar` lo expulsa si ya no está vigente) y la del móvil en la petición siguiente (`Dispositivos`, `Emparejamientos`).
    - La vigencia se cuenta por jornada de negocio: a las 03:00 del día 9, «hasta el 08/11» sigue vigente.
- [ ] **Step 2:** ejecutarlas y ver que fallan.
- [ ] **Step 3: Implementar.**
  - Los tres puntos que hoy comprueban `activo && != CAMARERO_ID` pasan a usar `vigenteEn(jornada de hoy)`.
  - `SesionTablet.comprobar()` también expulsa con el motivo «vencido» si el operador deja de estar vigente.
  - Todo en transacción: la escritura y su evento juntos, como en `PedirInformeX`.
  - Los textos del Registro se ponen en la tarea 6.
- [ ] **Step 4:** pasar las pruebas, la suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Fichaje: fichar, corregir y vigencia de los empleados».

---

### Task 4: Fichar en la tablet

**Files:**
- Create: `P/ui/core/acceso/FicharDialogo.kt`
- Modify: `P/ui/core/acceso/AccesoPantalla.kt`, `AccesoViewModel.kt`, `P/ui/core/sala/SalaPantalla.kt` (y su ViewModel), `MainActivity.kt` (dependencias)
- Test: `T/ui/core/acceso/FicharDialogoTest.kt`, `T/ui/core/acceso/AccesoViewModelTest.kt`, pruebas de la Sala afectadas

**Interfaces:**
- Consumes: `Fichar`, `EstadoFichaje`, `ConsultarEmpleados.puedenFichar()` (Task 3), `QuienEresComun`.
- Produces: `@Composable FicharDialogo(estado: EstadoFicharUi, ...)`; `AccesoViewModel.avisoSinFichar: StateFlow<Boolean>`.

- [ ] **Step 1: Pruebas.**
  - **Botón Fichar:** aparece en «¿Quién eres?», aparte de Entrar, y en el menú del nombre de la Sala (`PACO ▾ › Fichar`).
  - **Lista:** salen solo los que pueden fichar; el encargado no aparece.
  - **Botón de confirmar:** con tramo abierto dice «Fichar salida · desde las HH:mm»; sin tramo abierto, «Fichar entrada».
  - **Al confirmar:** sale «Entrada fichada a las HH:mm · NOMBRE» (o «Salida fichada…») unos 3 s y se vuelve donde se estaba. Fichar **no** abre la sesión.
  - **Salida pendiente:** sale el aviso «Tu salida del dd/MM quedó sin fichar: díselo al encargado».
  - **Entrar sin tramo abierto:** un camarero que entra así ve «No has fichado la entrada», con **Fichar ahora** (abre Fichar con él ya elegido) y **Seguir sin fichar**. El encargado nunca ve el aviso.
  - **PIN incorrecto:** sale el mismo error que al entrar.
  - **Diálogo:** usa `dialogoDeTablet` para que sus toques cuenten.
- [ ] **Step 2:** ejecutarlas y ver que fallan.
- [ ] **Step 3: Implementar.** Reutiliza `QuienEresComun` para la lista y el teclado.
- [ ] **Step 4:** pasar la suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Tablet: fichar entrada y salida».

---

### Task 5: Gestión › Personal con vigencia y alta rápida

**Files:**
- Modify: `P/ui/core/gestion/PersonalGestionPantalla.kt`, `PersonalGestionViewModel.kt`, `CasosGestion` (en `GestionViewModel.kt`)
- Test: `T/ui/core/gestion/PersonalGestionPantallaTest.kt` (o la que exista), `T/ui/core/gestion/PersonalGestionViewModelTest.kt`

**Interfaces:**
- Consumes: `AltaEmpleado(nombre, pin, repetido, desde, hasta)`, `CambiarVigencia`, `Empleado.estadoVigencia` (Tasks 1 y 3).

- [ ] **Step 1: Pruebas.**
  - En el alta hay dos campos: **Desde**, que por defecto es la jornada en curso, y **Hasta**, con los atajos «Indefinido», «Solo hoy», «Fin de semana» (hasta el domingo siguiente o el actual) y «Elegir fecha».
  - Cada ficha muestra su estado («Indefinido», «Hasta el 08/11», «Vencido el 01/11», «Desde el 10/11») y deja cambiar Desde y Hasta.
  - Los vencidos van al final y el interruptor «Ocultar vencidos» los esconde.
  - Si Hasta es anterior a Desde, no se guarda y aparece un mensaje.
- [ ] **Step 2:** Implementar.
- [ ] **Step 3:** Pasar la suite entera y `assembleDebug`.
- [ ] **Step 4:** Commit «Gestión: vigencia de los empleados y alta rápida de temporales».

---

### Task 6: Gestión › Fichajes y Registro

**Files:**
- Create: `P/ui/core/gestion/FichajesPantalla.kt`, `FichajesViewModel.kt`
- Modify: `GestionPantalla.kt` (pestaña «Fichajes», solo encargado), `CasosGestion`, `RegistroViewModel.kt`
- Test: `T/ui/core/gestion/FichajesViewModelTest.kt`, `T/ui/core/gestion/FichajesPantallaTest.kt`, `T/ui/core/gestion/RegistroViewModelTest.kt`

**Interfaces:**
- Consumes: `ConsultarTramos`, `CorregirTramo`, `AnularTramo`, `AnadirTramo` (Task 3).

- [ ] **Step 1: Pruebas.**
  - **Filtros y lista:** se elige un empleado (o todos) y un día o un rango de jornadas, como en Ventas por camarero. La lista agrupa por jornada, con la entrada, la salida, la duración y el total del día. Un tramo abierto de una jornada pasada sale como «Sin salida», destacado.
  - **Marcas de los tramos:** «corregido», «añadido» y «anulado» (tachado, sin sumar). Al tocar un tramo corregido se ve su historial.
  - **Corregir, anular y añadir:** se hacen en diálogos con hora (teclado de hora como el de Gestión › Caja) y motivo de la lista. Con «Otro», la nota es obligatoria. Los errores del dominio se muestran en el diálogo y no se guarda nada.
  - **Registro:** los textos legibles de los eventos nuevos son:
    - `FICHAJE_ENTRADA` «Entrada fichada» y `FICHAJE_SALIDA` «Salida fichada»;
    - `TRAMO_CORREGIDO` «Fichaje corregido», `TRAMO_ANULADO` «Fichaje anulado» y `TRAMO_ANADIDO` «Fichaje añadido», con el motivo;
    - `EMPLEADO_VIGENCIA` «Vigencia cambiada», con el antes y el después;
    - `FICHAJES_EXPORTADOS` «Fichajes exportados» (lo usa la Task 7).
  - **Acceso:** la pestaña no carga nada hasta que se abre.
- [ ] **Step 2: Implementar.**
- [ ] **Step 3: Suite entera** y `assembleDebug`.
- [ ] **Step 4: Commit** «Gestión: fichajes, correcciones y su historial».

---

### Task 7: Exportar a papel y CSV

**Files:**
- Create: `P/application/personal/ExportarFichajes.kt`, `P/domain/impresion/Fichajes.kt` (maqueta), `P/data/descargas/GuardarDescargaMediaStore.kt`
- Modify: `P/domain/impresion/Trabajo.kt` (`TipoTrabajo.FICHAJES` y su ruta a caja), `P/application/impresion/ColaImpresion.kt`, el módulo Hilt, `FichajesPantalla.kt` (botón **Exportar**)
- Test: `T/application/personal/ExportarFichajesTest.kt`, `T/domain/impresion/FichajesMaquetaTest.kt`, `T/application/impresion/ColaImpresionTest.kt`

**Interfaces:**
- Consumes: `TramosRepository.vigentes`, `historial`, `nombresParaPapel`.
- Produces:

```kotlin
interface GuardarDescarga {
    /** Guarda [contenido] en Descargas con [nombre] y devuelve el nombre final (Android puede añadir « (1)»). */
    suspend fun guardar(nombre: String, mime: String, contenido: ByteArray): String
}
class ExportarFichajes {
    fun csv(tramos: List<Tramo>, historial: Map<String, List<Tramo>>, nombre: (String) -> String): ByteArray
    suspend fun guardarCsv(empleadoId: String?, desde: LocalDate, hasta: LocalDate): String
    suspend fun imprimir(empleadoId: String?, desde: LocalDate, hasta: LocalDate)
}
fun nombreCsv(desde: LocalDate, hasta: LocalDate): String  // mes completo → fichajes_2026-11.csv; si no, fichajes_2026-11-01_2026-11-30.csv
```

- [ ] **Step 1: Pruebas.**
  - **CSV:**
    - Empieza con el BOM `EF BB BF` y usa `;` como separador.
    - Cabecera: `Empleado;Jornada;Entrada;Salida;Minutos;Estado;Entrada original;Salida original;Motivo;Nota;Corregido por;Corregido el`.
    - Una fila por tramo vigente o anulado, sin los sustituidos.
    - Fechas `dd/MM/yyyy HH:mm`, tildes intactas y comillas escapadas.
    - «Sin salida» en un tramo abierto de una jornada pasada.
    - `nombreCsv` con los dos formatos.
  - **Impresión:**
    - `TipoTrabajo.FICHAJES` va a la impresora de caja.
    - `origenId` guarda `empleadoId|desde|hasta`, con `*` para todos.
    - La cola maqueta al imprimir: por empleado y jornada, los tramos, el total del día y del periodo, y las marcas.
    - Si no hay impresora de caja, el error es el de siempre.
  - **Registro:** cada exportación deja `FICHAJES_EXPORTADOS` con el formato y el rango.
  - **Pantalla:** el diálogo **Exportar** deja elegir empleado (o todos), un mes o un rango, y los botones **Imprimir** y **Guardar CSV**. Al guardar avisa «Guardado en Descargas: fichajes_2026-11.csv».
- [ ] **Step 2: Implementar.** `GuardarDescargaMediaStore` usa `MediaStore.Downloads` (API 29+). La tablet y el Xiaomi son API 29+; `minSdk` es 26, así que en 26–28 lanza un error claro, «Exportar CSV necesita Android 10 o superior».
- [ ] **Step 3: Suite entera** y `assembleDebug`.
- [ ] **Step 4: Commit** «Fichaje: exportar a papel y CSV».

---

### Task 8: Documentación

**Files:** `docs/modelo-datos.md`, `docs/runbook.md`, `docs/funciones.md`, `docs/planificacion.md`.

- [ ] **Step 1:** `modelo-datos.md`: esquema 10, `employees.valid_from`/`valid_to` y `work_periods` con sus versiones.
- [ ] **Step 2:** `runbook.md`:
  - fichar;
  - el aviso al entrar;
  - temporales;
  - cómo corregir, anular y añadir;
  - exportar y sacar el CSV de la tablet;
  - conservación de 4 años (RD-ley 8/2019, con la nota de comprobarlo en el BOE);
  - qué pasa al instalar encima: esquema 9 → 10, empleados indefinidos desde el día de la instalación.

  Todo según lo que hace el código.
- [ ] **Step 3:** `funciones.md`: fichaje. `planificacion.md`: la entrega 3 queda «en curso».
- [ ] **Step 4: Commit** «Documentación: fichaje».

---

### Task 9: Pruebas en el bar (controlador)

La lleva el controlador con el usuario, en la caja de pruebas y su impresora, siguiendo la tabla del §9.2 de la spec. **Imprime** el resumen y no abre el cajón: avisar antes de imprimir. La prueba 6 instala encima de la caja de pruebas, que está en el esquema 9.
