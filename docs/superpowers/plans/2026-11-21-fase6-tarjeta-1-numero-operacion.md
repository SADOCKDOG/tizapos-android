# Fase 6, entrega 1: número de operación en «Tarjeta (manual)» — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Guardar el número de operación del recibo del datáfono en cada cobro con «Tarjeta (manual)» (o marcarlo «Sin recibo») y enseñar, al cerrar caja, los cobros con tarjeta del turno para cuadrarlos con el cierre del datáfono.

**Architecture:** Tabla nueva `card_op_refs`, solo inserciones, con una fila por apunte de número (o «sin recibo») de una venta o de un pago de fiado; la venta y el pago no cambian. Los casos de uso de cobro y saldar insertan la fila en su transacción; un caso de uso nuevo completa los «Sin recibo»; el cierre añade un paso «Cobros con tarjeta» antes del recuento, y el Z y el X cuentan los que quedan sin número.

**Tech Stack:** Kotlin, Compose M3, Hilt, Room/SQLCipher (esquema 15 → 16), JUnit y Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-21-fase6-tarjeta-1-numero-operacion-design.md`

## Global Constraints

- Esquema de la versión 15 a la 16 con `MIGRACION_15_16`, que no borra nada; `SinBorradosTest` no admite borrados nuevos.
- Número de operación: **solo dígitos, de 1 a 20**, sin espacios (se quitan los espacios; cualquier otro carácter lo invalida).
- Textos exactos (spec §3 y §4): «Nº de operación del recibo», «Sin recibo», «Cobrar», «Cancelar», «Pagado con tarjeta · Op. <n>», «Op. <n>», «Cobros con tarjeta del turno», «<N> cobros · <total>», «Añadir nº», «Seguir al recuento», «Volver», «Sin nº de operación: <N>».
- La venta y el movimiento de fiado **no cambian** nunca; un número ya puesto no se cambia.
- Sin dependencias nuevas. Textos en español con tildes. Ficheros LF.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`. Nunca dos Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`; sin amend, reset, force push ni push. Los subagentes no usan adb.

## Review Focus

1. Cobro «Sin recibo» seguido de «Añadir nº» dos veces (doble toque o dos tablets) → solo vale el primero; el segundo falla con un error claro. Test en la tarea 2.
2. Número con espacios («12 34 56») → se guarda «123456»; con guion o letra → inválido. Test en la tarea 1.
3. Cobro con tarjeta manual anterior a la versión 16 (sin fila) en el turno abierto → sale como «Sin recibo» en la lista y cuenta en «Sin nº de operación». Test en la tarea 2.
4. Cancelar en el campo del número → no se cobra y la cuenta sigue abierta. Test en la tarea 3.
5. Turno con fiados pagados con tarjeta y sin ventas con tarjeta → el paso del cierre sale con esos pagos. Test en la tarea 2 (consulta) y 3 (paso).

---

## Ficheros

| Fichero | Qué hace |
|---|---|
| `domain/venta/NumeroOperacion.kt` (nuevo) | Validación y normalización del número; `OrigenCobroTarjeta`; `ReferenciaOperacion` |
| `application/cuenta/NumerosOperacion.kt` (nuevo) | Puerto `NumerosOperacionRepository`, `CobrosConTarjeta` (consulta del turno) y `AnadirNumeroOperacion` |
| `data/db/NumeroOperacionEntities.kt`, `data/repo/RoomNumerosOperacionRepository.kt` (nuevos) | Tabla `card_op_refs`, DAO y repositorio |
| `data/db/Migraciones.kt`, `data/db/PosDatabase.kt`, `app/schemas/.../16.json` | Esquema 16 |
| `application/cuenta/Cobrar.kt`, `application/cuenta/Clientes.kt` | Cobro y saldar con número |
| `domain/impresion/Ticket.kt`, `domain/impresion/Justificante.kt`, `domain/impresion/Cierre.kt`, `domain/caja/ResumenCaja.kt`, `application/caja/CasosCaja.kt`, `application/impresion/ColaImpresion.kt` | Papel y resumen |
| `application/Puertos.kt` | Evento nuevo |
| `ui/core/cobro/*`, `ui/core/cuenta/DialogoSaldar.kt` y su ViewModel, `ui/core/caja/*`, `ui/core/ticket/*`, `ui/core/gestion/RegistroViewModel.kt` | Pantallas |

---

### Task 1: Dominio y datos (esquema 16)

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/venta/NumeroOperacion.kt`, `app/src/main/java/es/laterraza/tpv/data/db/NumeroOperacionEntities.kt`, `app/src/main/java/es/laterraza/tpv/data/repo/RoomNumerosOperacionRepository.kt`, el puerto en `app/src/main/java/es/laterraza/tpv/application/cuenta/NumerosOperacion.kt`
- Modify: `data/db/Migraciones.kt` (`MIGRACION_15_16`), `data/db/PosDatabase.kt` (versión 16, entidad, DAO, `addMigrations`), el módulo Hilt que enlaza repositorios, `app/schemas/…/16.json` (lo genera KSP)
- Test: `app/src/test/java/es/laterraza/tpv/domain/venta/NumeroOperacionTest.kt`, `app/src/test/java/es/laterraza/tpv/data/MigracionTest.kt`, `app/src/test/java/es/laterraza/tpv/data/SinBorradosTest.kt`, un `RoomNumerosOperacionTest.kt` junto a las demás pruebas de repositorios Room

**Interfaces:**
- Produces:
  ```kotlin
  // domain/venta/NumeroOperacion.kt
  enum class OrigenCobroTarjeta { SALE, FIADO_PAYMENT }   // se guarda por nombre en `origin`
  /** «12 34 56» → "123456"; null si queda vacío, pasa de 20 o tiene algo que no sea dígito. */
  fun normalizarNumeroOperacion(texto: String): String?
  data class ReferenciaOperacion(
      val id: String, val origen: OrigenCobroTarjeta, val origenId: String,
      val numero: String?, val ts: Long, val empleadoId: String,
  )
  /** El número vigente: el de la última fila (por ts) con número; null = «Sin recibo». */
  fun numeroVigente(refs: List<ReferenciaOperacion>): String?

  // application/cuenta/NumerosOperacion.kt
  interface NumerosOperacionRepository {
      suspend fun insertar(r: ReferenciaOperacion)
      suspend fun de(origen: OrigenCobroTarjeta, origenId: String): List<ReferenciaOperacion>
      suspend fun deVarios(origen: OrigenCobroTarjeta, ids: Collection<String>): Map<String, List<ReferenciaOperacion>>
  }
  ```
- Tabla `card_op_refs`: `id` TEXT PK, `origin` TEXT NOT NULL, `origin_id` TEXT NOT NULL, `op_ref` TEXT (nulo = sin recibo), `ts` INTEGER NOT NULL, `employee_id` TEXT NOT NULL; índice en (`origin`, `origin_id`). Sin claves foráneas, como `sold_out`. El DAO solo tiene `INSERT` y consultas.

- [ ] **Step 1: Tests que fallan.**
  - `NumeroOperacionTest`: `normalizarNumeroOperacion("123456") == "123456"`; `("12 34 56") == "123456"`; `(" 7 ") == "7"`; `("12-34") == null`; `("12a") == null`; `("") == null`; `("   ") == null`; 20 dígitos → el mismo; 21 dígitos → null. `numeroVigente`: lista vacía → null; una fila nula → null; nula y luego "123" → "123"; dos con número → la de ts mayor.
  - `MigracionTest`: 15 → 16 crea `card_op_refs` con sus columnas y el índice, y conserva los datos de `sales`; la cadena desde la 9 hasta la 16 valida contra el esquema.
  - `SinBorradosTest`: sin borrados nuevos (debe seguir pasando con la tabla nueva).
  - `RoomNumerosOperacionTest`: insertar dos filas de un origen y una de otro; `de` devuelve las dos ordenadas por ts; `deVarios` agrupa por id.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests "*NumeroOperacion*" --tests "*MigracionTest*" --tests "*SinBorradosTest*"`. Expected: FAIL (no compila).
- [ ] **Step 3: Implement** el dominio, la entidad y el DAO, `MIGRACION_15_16`, la versión 16, el repositorio y su enlace en Hilt; deja que KSP genere `16.json`.
- [ ] **Step 4: Run** la batería completa. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `Tarjeta manual: tabla de números de operación (esquema 16)`.

---

### Task 2: Casos de uso, papel y resumen

**Files:**
- Modify: `application/cuenta/Cobrar.kt` (`CobrarConTarjetaManual`, línea ~110), `application/cuenta/Clientes.kt` (`SaldarCliente`, línea ~401), `application/cuenta/NumerosOperacion.kt` (casos nuevos), `application/Puertos.kt` (evento), `domain/impresion/Ticket.kt` (`maquetaTicket`), `domain/impresion/Justificante.kt` (`DatosJustificante`, `maquetaJustificante`), `domain/caja/ResumenCaja.kt`, `domain/impresion/Cierre.kt`, `application/caja/CasosCaja.kt` (llamada a `resumir`, línea ~295), `application/impresion/ColaImpresion.kt` (línea ~407)
- Test: `CobrarConTarjetaManualTest.kt`, `SaldarClienteTest.kt`, `TicketTest.kt`, `JustificanteTest.kt`, `CierreTest.kt`, `CobrosFiadoEnCajaTest.kt` (o uno nuevo `CobrosConTarjetaTest.kt` en `application/cuenta`), `CobroImpresionTest.kt`

**Interfaces:**
- Consumes: tarea 1.
- Produces:
  ```kotlin
  // Cobrar.kt — número ya normalizado o null para «Sin recibo»; uno no válido → ErrorCuenta.TransicionInvalida("Número de operación no válido")
  suspend operator fun invoke(cuentaId: String, version: Long, numeroOperacion: String?, pin: String? = null): Venta
  // Clientes.kt — SaldarCliente: numeroOperacion solo con TARJETA_MANUAL (con efectivo debe ser null)
  suspend operator fun invoke(clienteId: String, importe: Cents, forma: MetodoPago, entregado: Cents?, numeroOperacion: String? = null, pin: String? = null): Long

  // NumerosOperacion.kt
  data class CobroConTarjeta(val origen: OrigenCobroTarjeta, val origenId: String, val ts: Long, val etiqueta: String, val importe: Cents, val numero: String?)
      // etiqueta: el ticket («T-000123») o «Fiado <nombre del cliente>»
  data class CobrosDelTurno(val cobros: List<CobroConTarjeta>) {
      val numero: Int; val total: Cents; val sinNumero: Int   // derivados
  }
  class CobrosConTarjeta @Inject constructor(...) {
      /** Ventas y pagos de fiado con TARJETA_MANUAL del turno abierto, con su número vigente; los «Sin recibo» primero, después por hora. */
      suspend operator fun invoke(): CobrosDelTurno
      suspend fun deTurno(turnoId: String): CobrosDelTurno
  }
  class AnadirNumeroOperacion @Inject constructor(...) {
      /** Permiso COBRAR del que opera, sin PIN; si ya hay número → ErrorCuenta.TransicionInvalida("Ese cobro ya tiene número de operación"). Una transacción, con su evento. */
      suspend operator fun invoke(origen: OrigenCobroTarjeta, origenId: String, numero: String)
  }
  // ResumenCaja: nuevo campo `val sinNumeroOperacion: Int = 0`
  // maquetaTicket(venta, emisor, zona, columnas, copia = false, numeroOperacion: String? = null)
  // DatosJustificante: nuevo campo `val numeroOperacion: String? = null`
  // TipoEvento.NUMERO_OPERACION_ANADIDO = "NUMERO_OPERACION_ANADIDO"
  ```

Reglas:
- Cobro y saldar con tarjeta manual insertan **siempre** una fila (con número o con `numero = null`) en la misma transacción que la venta o el movimiento. El evento (`COBRO_TARJETA_MANUAL` y `PAGO_FIADO` con `metodo = TARJETA_MANUAL`) lleva `"numeroOperacion" to n` o `"sinRecibo" to "true"`.
- `AnadirNumeroOperacion`: exige que el origen sea una venta o un pago de fiado con TARJETA_MANUAL; normaliza el número (inválido → error); comprueba dentro de la transacción que no hay ya número; inserta la fila; evento `NUMERO_OPERACION_ANADIDO` con `TipoEntidad.VENTA` (id de la venta) o `TipoEntidad.CLIENTE` (id del cliente, con `"movimientoId"`), y `"numeroOperacion"`. El permiso es `Permiso.COBRAR` del que opera, sin PIN (si no lo tiene, `ErrorCuenta.SinPermiso`).
- Un cobro con tarjeta manual sin ninguna fila (anterior a la versión 16) cuenta como «Sin recibo».
- `resumir` recibe `sinNumeroOperacion: Int = 0` y lo pone en el `ResumenCaja`; `CasosCaja` lo calcula con `CobrosConTarjeta.deTurno(turno.id).sinNumero`. El X y el Z imprimen «Sin nº de operación: N» debajo de las formas de pago si N > 0, y nada si es 0 (los Z guardados antes se reimprimen igual).
- Ticket: «Pagado con tarjeta · Op. <n>» con número; «Pagado con tarjeta» sin él. `ColaImpresion` busca el número vigente de la venta al maquetar (original y copia).
- Justificante: «Op. <n>» en la línea de la forma de pago si `numeroOperacion != null`; se congela al saldar.

- [ ] **Step 1: Tests que fallan.**
  - `CobrarConTarjetaManualTest`: con "482913" → una fila con ese número y el evento con `numeroOperacion`; con null → una fila con número nulo y `sinRecibo = "true"`; si el cobro falla (cuenta con versión vieja) → ninguna fila.
  - `SaldarClienteTest`: tarjeta manual con número → fila `FIADO_PAYMENT` con el id del movimiento y el justificante con `numeroOperacion`; efectivo con número → error.
  - `CobrosConTarjetaTest`: turno con dos ventas manuales (una con número, otra sin), una en efectivo y un fiado con tarjeta sin número → 3 cobros, total correcto, `sinNumero == 2`, los dos sin número primero; una venta manual sin fila → sale como sin número; ventas de otro turno no salen.
  - `AnadirNumeroOperacionTest` (mismo fichero o aparte): completa un «Sin recibo» → `numeroVigente` es el nuevo y hay evento; segunda vez → error «Ese cobro ya tiene número de operación»; número «12a» → error; sin permiso `COBRAR` → `SinPermiso`; origen en efectivo → error.
  - `TicketTest`: tarjeta manual con número → línea «Pagado con tarjeta · Op. 482913»; sin número → «Pagado con tarjeta».
  - `JustificanteTest`: con número → «Op. 482913»; datos antiguos sin el campo se leen con `numeroOperacion = null`.
  - `CierreTest`: Z con `sinNumeroOperacion = 2` → línea «Sin nº de operación: 2»; con 0 → no sale; un `ResumenCaja` serializado sin el campo se lee con 0.
- [ ] **Step 2: Run** los tests anteriores. Expected: FAIL.
- [ ] **Step 3: Implement** lo anterior; adapta los llamadores de `CobrarConTarjetaManual` y `SaldarCliente` que compilen con el parámetro nuevo (la pantalla se completa en la tarea 3).
- [ ] **Step 4: Run** la batería completa. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `Tarjeta manual: número de operación al cobrar, al saldar y en el cierre`.

---

### Task 3: Pantallas

**Files:**
- Modify: `ui/core/cobro/CobroViewModel.kt`, `ui/core/cobro/CobroPantalla.kt`, `ui/core/cuenta/DialogoSaldar.kt` y `SaldarViewModel.kt`, `ui/core/caja/CajaViewModel.kt` (`PasoCierre`, línea ~43, y el paso a `Recuento`, líneas ~101 y ~107), su pantalla del cierre, `ui/core/ticket/TicketViewModel.kt` y `TicketPantalla.kt`, `ui/core/gestion/RegistroViewModel.kt`, `ui/core/MainActivity.kt` si hace falta cablear casos
- Test: `CobroPantallaTest.kt`, `CobroViewModelTest.kt`, `SaldarViewModelTest.kt`, `CajaViewModelTest.kt`, `CierreCajaTest.kt`, `TicketViewModelTest.kt`

**Interfaces:**
- Consumes: tarea 2 (`CobrarConTarjetaManual`, `SaldarCliente`, `CobrosConTarjeta`, `AnadirNumeroOperacion`, `maquetaTicket(..., numeroOperacion)`, `NumerosOperacionRepository`).
- Produces: `PasoCierre.Tarjeta(val cobros: CobrosDelTurno, val puedeAnadir: Boolean)`.

Comportamiento (spec §3 y §4):
- **Campo del número** (cobro de la cuenta y saldar fiado con «Tarjeta (manual)»): título «Tarjeta (manual) · <importe>», campo «Nº de operación del recibo» con teclado numérico, botones «Sin recibo», «Cancelar» y «Cobrar». «Cobrar» solo se activa si `normalizarNumeroOperacion` devuelve algo. El PIN del encargado, si hace falta, se pide como hoy, después.
- **Cierre:** al empezar o al pulsar «Cerrar igualmente», si `CobrosConTarjeta().cobros` no está vacío se va a `PasoCierre.Tarjeta`; si está vacío, a `Recuento` como hoy. El paso enseña «Cobros con tarjeta del turno», «<N> cobros · <total>», la sección «Sin recibo (<n>)» con «Añadir nº» por fila (solo si `puedeAnadir`, que es tener `Permiso.COBRAR` quien opera) y «Con número» con «Op. <n>». «Añadir nº» abre el mismo campo; al guardar se recalcula la lista. «Seguir al recuento» pasa a `Recuento`; «Volver» vuelve a `CuentasAbiertas` o sale, como hoy. Desde `Recuento`, «Volver» regresa a `Tarjeta` si lo hubo.
- **Ticket en pantalla:** `TicketViewModel` carga el número vigente y lo pasa a `maquetaTicket`.
- **Registro:** textos de `NUMERO_OPERACION_ANADIDO` («Nº de operación añadido · T-000123 · Op. 482913» o «… · Fiado Lola · …») y el número o «sin recibo» en los de cobro con tarjeta manual y pago de fiado.

- [ ] **Step 1: Tests que fallan.**
  - `CobroPantallaTest`: «Tarjeta (manual)» enseña el campo y «Cobrar» desactivado; con «482913» se activa y cobra con ese número; «Sin recibo» cobra con null; «Cancelar» no cobra y no cierra la cuenta.
  - `SaldarViewModelTest`: saldar con tarjeta manual pasa el número o null al caso de uso.
  - `CajaViewModelTest` / `CierreCajaTest`: con cobros con tarjeta → paso `Tarjeta` antes de `Recuento`, con «3 cobros · 50,50 €» y el «Sin recibo» primero; sin cobros con tarjeta → directo a `Recuento`; «Añadir nº» llama al caso de uso y la fila pasa a «Con número»; sin permiso, no hay «Añadir nº»; «Volver» desde `Recuento` regresa a `Tarjeta`; solo fiados con tarjeta → el paso sale.
  - `TicketViewModelTest`: venta con número vigente → el ticket en pantalla lleva «Op. …».
- [ ] **Step 2: Run** los tests. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** la batería completa. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `Tarjeta manual: número de operación en el cobro y paso del cierre`.

---

### Task 4: Documentación

**Files:** `docs/runbook.md`, `docs/modelo-datos.md`, `docs/funciones.md`, `docs/planificacion.md`

- [ ] **Step 1:** `runbook.md`: cobrar con «Tarjeta (manual)» y el número (o «Sin recibo»); el paso «Cobros con tarjeta» del cierre, cómo compararlo con el cierre del datáfono y qué hacer si no cuadra (buscar el «Sin recibo», completar); la línea del Z.
- [ ] **Step 2:** `modelo-datos.md`: esquema 16, `card_op_refs` y sus reglas (solo inserciones, número vigente, sin recibo). `funciones.md`: la función nueva.
- [ ] **Step 3:** `planificacion.md`: la fase 6 en tres entregas (spec §0), la 1 en curso con enlaces a la spec y a este plan; la fila de la fase 6 en la tabla, «En curso».
- [ ] **Step 4: Commit** `Documentación: número de operación en tarjeta manual`.

---

### Task 5: Pruebas en el bar (las hace el controlador)

Con la caja de pruebas en la tablet (parar antes la caja real con `am force-stop`). Cobrar imprime el ticket y el cierre imprime el Z: avisar antes. Spec §7.2: cobrar con número (ticket con «Op.»); cobrar con «Sin recibo»; saldar un fiado con número; cerrar caja (3 cobros con su total, «Sin recibo» primero, completarlo); Z sin la línea; repetir dejando uno sin número y ver la línea; instalar encima de una base con esquema 15.
