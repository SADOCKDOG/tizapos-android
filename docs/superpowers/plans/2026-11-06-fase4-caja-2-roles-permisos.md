# Fase 4, entrega 2: roles y permisos — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que en la tablet se identifique quien la usa, que cada acción quede a su nombre y siga los permisos de su rol, y que se vean las ventas por camarero.

**Architecture:** una sesión de empleado en la tablet (`SesionTablet`) es la única fuente de quién opera (`QuienOpera.actor()`), y sustituye al `Actor` fijo que hoy se inyecta en 18 casos de uso. Una tabla de permisos pura (`domain/personal/Permisos.kt`) y un caso `ExigirPermiso` deciden en cada acción si se hace, si pide el PIN del encargado o si no se permite. Las ventas por camarero salen de `Cuenta.abiertaPor`.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Hilt/KSP, Room/SQLCipher (sin cambios de esquema: versión 9), JUnit 4, Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-06-fase4-caja-2-roles-permisos-design.md`

## Global Constraints

- Todo el texto visible, los comentarios y los mensajes de commit, en español con tildes; ficheros en UTF-8 con LF.
- Esquema de Room sin cambios: sigue en `version = 9`. Sin dependencias nuevas.
- Un solo encargado: el empleado `ENCARGADO_ID` (`"emp-encargado"`), con el PIN de `AlmacenPin` (Gestión › Permisos). Los camareros entran con el PIN de su ficha (`EmpleadosRepository.pinHash`).
- Cierre por inactividad de la tablet: 2, 5, 10, 15 o 30 minutos; por defecto 10. Cuenta desde el último toque y no interrumpe un cobro ni un diálogo abierto.
- Permisos: la tabla del §5 de la spec, sin cambios. Con un interruptor desactivado, el camarero puede hacerlo con el PIN del encargado. Lo marcado «No» no se le ofrece.
- Interruptores, por defecto sí: «Los camareros pueden cobrar» y «Los camareros pueden abrir el cajón sin cobrar».
- Motivos del cajón sin cobrar (lista fija): «Dar cambio», «Error en un cobro», «Otro» (con nota obligatoria).
- Ventas por camarero: según quién abrió la mesa o la cuenta de barra (`Cuenta.abiertaPor`).
- Los Z guardados antes se reimprimen igual, sin el bloque «Por camarero».
- Las comanderas no cambian de comportamiento; la caja aplica los mismos permisos a sus órdenes.
- Todo lo de esta entrega va al Registro, con quién lo pidió y, si hubo PIN, quién autorizó.
- Sin IP real, MAC, SSID, número de serie ni huella real en código, documentos o commits.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest --tests '<patrón>'`. Antes de cada commit, `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest`, en primer plano y nunca dos Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- No leer `keystore.properties` ni credenciales. Los subagentes no usan `adb`.

## Contexto del código (comprobado)

Rutas bajo `app/src/main/java/es/laterraza/tpv/` (`P/`) y `app/src/test/java/es/laterraza/tpv/` (`T/`).

- **Actor fijo:** `P/di/ClockModule.kt:27` provee `Actor(ENCARGADO_ID, "core")` sin scope; `:33-34` crea `SesionEncargado(reloj, actor)` singleton. Reciben `private val actor: Actor` inyectado: `AbrirTurno`, `RegistrarMovimiento`, `PedirInformeX`, `CerrarTurno`, `ReimprimirCierre` (`P/application/caja/CasosCaja.kt`), `AbrirCuentaMesa`, `AbrirCuentaBarra` (`cuenta/AbrirCuenta.kt`), `AnularLinea`, `Invitar`, `AnularCuenta` (`cuenta/Anular.kt`), `CobrarEnEfectivo` (`cuenta/Cobrar.kt`), `AnadirLinea`, `CambiarCantidad`, `EnviarComanda`, `MarcharPase`, `PedirPrecuenta` (`cuenta/Pedir.kt`), `AbrirCajon` (`impresion/AbrirCajon.kt`), `Reimprimir` (`impresion/Reimprimir.kt`). Algunos admiten `por: Actor?` y usan `por ?: actor` (órdenes del móvil). Se construyen una vez al arrancar (`CasosCore`, `MainActivity.ArranqueCore`).
- **Sesión de Gestión:** `SesionEncargado` (`P/application/gestion/SesionEncargado.kt`): `abrir()`, `tocar()`, `cerrar()`, `activa()`, `actor()`, `fijarMinutos`, `MINUTOS_POSIBLES = listOf(2,5,10,15,30)`. La abren `CrearPin`/`ComprobarPin` (`gestion/Pin.kt`). `AutorizarEncargado(pin, por): String` verifica sin abrirla. `exigirEncargado(sesion, que)` en `gestion/Auditar.kt:20`.
- **PIN de camareros:** `AbrirSesionEmpleado` (`P/application/lan/SesionesLan.kt:63`) separa encargado (`autorizarEncargado(pin)`) y camarero (`comprobarCamarero`: `EstadoPin` en memoria por empleado, `empleados.pinHash(id)`, `codificador.comprueba`, evento `EMPLEADO_PIN_FALLIDO`, `PinBloqueado`/`PinIncorrecto`, `TransicionInvalida` si no tiene PIN). `ConsultarEmpleados.activos()` (`personal/Empleados.kt:28`) incluye al encargado y excluye al genérico `CAMARERO_ID`. `BajaEmpleado` (`Empleados.kt:77`).
- **Órdenes del móvil:** `RutasLan.kt:145` construye `Actor(s.empleadoId, d.id)`; `CasosLan.esEncargado(id)` y `encargadoDe(actor)`. Anular, invitar y anular cuenta: `val autorizadoPor = encargado ?: autorizar.siHay(pin, por)` y `exigirAutorizacion` (`Anular.kt:43-47`). `PuertoCuentaLocal.autorizaSinPin()` (`P/application/pantalla/Locales.kt:89`) devuelve `false` fijo.
- **PIN en caja y cajón hoy:** `AbrirCajon.invoke(pin, motivo: String)`; `RegistrarMovimiento.invoke(motivo, importe, nota, pin: String?)` (PIN solo en salida); `PedirInformeX.invoke(pin)`; `CerrarTurno.invoke(pin, recuento, motivo, nota)`; `CobrarEnEfectivo.invoke(cuentaId, version, entregado)` sin PIN.
- **Pantallas:** «¿Quién eres?» del móvil es `private QuienEres(p, vm)` en `P/ui/comandera/ComanderaPantallas.kt` con `PasoComandera.QuienEres(empleados, elegido, pin, error, entrando)` en `ComanderaViewModel.kt`; `ReglasPin.MINIMO/MAXIMO`. La tablet arranca en `Destino.Sala` (`P/ui/core/Navegacion.kt`, `MainActivity.kt`). Gestión: `GestionViewModel` (`PasoPin { CARGANDO, CREAR, PEDIR, DENTRO }`, `pasoInicial()`, `tocar()`, `comprobarSesion()`), detector de toques en `GestionPantalla.kt:~75` con `pointerInput` + `PointerEventPass.Initial`. Diálogo del cajón: `DialogoAbrirCajon` en `P/ui/core/caja/CajaDialogos.kt:278`; `SalaViewModel.abrirCajon(pin, motivo, alCerrar)`.
- **Ajustes:** `object Ajuste` en `P/application/Puertos.kt:249`; `CambiarPermisoAgotado`/`CambiarCierreGestion` en `gestion/Calendario.kt:89,111`; `PermisosPantalla.kt`; `RegistroViewModel.kt` (`queEs`, `nombreDeAjuste`, `linea`).
- **Ventas:** `Cuenta.abiertaPor: Actor`; `Venta.empleadoId` = quien cobra; `OrderRepository.cuenta(id)` lee también cerradas. `ResumenCaja` (`P/domain/caja/ResumenCaja.kt`, `@Serializable`), `resumir(...)`, `calcularResumen(...)` en `CasosCaja.kt:248` (ya construye `cuentasDelTurno`), `maquetaResumen(..., quien: (String) -> String)` en `P/domain/impresion/Cierre.kt:27` con `lineasPorGrupo`. `nombreParaPapel` en `ColaImpresion.kt:~63` solo conoce encargado y camarero genérico.
- **Pruebas:** `Escenario` (`T/application/Fakes.kt:608`) con `actor = Ejemplos.ACTOR` y los casos construidos a mano; `casosGestion(e)` en `T/ui/core/gestion/CasosDePrueba.kt`; `ReglaMain`, `ReglaActividadCompose`, `createComposeRule`.

## Estructura de ficheros

| Fichero | Responsabilidad |
|---|---|
| `domain/personal/Permisos.kt` (nuevo) | `Permiso`, `Decision`, `decidir(rol, permiso, ajustes)` |
| `application/personal/SesionTablet.kt` (nuevo) | Sesión de empleado de la tablet, `QuienOpera`, `ComprobarPinEmpleado` |
| `application/personal/ExigirPermiso.kt` (nuevo) | Aplica la tabla y pide el PIN cuando toca |
| `application/caja/VentasPorCamarero.kt` (nuevo) | Consulta por rango de jornadas |
| `ui/core/acceso/` (nuevo) | «¿Quién eres?» de la tablet y su ViewModel; detector de toques |
| `ui/comandera/QuienEresComun.kt` (nuevo) | El composable compartido con el móvil |
| `ui/core/gestion/VentasCamareroPantalla.kt` (nuevo) | Apartado de Gestión |

---

### Task 1: Tabla de permisos y motivos del cajón

**Files:**
- Create: `P/domain/personal/Permisos.kt`
- Modify: `P/domain/caja/Caja.kt` (motivos del cajón), `P/application/Puertos.kt` (`object Ajuste`)
- Test: `T/domain/personal/PermisosTest.kt`

**Interfaces:**
- Produces:

```kotlin
enum class Permiso {
    OPERAR_CUENTA, QUITAR_SIN_ENVIAR, ANULAR_ENVIADO, INVITAR, ANULAR_CUENTA,
    COBRAR, ABRIR_CAJA, ENTRADA_CAJA, SALIDA_CAJA, CAJON_SIN_COBRO,
    INFORME_X, CERRAR_CAJA, REIMPRIMIR_Z, VER_TICKETS, REIMPRIMIR_TICKET,
    ENTRAR_GESTION, VENTAS_POR_CAMARERO,
}
enum class Decision { SI, CON_PIN, NO }
data class AjustesPermisos(val camarerosCobran: Boolean, val camarerosAbrenCajon: Boolean)
fun decidir(rol: RolEmpleado, permiso: Permiso, a: AjustesPermisos): Decision
enum class MotivoCajon(val texto: String, val pideNota: Boolean) { DAR_CAMBIO("Dar cambio", false), ERROR_COBRO("Error en un cobro", false), OTRO("Otro", true) }
```

`Ajuste.CAMAREROS_COBRAN = "waiters_can_charge"`, `Ajuste.CAMAREROS_ABREN_CAJON = "waiters_can_open_drawer"`, `Ajuste.MINUTOS_SESION_TABLET = "tablet_session_minutes"`. Valor ausente: los dos interruptores cuentan como sí; los minutos, 10.

- [ ] **Step 1: Prueba que falla** (`PermisosTest`): para `ENCARGADO`, todo da `SI`. Para `CAMARERO` con los dos interruptores encendidos: `OPERAR_CUENTA`, `QUITAR_SIN_ENVIAR`, `COBRAR`, `ABRIR_CAJA`, `ENTRADA_CAJA`, `CAJON_SIN_COBRO`, `VER_TICKETS`, `REIMPRIMIR_TICKET` dan `SI`; `ANULAR_ENVIADO`, `INVITAR`, `ANULAR_CUENTA`, `SALIDA_CAJA` dan `CON_PIN`; `INFORME_X`, `CERRAR_CAJA`, `REIMPRIMIR_Z`, `ENTRAR_GESTION`, `VENTAS_POR_CAMARERO` dan `NO`. Con `camarerosCobran = false`, `COBRAR` da `CON_PIN`; con `camarerosAbrenCajon = false`, `CAJON_SIN_COBRO` da `CON_PIN`. Una prueba por fila, con el nombre de la fila en el nombre de la prueba.
- [ ] **Step 2: Comprobar que falla. Step 3: Implementar** con un `when` exhaustivo. **Step 4: Suite entera. Step 5: Commit** «Permisos: tabla por rol y motivos del cajón».

---

### Task 2: Sesión de la tablet y quién opera

**Files:**
- Create: `P/application/personal/SesionTablet.kt`
- Modify: `P/di/ClockModule.kt`, los 18 casos de uso de «Contexto del código», `P/application/lan/SesionesLan.kt` (extraer la comprobación del PIN), `P/application/personal/Empleados.kt` (`BajaEmpleado`), `T/application/Fakes.kt` (`Escenario`), y las pruebas que construyen `Actor`.
- Test: `T/application/personal/SesionTabletTest.kt`

**Interfaces:**
- Consumes: `AutorizarEncargado`, `SesionEncargado`, `EmpleadosRepository`, `CodificadorPin`, `EstadoPin`, `AuditLog`.
- Produces:

```kotlin
/** Quién hace lo que se pide. En la tablet, la sesión; en las pruebas, uno fijo. */
fun interface QuienOpera { fun actor(): Actor }

data class Operador(val empleadoId: String, val nombre: String, val rol: RolEmpleado)

/** Comprueba el PIN de un empleado: el del encargado (AlmacenPin) o el de su ficha. Comparte bloqueo con el móvil. */
class ComprobarPinEmpleado @Inject constructor(...) { suspend operator fun invoke(empleadoId: String, pin: String, dispositivoId: String): Operador }

@Singleton
class SesionTablet @Inject constructor(comprobar: ComprobarPinEmpleado, sesionGestion: SesionEncargado, reloj: Clock, ...) : QuienOpera {
    val operador: StateFlow<Operador?>
    suspend fun entrar(empleadoId: String, pin: String): Operador   // si es el encargado, abre también SesionEncargado
    fun salir()                                                     // cierra también SesionEncargado
    fun tocar()
    fun retener(); fun soltar()                                     // diálogos y cobro abiertos: no caduca mientras haya alguno
    fun fijarMinutos(minutos: Int)
    fun comprobar()                                                 // caduca si toca; emite null en operador
    override fun actor(): Actor                                     // lanza ErrorCuenta.SinPermiso("operar") sin sesión
}
```

- [ ] **Step 1: Pruebas que fallan** (`SesionTabletTest`, con reloj de prueba): entrar como encargado con el PIN de Permisos abre también `SesionEncargado`; entrar como camarero con su PIN no la abre; PIN malo da `PinIncorrecto` y el bloqueo es el mismo que en el móvil (compartido por empleado); sin PIN de ficha da el aviso de Personal; `actor()` devuelve el operador con dispositivo `"core"`; sin sesión `actor()` lanza; caduca a los minutos fijados sin toques; un `tocar()` lo alarga; con un `retener()` sin `soltar()` no caduca; `salir()` cierra las dos sesiones; un empleado dado de baja (`BajaEmpleado`) pierde la sesión de la tablet.
- [ ] **Step 2: Implementar.** Extraer de `AbrirSesionEmpleado` la comprobación del PIN a `ComprobarPinEmpleado` y que el móvil la use igual (sus pruebas no deben cambiar de resultado).
- [ ] **Step 3: Sustituir el actor fijo.** En los 18 casos de uso, `private val actor: Actor` pasa a `private val quien: QuienOpera`, y cada uso de `actor` dentro de `invoke` pasa a `quien.actor()` (una vez por invocación, en una variable local). Donde hay `por ?: actor`, queda `por ?: quien.actor()`, para que las órdenes del móvil sigan firmando con su camarero sin necesitar sesión en la tablet. `ClockModule.actor()` desaparece; `QuienOpera` se enlaza a `SesionTablet`. `SesionEncargado` sigue recibiendo un `Actor` base solo para el dispositivo `"core"`: proveerlo con un `@Provides @Named("core")` o un valor fijo dentro del módulo.
- [ ] **Step 4:** En el `Escenario`, `val quien = QuienOpera { Ejemplos.ACTOR }` y todos los casos con `quien`. Las pruebas que necesiten otro actor usan otro `QuienOpera`. Comprobar que nada de `data/lan` necesita sesión de tablet.
- [ ] **Step 5: Suite entera y `./gradlew :app:assembleDebug`. Step 6: Commit** «Personal: sesión de empleado en la tablet y quién opera».

---

### Task 3: Aplicar los permisos

**Files:**
- Create: `P/application/personal/ExigirPermiso.kt`
- Modify: `Cobrar.kt`, `AbrirCajon.kt`, `CasosCaja.kt` (`RegistrarMovimiento`, `PedirInformeX`, `CerrarTurno`, `ReimprimirCierre`), `Anular.kt`, `Reimprimir.kt`, `P/application/pantalla/Locales.kt` (`autorizaSinPin`), `P/application/gestion/Calendario.kt` (cambios de ajustes), `P/data/lan/RutasLan.kt` (si hace falta para mantener el mismo resultado)
- Test: `T/application/personal/ExigirPermisoTest.kt` y las de cada caso tocado

**Interfaces:**
- Consumes: `decidir`, `Permiso`, `Decision`, `MotivoCajon` (Task 1); `QuienOpera`, `SesionTablet` (Task 2); `AutorizarEncargado`, `AjustesRepository`, `EmpleadosRepository`.
- Produces:

```kotlin
class ExigirPermiso @Inject constructor(autorizar: AutorizarEncargado, ajustes: AjustesRepository, empleados: EmpleadosRepository) {
    /** Devuelve quién autoriza: el propio operador si es encargado o tiene permiso; el encargado si hizo falta su PIN.
     *  Lanza ErrorCuenta.PinNecesario si hace falta PIN y no llega, y ErrorCuenta.SinPermiso si es «No». */
    suspend operator fun invoke(quien: Actor, permiso: Permiso, pin: String?): String?
}
class CambiarAjustesPermisos @Inject constructor(...) { suspend fun camarerosCobran(si: Boolean); suspend fun camarerosAbrenCajon(si: Boolean); suspend fun minutosSesionTablet(m: Int) }
```

- [ ] **Step 1: Pruebas que fallan.** `ExigirPermisoTest` cubre las tres decisiones para encargado y camarero, PIN bueno, malo y ausente, y los interruptores. Pruebas por caso:
  - Cobrar como camarero con el interruptor encendido no pide PIN; apagado lo pide y el evento guarda `autorizadoPor`.
  - El cajón exige `MotivoCajon`, y nota con «Otro».
  - Salida de caja como camarero con PIN; como encargado identificado, sin PIN.
  - X, cierre y reimprimir Z: como encargado sin PIN, y como camarero `SinPermiso`.
  - Anular, invitar y anular cuenta en la tablet como encargado identificado, sin PIN; como camarero, con PIN.
  - Las mismas órdenes desde el móvil dan el mismo resultado que hoy.
  - Cada interruptor nuevo se cambia con `exigirEncargado` y deja `AJUSTE_CAMBIADO`.
- [ ] **Step 2: Implementar.** Las firmas cambian así: `CobrarEnEfectivo.invoke(cuentaId, version, entregado, pin: String? = null)`; `AbrirCajon.invoke(motivo: MotivoCajon, nota: String?, pin: String?)`; `PedirInformeX.invoke(pin: String?)`; `CerrarTurno.invoke(pin: String?, recuento, motivo, nota)`; `RegistrarMovimiento` sin cambio de firma (el PIN ya es opcional). Cada caso llama a `exigir(quien.actor(), Permiso.X, pin)` antes de la transacción, igual que hoy `autorizar(pin)`. `PuertoCuentaLocal.autorizaSinPin()` devuelve si el operador es encargado. En los casos de anular, cuando el operador de la tablet es el encargado, `encargado` se rellena con su id.
- [ ] **Step 3: Suite entera. Step 4: Commit** «Permisos: cobrar, cajón, caja y anulaciones según el rol».

---

### Task 4: Identificarse en la tablet

**Files:**
- Create: `P/ui/comandera/QuienEresComun.kt`, `P/ui/core/acceso/AccesoViewModel.kt`, `P/ui/core/acceso/AccesoPantalla.kt`
- Modify: `P/ui/comandera/ComanderaPantallas.kt` (usar el común), `P/ui/core/MainActivity.kt`, `P/ui/core/sala/SalaPantalla.kt` (nombre ▾ y acciones según permiso), `P/ui/core/gestion/GestionViewModel.kt` (entrar sin PIN si la sesión de Gestión ya está abierta), `P/ui/core/caja/` y `P/ui/core/cobro/` (`retener`/`soltar`, PIN cuando toque, motivos del cajón)
- Test: `T/ui/core/acceso/AccesoViewModelTest.kt`, `T/ui/core/acceso/AccesoPantallaTest.kt`, pruebas de Sala, Cobro y Caja afectadas, y `T/ui/comandera/` (que no cambie)

**Interfaces:**
- Consumes: `SesionTablet`, `ConsultarEmpleados.activos()`, `ExigirPermiso` / `decidir` (para ocultar lo «No»).
- Produces: `@Composable QuienEresComun(empleados: List<Pair<String,String>>, elegido: String?, pin: String, error: String?, entrando: Boolean, alElegir: (String) -> Unit, alTeclear: (Char) -> Unit, alBorrar: () -> Unit, alEntrar: () -> Unit)`; `AccesoViewModel(sesion: SesionTablet, empleados: ConsultarEmpleados)`.

- [ ] **Step 1: Pruebas.**
  - Sin sesión, la tablet muestra «¿Quién eres?» con los empleados activos, el encargado incluido. Al entrar va a la Sala, con el nombre arriba (`PACO ▾`), y **Cambiar de persona** vuelve a «¿Quién eres?».
  - Un toque en cualquier pantalla llama a `tocar()`. Con un diálogo de cobro, PIN, caja o cajón abierto, la sesión no caduca.
  - Al caducar se vuelve a «¿Quién eres?» sin perder la mesa abierta en la base.
  - Como camarero no salen **Informe X**, **Cerrar caja**, **Reimprimir** en Cierres ni **Gestión**.
  - Como encargado, Gestión entra sin pedir el PIN.
  - Cobrar como camarero con el interruptor apagado pide el PIN del encargado en el cobro.
  - El diálogo del cajón muestra los tres motivos y pide nota con «Otro».
  - La pantalla del móvil sigue igual (sus pruebas no cambian).
- [ ] **Step 2: Implementar.** Detector de toques en la raíz de la tablet con `pointerInput` y `PointerEventPass.Initial`, como en `GestionPantalla`. Comprobar la caducidad cada 10 s. Los diálogos y la pantalla de cobro llaman a `retener()` en un `DisposableEffect` y a `soltar()` al salir.
- [ ] **Step 3: Suite entera y `assembleDebug`. Step 4: Commit** «Tablet: identificarse, cambiar de persona y permisos en pantalla».

---

### Task 5: Gestión › Permisos y Registro

**Files:**
- Modify: `P/ui/core/gestion/PermisosPantalla.kt`, `GestionViewModel.kt` (`CasosGestion`), `RegistroViewModel.kt`, `MainActivity.kt` (fijar los minutos de la sesión desde el ajuste)
- Test: `T/ui/core/gestion/PermisosPantallaTest.kt` (o la que exista), `T/ui/core/gestion/RegistroViewModelTest.kt`

**Interfaces:**
- Consumes: `CambiarAjustesPermisos` (Task 3), `SesionTablet.fijarMinutos` (Task 2).

- [ ] **Step 1: Pruebas.** En Permisos, dos interruptores nuevos con estos textos exactos: «Los camareros pueden cobrar» y «Los camareros pueden abrir el cajón sin cobrar». Además, «Cerrar la sesión de la tablet tras», con 2, 5, 10, 15 y 30 minutos y 10 por defecto. Al cambiar los minutos, la sesión de la tablet usa el valor nuevo. En el Registro: el cambio de cada ajuste, con sus nombres; la entrada y la salida de la tablet («Entrada en la tablet», «Cambio de persona»), si la tarea 2 las registra; y en el cajón, el motivo de la lista.
- [ ] **Step 2: Implementar. Step 3: Suite entera. Step 4: Commit** «Gestión: permisos de los camareros y sesión de la tablet».

---

### Task 6: Ventas por camarero

**Files:**
- Create: `P/application/caja/VentasPorCamarero.kt`, `P/ui/core/gestion/VentasCamareroPantalla.kt`
- Modify: `P/domain/caja/ResumenCaja.kt` (`porCamarero: List<LineaResumen> = emptyList()`, `resumir(..., camareroDe: (cuentaId: String) -> String)`), `P/application/caja/CasosCaja.kt` (`calcularResumen` con `cuentasDelTurno`), `P/domain/impresion/Cierre.kt` (bloque «Por camarero» tras «Por zona»), `P/application/impresion/ColaImpresion.kt` (resolver nombres reales de empleados en lugar de `nombreParaPapel`), `GestionPantalla.kt` (pestaña o apartado «Ventas por camarero», solo encargado)
- Test: `T/domain/caja/ResumenCajaTest.kt`, `T/domain/impresion/CierreTest.kt`, `T/application/impresion/ColaImpresionTest.kt`, `T/application/caja/VentasPorCamareroTest.kt`

**Interfaces:**
- Produces: `class VentasPorCamarero @Inject constructor(ventas, cuentas, empleados, ajustes, reloj, zona) { suspend operator fun invoke(desde: LocalDate, hasta: LocalDate): List<LineaResumen> }` (jornadas de negocio con `jornadaDe` y `Ajuste.INICIO_JORNADA`; nombre del camarero; ordenado por importe de mayor a menor; total aparte en la pantalla).

- [ ] **Step 1: Pruebas.**
  - En el resumen, una mesa abierta por Paco en el móvil y cobrada por el encargado en la tablet cuenta para Paco. Una mesa de antes de esta versión cuenta para el encargado.
  - En el papel aparece el bloque «Por camarero» con el nombre real. Un Z guardado sin `porCamarero` (JSON de ejemplo) se reimprime sin el bloque e igual que antes.
  - La consulta por rango suma las jornadas pedidas y excluye las de fuera.
  - En la pantalla: elegir un día o un rango, ver una fila por camarero con tickets e importe, y el total. Como camarero, no aparece.
- [ ] **Step 2: Implementar. Step 3: Suite entera y `assembleDebug`. Step 4: Commit** «Ventas por camarero en el X, el Z y Gestión».

---

### Task 7: Documentación

**Files:** `docs/runbook.md`, `docs/funciones.md`, `docs/planificacion.md`.

- [ ] **Step 1:** `runbook.md`: «Identificarse en la tablet», «Cambiar de persona», «La tablet vuelve a pedir quién eres», tabla de permisos, interruptores, motivos del cajón, «Ventas por camarero». Lo que el código haga de verdad.
- [ ] **Step 2:** `funciones.md`: roles y permisos. `planificacion.md`: corregir la decisión de roles (cajón sin cobrar con interruptor) y el estado de la entrega 2 en curso.
- [ ] **Step 3: Commit** «Documentación: roles y permisos».

---

### Task 8: Pruebas en el bar (controlador)

No la hace un subagente: necesita `adb` y al usuario.

- [ ] **Step 1:** avisar antes: imprime y abre el cajón. Caja de pruebas (debug) instalada encima.
- [ ] **Step 2:** las seis pruebas de la spec §8.2, con evidencias en `PRIVATE/evidencias/`.
- [ ] **Step 3:** `docs/planificacion.md`: entrega 2 de la fase 4 hecha. Commit «Planificación: fase 4, entrega 2 hecha».
