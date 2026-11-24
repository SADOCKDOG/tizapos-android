# Fase 6, entrega 2: cobro con tarjeta integrado — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cobrar una cuenta mandando el importe al datáfono (sandbox de SumUp, solo en la app de pruebas), con intentos guardados antes de llamar, la cuenta bloqueada mientras tanto, recuperación al arrancar y resolución a mano por el encargado; la release no cambia a la vista.

**Architecture:** Puerto `CardPaymentPort` (ADR 0003) en `application/tarjeta`, sin Android. Una tabla `card_payment_attempts` (esquema 17) guarda cada intento antes de llamar al proveedor; un servicio `@Singleton` del Core ejecuta el cobro en su propio ámbito y aplica el resultado en una transacción (venta `TARJETA`, ticket, cuenta cerrada). El datáfono lo da `ProveedorDatafono`: en release, ninguno; en debug, `SumUpCloudAdapter` si `local.properties` tiene sus claves.

**Tech Stack:** Kotlin, Compose M3, Hilt, Room/SQLCipher (esquema 16 → 17), cliente Ktor (ya en el proyecto), JUnit, Robolectric y `ktor-server-test-host` (ya en el proyecto) para el falso SumUp.

**Spec:** `docs/superpowers/specs/2026-11-23-fase6-tarjeta-2-cobro-integrado-design.md`

## Global Constraints

- Esquema de la versión 16 a la 17 con `MIGRACION_16_17`, que no borra nada; `SinBorradosTest` no admite borrados nuevos.
- **La release no cambia a la vista**: sin datáfono, la pantalla de cobro es idéntica a la de hoy. La release no lleva `SumUpCloudAdapter` ni campos `sumup.*` en su `BuildConfig`.
- Credenciales: `sumup.apiKey`, `sumup.merchantCode`, `sumup.readerId` en `local.properties` → `BuildConfig` **solo en debug**. Nunca en git, nunca en el log. No leer `local.properties` ni `keystore.properties` a mano (Gradle sí).
- **Sin datos de tarjeta**: ni número, ni caducidad, ni últimos dígitos, en tabla, log ni papel.
- El intento se guarda (`IN_PROGRESS`) **antes** de llamar al proveedor; con un intento `IN_PROGRESS` o `UNKNOWN` en la cuenta no se empieza otro ni se cambia la cuenta.
- Textos exactos (spec §4, §5, §6): «Tarjeta», «Tarjeta · <importe>», «Esperando al datáfono…», «Pide al cliente que pase la tarjeta», «Cancelar», «Tarjeta denegada», «Cobro cancelado», «No sabemos si se ha cobrado.», «Comprobando con el datáfono…», «Comprobar ahora», «Resolver a mano», «Mira el datáfono: ¿se cobró este importe?», «Sí se cobró», «No se cobró», «Hay un cobro con tarjeta en curso en esta cuenta», «Hay un cobro con tarjeta sin resolver en la mesa <X>», «Cobro con tarjeta sin venta: revisa y devuelve en el datáfono», «Pagado con tarjeta · Op. <código>».
- `PROTOCOLO_LAN` no cambia: el bloqueo es un `ErrorCuenta.TransicionInvalida`.
- Sin dependencias nuevas. Textos y comentarios en español con tildes. Ficheros LF.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`. Nunca dos Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`; sin amend, reset, force push ni push. Los subagentes no usan adb ni llaman a la API real de SumUp.

## Review Focus

1. Doble toque en «Tarjeta» (o dos tablets a la vez) → un solo intento; el segundo falla con «Hay un cobro con tarjeta en curso en esta cuenta». Test en la tarea 2.
2. La app muere con un intento `IN_PROGRESS` → al arrancar pasa a `UNKNOWN` y se consulta; si estaba aprobado, se cierra la cuenta con su venta. Test en la tarea 2.
3. «Cancelar» cuando el proveedor responde que ya no se puede → el intento sigue `IN_PROGRESS` y se espera el resultado; nunca `CANCELLED` sin confirmación. Test en la tarea 2.
4. Un móvil manda una comanda a una cuenta con intento pendiente → rechazada con el texto del bloqueo, sin cambiar la cuenta. Test en la tarea 2.
5. La consulta automática da «aprobado» a la vez que el encargado resuelve a mano → una sola venta; el segundo encuentra el intento ya resuelto y no hace nada. Test en la tarea 3.

---

## Ficheros

| Fichero | Qué hace |
|---|---|
| `domain/tarjeta/IntentoCobro.kt` (nuevo) | `EstadoIntento`, `ResolucionIntento`, `IntentoCobroTarjeta` y sus transiciones |
| `application/tarjeta/CardPaymentPort.kt` (nuevo) | Puerto del ADR, `ProveedorDatafono`, `IntentosCobroRepository` |
| `application/tarjeta/CobrosTarjeta.kt` (nuevo) | Servicio del Core: empezar, consultar, cancelar, aplicar, recuperar al arrancar |
| `application/tarjeta/ResolverCobroTarjeta.kt` (nuevo) | Resolución a mano |
| `data/db/IntentoCobroEntities.kt`, `data/repo/RoomIntentosCobroRepository.kt` (nuevos), `Migraciones.kt`, `PosDatabase.kt`, `schemas/…/17.json` | Esquema 17 |
| `src/debug/…/data/tarjeta/SumUpCloudAdapter.kt`, `src/debug/…/di/DatafonoModule.kt`, `src/release/…/di/DatafonoModule.kt` (nuevos) | Adaptador y su activación por variante |
| `application/cuenta/EditorCuenta.kt`, `EnviarDesdeComandera.kt`, `Cobrar.kt` (`cerrarConVenta`), `Clientes.kt` (cobro «A cuenta») | Bloqueo de la cuenta |
| `application/cuenta/NumerosOperacion.kt` (`CobrosConTarjeta`), `application/impresion/ColaImpresion.kt`, `domain/impresion/Ticket.kt` | Cierre y papel con `TARJETA` |
| `domain/personal/Permisos.kt`, `application/Puertos.kt` | Permiso y eventos nuevos |
| `ui/core/cobro/*`, `ui/core/caja/*`, `ui/core/gestion/RegistroViewModel.kt`, `LaTerrazaApp.kt` | Pantallas y arranque |

---

### Task 1: Dominio, puerto y datos (esquema 17)

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/tarjeta/IntentoCobro.kt`, `app/src/main/java/es/laterraza/tpv/application/tarjeta/CardPaymentPort.kt`, `app/src/main/java/es/laterraza/tpv/data/db/IntentoCobroEntities.kt`, `app/src/main/java/es/laterraza/tpv/data/repo/RoomIntentosCobroRepository.kt`, `app/src/test/java/es/laterraza/tpv/application/tarjeta/FakeCardPayment.kt`
- Modify: `data/db/Migraciones.kt` (`MIGRACION_16_17`), `data/db/PosDatabase.kt` (versión 17, entidad, DAO, `addMigrations`), el módulo Hilt que enlaza repositorios, `app/schemas/…/17.json` (KSP)
- Test: `domain/tarjeta/IntentoCobroTest.kt`, `data/MigracionTest.kt`, `data/SinBorradosTest.kt`, `RoomIntentosCobroTest.kt` junto a las demás pruebas Room

**Interfaces:**
- Produces:
  ```kotlin
  // domain/tarjeta/IntentoCobro.kt — se guardan por nombre
  enum class EstadoIntento { IN_PROGRESS, APPROVED, DECLINED, CANCELLED, UNKNOWN, FAILED }
  enum class ResolucionIntento { AUTO, MANUAL }
  enum class ProveedorTarjeta { SUMUP, FAKE }
  data class IntentoCobroTarjeta(
      val id: String, val cuentaId: String, val versionCuenta: Long, val importe: Cents,
      val proveedor: ProveedorTarjeta, val referenciaCliente: String, val referenciaProveedor: String?,
      val estado: EstadoIntento, val codigoTransaccion: String?, val motivoDenegacion: String?,
      val resolucion: ResolucionIntento?, val ventaId: String?,
      val creadoTs: Long, val actualizadoTs: Long, val empleadoId: String, val resueltoPor: String?,
  ) {
      val pendiente: Boolean   // IN_PROGRESS o UNKNOWN
  }
  // Transiciones permitidas: IN_PROGRESS → cualquiera salvo IN_PROGRESS; UNKNOWN → APPROVED, DECLINED,
  // CANCELLED, FAILED; los demás son finales. Una no permitida → IllegalStateException.
  fun IntentoCobroTarjeta.pasarA(estado: EstadoIntento, ts: Long, ...): IntentoCobroTarjeta

  // application/tarjeta/CardPaymentPort.kt
  @JvmInline value class ProviderRef(val valor: String)
  data class ChargeRequest(val referenciaCliente: String, val importe: Cents, val descripcion: String)
  sealed interface ChargeResult {
      data class Approved(val ref: ProviderRef, val codigoTransaccion: String) : ChargeResult
      data class Declined(val ref: ProviderRef?, val motivo: String?) : ChargeResult
      data class Cancelled(val ref: ProviderRef?) : ChargeResult
      data class Unknown(val ref: ProviderRef?) : ChargeResult
  }
  interface CardPaymentPort {
      val proveedor: ProveedorTarjeta
      /** Llama a [alReferencia] en cuanto el proveedor da su referencia, antes del resultado. */
      suspend fun charge(request: ChargeRequest, alReferencia: suspend (ProviderRef) -> Unit): ChargeResult
      suspend fun queryStatus(referenciaCliente: String, ref: ProviderRef?): ChargeResult
      suspend fun cancel(ref: ProviderRef?): Boolean
  }
  /** null = sin datáfono: la pantalla de cobro no enseña «Tarjeta». */
  fun interface ProveedorDatafono { fun datafono(): CardPaymentPort? }
  interface IntentosCobroRepository {
      suspend fun insertar(i: IntentoCobroTarjeta)
      suspend fun actualizar(i: IntentoCobroTarjeta)
      suspend fun intento(id: String): IntentoCobroTarjeta?
      suspend fun pendienteDeCuenta(cuentaId: String): IntentoCobroTarjeta?
      suspend fun pendientes(): List<IntentoCobroTarjeta>
      fun observarDeCuenta(cuentaId: String): Flow<IntentoCobroTarjeta?>   // el más reciente
      suspend fun aprobadosSinVenta(desdeTs: Long): List<IntentoCobroTarjeta>
      suspend fun deVentas(ventaIds: Collection<String>): Map<String, IntentoCobroTarjeta>
  }
  ```
  `ChargeResult` no lleva `cardLast4` (spec §7.2).
- Tabla `card_payment_attempts` con las columnas de spec §7.1; índices (`order_id`, `status`) y `client_ref` único. El DAO tiene `INSERT`, `UPDATE` y consultas; **ningún `DELETE`**.
- `FakeCardPayment` (solo `src/test`): cola de resultados programables por llamada (`Approved`, `Declined`, `Cancelled`, `Unknown`, lanzar `IOException`, suspender hasta que se libere un `CompletableDeferred`), y `cancelarDevuelve: Boolean`; registra las llamadas.

- [ ] **Step 1: Tests que fallan.**
  - `IntentoCobroTest`: `pendiente` es true solo con `IN_PROGRESS` y `UNKNOWN`; `IN_PROGRESS → APPROVED` vale; `UNKNOWN → APPROVED` vale; `APPROVED → FAILED` lanza; `FAILED → APPROVED` lanza; `IN_PROGRESS → IN_PROGRESS` lanza.
  - `MigracionTest`: 16 → 17 crea `card_payment_attempts` con sus columnas e índices y conserva `card_op_refs` y `sales`; la cadena hasta la 17 valida.
  - `SinBorradosTest`: sigue pasando.
  - `RoomIntentosCobroTest`: insertar y actualizar; `pendienteDeCuenta` solo devuelve `IN_PROGRESS`/`UNKNOWN`; `client_ref` repetido falla; `pendientes()` de varias cuentas; `deVentas` por `sale_id`; `aprobadosSinVenta` devuelve `APPROVED` con `sale_id` nulo.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests "*IntentoCobro*" --tests "*MigracionTest*" --tests "*SinBorradosTest*"`. Expected: FAIL (no compila).
- [ ] **Step 3: Implement** dominio, puerto, entidad, DAO, repositorio, migración, versión 17 y enlace Hilt; KSP genera `17.json`. `FakeCardPayment` en `src/test`.
- [ ] **Step 4: Run** la batería completa. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `Tarjeta integrada: intentos de cobro y puerto del datáfono (esquema 17)`.

---

### Task 2: Cobrar, consultar, cancelar, recuperar y bloquear la cuenta

**Files:**
- Create: `application/tarjeta/CobrosTarjeta.kt`, `src/debug/java/es/laterraza/tpv/di/DatafonoModule.kt` y `src/release/java/es/laterraza/tpv/di/DatafonoModule.kt` (ambos dan `ProveedorDatafono { null }` en esta tarea; la tarea 4 cambia el de debug)
- Modify: `application/cuenta/EditorCuenta.kt`, `application/cuenta/EnviarDesdeComandera.kt`, `application/cuenta/Cobrar.kt` (`cerrarConVenta`), `application/cuenta/Clientes.kt` (cobro «A cuenta», línea ~383), `application/Puertos.kt` (eventos), `domain/impresion/Ticket.kt` y `application/impresion/ColaImpresion.kt` (línea ~412: ticket con `TARJETA`), `LaTerrazaApp.kt` (recuperar al arrancar, después de `datos.await()`)
- Test: `application/tarjeta/CobrosTarjetaTest.kt` (con `FakeCardPayment` y los repositorios en memoria de las demás pruebas de casos de uso), `CobrosTarjetaConRoomTest.kt` (transacción real), `TicketTest.kt`, pruebas del bloqueo junto a `EditorCuentaTest`/`EnviarDesdeComanderaTest`

**Interfaces:**
- Consumes: tarea 1.
- Produces:
  ```kotlin
  const val COBRO_TARJETA_EN_CURSO = "Hay un cobro con tarjeta en curso en esta cuenta"

  /** Dentro de la transacción del llamador: si la cuenta tiene un intento pendiente → ErrorCuenta.TransicionInvalida(COBRO_TARJETA_EN_CURSO). */
  class ExigirSinCobroTarjeta @Inject constructor(private val intentos: IntentosCobroRepository) {
      suspend operator fun invoke(cuentaId: String)
  }

  @Singleton
  class CobrosTarjeta @Inject constructor(/* tx, cuentas, ventas, emisores, trabajos, exigirTurno, reloj, ids, quien, permiso, auditoria, descontar, intentos, proveedor: ProveedorDatafono, ámbito propio */) {
      /** null si no hay datáfono. */
      val disponible: Boolean
      /** Permiso COBRAR (PIN si hace falta) y caja abierta antes; guarda el intento IN_PROGRESS en su transacción y lanza el cobro en el ámbito del Core. Devuelve el id del intento. */
      suspend fun empezar(cuentaId: String, version: Long, pin: String? = null): String
      fun observar(cuentaId: String): Flow<IntentoCobroTarjeta?>
      /** queryStatus y aplicar; sin datáfono o con error, el intento sigue UNKNOWN. */
      suspend fun comprobar(intentoId: String)
      /** cancel(); solo si el proveedor confirma (true) se espera el Cancelled del charge; con false no cambia nada. */
      suspend fun cancelar(intentoId: String): Boolean
      /** Al arrancar el Core: IN_PROGRESS → UNKNOWN y comprobar cada pendiente. */
      suspend fun recuperar()
  }
  ```
  - **Aplicar un resultado** (privado, una transacción, relee el intento dentro y no hace nada si ya no está pendiente): `Approved` → si la cuenta sigue abierta y en `versionCuenta`, `cerrarConVenta` con `Pago(MetodoPago.TARJETA, total, null, null)`, ticket (sin cajón), intento `APPROVED`/`AUTO` con `ventaId` y `codigoTransaccion`, evento `COBRO_TARJETA`; si no, intento `APPROVED` sin venta y evento `COBRO_TARJETA_SIN_VENTA`. `Declined` → `DECLINED` con motivo; `Cancelled` → `CANCELLED`; `Unknown` → `UNKNOWN`. Un error inesperado de `charge` → `UNKNOWN`.
  - `cerrarConVenta` lo llama `CobrosTarjeta` sin pasar por `ExigirSinCobroTarjeta` (el propio intento es el pendiente); el resto de llamadores sí lo pasan.
  - `TipoEvento`: `COBRO_TARJETA`, `COBRO_TARJETA_SIN_VENTA` (y en la tarea 3 `COBRO_TARJETA_RESUELTO`).
  - Ticket: con `MetodoPago.TARJETA`, «Pagado con tarjeta · Op. <codigoTransaccion>» (la cola lo lee con `intentos.deVentas`); sin código, «Pagado con tarjeta».

- [ ] **Step 1: Tests que fallan** (`CobrosTarjetaTest`, con un reloj y un `TestScope` como ámbito):
  - aprobado: una venta `TARJETA` con el total, la cuenta cerrada, un trabajo `TICKET` y ningún `CAJON`, el intento `APPROVED`/`AUTO` con `ventaId` y código, el evento `COBRO_TARJETA`;
  - el intento está guardado `IN_PROGRESS` **antes** de la primera llamada al proveedor (el fake comprueba el repositorio al ser llamado);
  - denegado → `DECLINED`, cuenta abierta, sin venta; cancelado → `CANCELLED`; `Unknown` → `UNKNOWN`; `IOException` en `charge` → `UNKNOWN`;
  - **Review Focus 1:** `empezar` dos veces seguidas sobre la misma cuenta → la segunda lanza `TransicionInvalida(COBRO_TARJETA_EN_CURSO)`; un solo intento;
  - **Review Focus 3:** `cancelar` con `cancelarDevuelve = false` → devuelve false y el intento sigue `IN_PROGRESS`; con true y el charge devolviendo `Cancelled` → `CANCELLED`;
  - `comprobar` de un `UNKNOWN` con `queryStatus` aprobado → cierra la cuenta como el aprobado; con `Unknown` → sigue `UNKNOWN`;
  - **Review Focus 2:** `recuperar` con un `IN_PROGRESS` y el proveedor diciendo aprobado → venta y cuenta cerrada; con error → `UNKNOWN`;
  - aprobado con la cuenta en otra versión → intento `APPROVED` sin venta y evento `COBRO_TARJETA_SIN_VENTA`, la cuenta sin tocar;
  - sin datáfono → `disponible` false y `empezar` lanza `TransicionInvalida`;
  - sin caja abierta → `ErrorCaja` y ningún intento guardado; camarero sin permiso y sin PIN → `SinPermiso` y ningún intento.
  - Bloqueo: con un intento pendiente, `EditorCuenta.editar`, `EnviarDesdeComandera` (**Review Focus 4**), `CobrarEnEfectivo`, `CobrarConTarjetaManual` y el cobro «A cuenta» lanzan `TransicionInvalida(COBRO_TARJETA_EN_CURSO)` y no cambian la cuenta; con el intento resuelto vuelven a funcionar.
  - `CobrosTarjetaConRoomTest`: el aprobado aplicado con Room deja venta, intento y cuenta en una sola transacción (si falla el ticket, no queda nada).
  - `TicketTest`: `TARJETA` con código → «Pagado con tarjeta · Op. TX123»; sin código → «Pagado con tarjeta».
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests "*CobrosTarjeta*" --tests "*TicketTest*" --tests "*EditorCuenta*" --tests "*EnviarDesdeComandera*"`. Expected: FAIL.
- [ ] **Step 3: Implement** `ExigirSinCobroTarjeta` y su llamada en los cuatro sitios, `CobrosTarjeta` (ámbito `CoroutineScope(SupervisorJob() + Dispatchers.IO)` inyectable para las pruebas), eventos, ticket, los dos `DatafonoModule` y la llamada a `recuperar()` en `LaTerrazaApp` tras `datos.await()` (si falla, al log y la caja sigue).
- [ ] **Step 4: Run** la batería completa. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `Tarjeta integrada: cobro, consulta, cancelación, recuperación y bloqueo de la cuenta`.

---

### Task 3: Resolver a mano y cierre de caja

**Files:**
- Create: `application/tarjeta/ResolverCobroTarjeta.kt`
- Modify: `domain/personal/Permisos.kt` (`RESOLVER_COBRO_TARJETA`: encargado `SI`, camarero `CON_PIN`), `application/Puertos.kt` (`COBRO_TARJETA_RESUELTO`), `application/cuenta/NumerosOperacion.kt` (`CobrosConTarjeta` incluye `TARJETA`), el caso de uso de cierre en `application/caja/CasosCaja.kt` (comprobación de pendientes)
- Test: `ResolverCobroTarjetaTest.kt`, `CobrosConTarjetaTest.kt` (o el que ya existe), las pruebas del cierre en `application/caja`, `PermisosTest`

**Interfaces:**
- Consumes: tareas 1 y 2 (`CobrosTarjeta`, aplicar en transacción, `numeroOperacionValido`, `NumerosOperacionRepository`).
- Produces:
  ```kotlin
  class ResolverCobroTarjeta @Inject constructor(...) {
      /** Permiso RESOLVER_COBRO_TARJETA (PIN si hace falta). Solo con el intento pendiente; si ya no lo está → TransicionInvalida("Ese cobro ya está resuelto").
       *  cobrado = true: venta TARJETA como el aprobado, intento APPROVED/MANUAL, fila en card_op_refs (SALE, número o null = «Sin recibo»).
       *  cobrado = false: intento FAILED/MANUAL. Ambos: resueltoPor y evento COBRO_TARJETA_RESUELTO con "resultado" ("cobrado"/"no cobrado"). Una transacción. */
      suspend operator fun invoke(intentoId: String, cobrado: Boolean, numeroOperacion: String?, pin: String? = null)
  }
  // CobrosConTarjeta.deTurno: las ventas TARJETA entran con numero = codigoTransaccion del intento (AUTO) o el número vigente de card_op_refs (MANUAL).
  data class PendientesTarjeta(val sinResolver: List<Pair<IntentoCobroTarjeta, String /* nombre de la mesa */>>, val sinVenta: List<IntentoCobroTarjeta>)
  class PendientesTarjetaDelTurno @Inject constructor(...) { suspend operator fun invoke(): PendientesTarjeta }
  // El cierre (CerrarCaja) lanza ErrorCaja (o TransicionInvalida) con «Hay un cobro con tarjeta sin resolver en la mesa <X>» si hay alguno sin resolver.
  ```

- [ ] **Step 1: Tests que fallan.**
  - Resolver «Sí se cobró» con número → venta `TARJETA`, cuenta cerrada, ticket, intento `APPROVED`/`MANUAL` con `resueltoPor`, fila en `card_op_refs` con el número, evento con `resultado=cobrado`; con «Sin recibo» → la fila con número nulo.
  - «No se cobró» → `FAILED`/`MANUAL`, cuenta abierta y libre (se puede editar después).
  - Camarero sin PIN → `SinPermiso`; con PIN del encargado → vale y el evento lleva `autorizadoPor`.
  - Intento ya resuelto → `TransicionInvalida("Ese cobro ya está resuelto")`. **Review Focus 5:** aplicar un `Approved` automático y después resolver a mano (y al revés) → una sola venta.
  - Un intento resuelto a mano no lo vuelve a tocar `comprobar` ni `recuperar`.
  - `CobrosConTarjeta`: un turno con una venta `TARJETA_MANUAL` con número, una `TARJETA` automática y una `TARJETA` resuelta a mano «Sin recibo» → 3 cobros, total correcto, la manual sin recibo primero, la automática con su código.
  - Cierre: con un intento pendiente, cerrar caja falla con el texto de la mesa; resuelto, cierra. `PendientesTarjetaDelTurno.sinVenta` enseña los aprobados sin venta y no bloquea.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests "*ResolverCobroTarjeta*" --tests "*CobrosConTarjeta*" --tests "*Permisos*" --tests "*Cierre*"`. Expected: FAIL.
- [ ] **Step 3: Implement** el permiso, el caso de uso, la consulta de pendientes, la comprobación en el cierre y `CobrosConTarjeta` con `TARJETA`.
- [ ] **Step 4: Run** la batería completa. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `Tarjeta integrada: resolver a mano y cobros pendientes en el cierre`.

---

### Task 4: Adaptador de SumUp (solo debug)

**Files:**
- Create: `app/src/debug/java/es/laterraza/tpv/data/tarjeta/SumUpCloudAdapter.kt`
- Modify: `app/build.gradle.kts` (en `buildTypes.debug`: `buildConfigField` `SUMUP_API_KEY`, `SUMUP_MERCHANT_CODE`, `SUMUP_READER_ID` leídos de `local.properties`, cadena vacía si faltan; nada en release), `app/src/debug/java/es/laterraza/tpv/di/DatafonoModule.kt`
- Test: `app/src/testDebug/java/es/laterraza/tpv/data/tarjeta/SumUpCloudAdapterTest.kt` (falso SumUp con `testApplication` de `ktor-server-test-host`), `app/src/testRelease/java/es/laterraza/tpv/di/SinSumUpEnReleaseTest.kt`

**Interfaces:**
- Consumes: tarea 1 (`CardPaymentPort`, `ChargeResult`, `ProveedorTarjeta.SUMUP`).
- Produces:
  ```kotlin
  class SumUpCloudAdapter(
      private val cliente: HttpClient, private val base: String /* "https://api.sumup.com" */,
      private val apiKey: String, private val comercio: String, private val lector: String,
      private val intervaloMs: Long = 2_000, private val esperaMaxMs: Long = 90_000,
  ) : CardPaymentPort
  // DatafonoModule (debug): SumUpCloudAdapter con BuildConfig si las tres claves no están vacías; si no, ProveedorDatafono { null }.
  ```
- Llamadas (las de `tools/sumup_sandbox.py`): `charge` → `POST /v0.1/merchants/{comercio}/readers/{lector}/checkout` con `{"description": …, "total_amount": {"currency": "EUR", "minor_unit": 2, "value": <céntimos>}}`; toma `data.client_transaction_id` como `ProviderRef` y llama a `alReferencia`; después `queryStatus` cada `intervaloMs` hasta `esperaMaxMs`. `queryStatus` → `GET /v2.1/merchants/{comercio}/transactions?client_transaction_id=<ref>`: `SUCCESSFUL` → `Approved(ref, transaction_code)`, `FAILED` → `Declined`, `CANCELLED` → `Cancelled`, `PENDING` o 404 → `Unknown`. `cancel` → `POST /v0.1/merchants/{comercio}/readers/{lector}/terminate`, true con 2xx. Cabecera `Authorization: Bearer <apiKey>`. Error de red o 5xx → `Unknown` (nunca excepción hacia fuera).
- **Referencia propia:** antes de implementar, consultar la documentación pública de la API de lectores de SumUp (sin llamar a la API real) para ver si el `checkout` acepta un identificador del integrador o una clave de idempotencia. Si existe, mandar `referenciaCliente` ahí y usarlo en `queryStatus` cuando no haya `ProviderRef`; si no, `queryStatus` sin `ProviderRef` devuelve `Unknown` (spec §4.2). Anotar lo encontrado en el informe.

- [ ] **Step 1: Tests que fallan** (`SumUpCloudAdapterTest`, con rutas falsas en `testApplication` y el `client` de la prueba):
  - el checkout lleva el importe en céntimos y la cabecera Bearer; `alReferencia` recibe el `client_transaction_id`;
  - transacción `SUCCESSFUL` en la segunda consulta → `Approved` con el `transaction_code`; `FAILED` → `Declined`; `CANCELLED` → `Cancelled`;
  - siempre `PENDING` → `Unknown` al pasar `esperaMaxMs` (valores pequeños en la prueba);
  - checkout con 500 o conexión rota → `Unknown(null)`;
  - `cancel` con 204 → true; con 409 → false;
  - la clave no aparece en ningún mensaje de excepción ni en `toString()` del adaptador.
  - `SinSumUpEnReleaseTest`: `BuildConfig` de release no tiene campos `SUMUP_*` (por reflexión) y el `DatafonoModule` de release da `null`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests "*SumUpCloudAdapter*"` y `:app:testReleaseUnitTest --tests "*SinSumUpEnRelease*"`. Expected: FAIL.
- [ ] **Step 3: Implement** el adaptador, los `buildConfigField` de debug y el módulo.
- [ ] **Step 4: Run** la batería completa. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `Tarjeta integrada: adaptador del sandbox de SumUp en la app de pruebas`.

---

### Task 5: Pantallas

**Files:**
- Create: `ui/core/cobro/DialogoCobroTarjeta.kt` (espera, desconocido y resolver a mano)
- Modify: `ui/core/cobro/CobroViewModel.kt`, `ui/core/cobro/CobroPantalla.kt`, `ui/core/caja/CajaViewModel.kt` y `ui/core/caja/CierreCaja.kt` (aviso de pendientes con «Resolver a mano» y de aprobados sin venta en el paso de tarjeta), `ui/core/gestion/RegistroViewModel.kt` (textos de los eventos nuevos)
- Test: `CobroPantallaTest.kt`, `CierreCajaTest.kt` (o los que ya existen), `RegistroViewModelTest`

**Interfaces:**
- Consumes: `CobrosTarjeta` (`disponible`, `empezar`, `observar`, `comprobar`, `cancelar`), `ResolverCobroTarjeta`, `PendientesTarjetaDelTurno`, `DialogoNumeroOperacion` de la entrega 1.
- Comportamiento (spec §4, §5, §6, textos de Global Constraints):
  - «Tarjeta» solo con `disponible`; sin datáfono la pantalla es la de hoy.
  - Con el intento `IN_PROGRESS`: «Tarjeta · <importe>», «Esperando al datáfono…», «Pide al cliente que pase la tarjeta», «Cancelar». Si `cancelar` devuelve false, la pantalla sigue esperando.
  - `APPROVED` con venta → navega al ticket como los demás cobros. `DECLINED` → aviso «Tarjeta denegada» (+ motivo); `CANCELLED` → «Cobro cancelado»; la cuenta sigue en el cobro.
  - `UNKNOWN`: «No sabemos si se ha cobrado.», «Comprobando con el datáfono…» (llama a `comprobar` cada ~10 s mientras está abierta), «Comprobar ahora», «Resolver a mano» → «Mira el datáfono: ¿se cobró este importe?» con «Sí se cobró» (→ `DialogoNumeroOperacion`, con «Sin recibo») y «No se cobró»; PIN del encargado si hace falta, como en los cobros.
  - Al abrir el cobro de una cuenta con intento pendiente se entra directo en la espera o en el desconocido.
  - Cierre: si `PendientesTarjetaDelTurno().sinResolver` no está vacío, el cierre enseña «Hay un cobro con tarjeta sin resolver en la mesa <X>» con «Resolver a mano» (mismo diálogo) y no avanza hasta resolverlos; `sinVenta` sale en el paso de tarjeta como «Cobro con tarjeta sin venta: revisa y devuelve en el datáfono».
  - Registro: «Cobro con tarjeta», «Cobro con tarjeta sin venta», «Cobro con tarjeta resuelto a mano».

- [ ] **Step 1: Tests que fallan** (Compose con `CobrosTarjeta` sobre `FakeCardPayment`): sin datáfono no hay «Tarjeta»; con datáfono, tocarlo enseña la espera; aprobado navega al ticket; denegado enseña «Tarjeta denegada» y la cuenta sigue; «Cancelar» con el proveedor diciendo que no sigue en la espera; desconocido enseña sus botones; «Resolver a mano» → «Sí se cobró» → número → ticket; «No se cobró» → vuelve al cobro con la cuenta libre; el cierre con un pendiente enseña el aviso y resolver desde ahí deja seguir; los textos del Registro.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests "*CobroPantalla*" --tests "*CierreCaja*" --tests "*Registro*"`. Expected: FAIL.
- [ ] **Step 3: Implement** las pantallas.
- [ ] **Step 4: Run** la batería completa. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `Tarjeta integrada: pantallas de cobro, espera y resolución`.

---

### Task 6: Documentación

**Files:** `docs/adr/0003-cobro-con-tarjeta.md` (sin `cardLast4`; `charge` con `alReferencia`; resolución a mano; activación solo en debug hasta Comercia), `docs/runbook.md` (cobro integrado en la app de pruebas, el Virtual Solo abierto, desconocido y resolver a mano, el aviso del cierre), `docs/modelo-datos.md` (esquema 17), `docs/desarrollo.md` (claves `sumup.*` en `local.properties`, solo debug), `docs/funciones.md`, `docs/planificacion.md` (entrega 2 en curso).

- [ ] **Step 1:** Escribir los cambios con los textos exactos de la interfaz.
- [ ] **Step 2: Run** la batería completa (no debe cambiar nada). Expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Commit** `Documentación: cobro con tarjeta integrado (entrega 2)`.

---

### Task 7: Pruebas en el bar (las hace el controlador)

Spec §8.2, en la tablet de pruebas con la app de pruebas compilada con las claves `sumup.*` y el Virtual Solo abierto en un navegador. Cobrar imprime el ticket y el cierre imprime el Z: avisar antes. La prueba 4 necesita cortar la wifi de la tablet: lo hace el usuario cuando se le pida (no se cambian ajustes por adb). La prueba 8 (release encima en la tablet real) va con el resto del cierre de la entrega, con confirmación.
