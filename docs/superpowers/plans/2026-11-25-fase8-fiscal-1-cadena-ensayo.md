# Fase 8, entrega 1: dudas aclaradas y cadena de huellas de ensayo — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que cada ticket emitido genere, en la misma operación y sin poder bloquear el cobro, su registro de alta con la huella oficial del RRSIF encadenada a la anterior («cadena de ensayo», sin QR, sin envío, sin firma), con una pantalla en Gestión para comprobarla, y la documentación legal al día con una consulta al asesor.

**Architecture:** El cálculo (cadena `nombre=valor&…`, formatos y SHA-256) y la comprobación son funciones puras del dominio, probadas con los ejemplos oficiales de la AEAT. El registro se engancha en el único punto que escribe la venta (`RoomSaleRepository.registrar`), dentro de su transacción, aislado para que un fallo no deshaga la venta; se guarda en la tabla `fiscal_records`, que existe desde la fase 0, sin cambiar el esquema. Dos casos de uso (consultar y comprobar) alimentan una pestaña de Gestión.

**Tech Stack:** Kotlin, Room/SQLCipher (esquema 17, sin cambios), Hilt, Compose M3, `java.security.MessageDigest`, JUnit/Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-25-fase8-fiscal-1-cadena-ensayo-design.md`

## Global Constraints

- Esquema sin cambios: sigue en `version = 17`. Sin dependencias nuevas (tampoco de pruebas).
- Especificación de la huella de la AEAT, versión 0.1.2: SHA-256 sobre la cadena UTF-8 `IDEmisorFactura=…&NumSerieFactura=…&FechaExpedicionFactura=…&TipoFactura=…&CuotaTotal=…&ImporteTotal=…&Huella=…&FechaHoraHusoGenRegistro=…`, valores sin espacios en los extremos, salida hexadecimal en **mayúsculas** de 64 caracteres; el primer registro lleva `Huella=` vacío.
- Valores del registro: `IDEmisorFactura` = NIF del emisor de la venta (vacío si no hay); `NumSerieFactura` = `Venta.ticket` (p. ej. `T-000010`); `FechaExpedicionFactura` = fecha de la venta en `dd-MM-yyyy`, zona `Europe/Madrid`; `TipoFactura` = `F2`; `CuotaTotal` = `Venta.cuota`; `ImporteTotal` = `Venta.total`, ambos con punto decimal y dos decimales (`1.50`, `0.14`, `0.00`); `FechaHoraHusoGenRegistro` = momento de generar el registro, `yyyy-MM-dd'T'HH:mm:ssXXX` en `Europe/Madrid` (`2026-11-25T03:02:10+01:00`).
- Tabla `fiscal_records`: `invoice_id` = id de la venta; `huella` = la propia; `prev_huella` = la del anterior; `payload_json` = los ocho valores exactos en JSON; `qr_payload` = `""`; `signature` = `""`; `sent_at` = null; `aeat_status` = `"rehearsal"` (nuevo `AeatStatus.REHEARSAL`). `sales.fiscal_record_id` no se toca. El orden de la cadena es el `rowid`.
- La cadena **nunca bloquea un cobro**: cualquier fallo al calcular o escribir el registro deja la venta cerrada, sin registro, y se registra en el log.
- El ticket impreso no cambia.
- Textos exactos: pestaña «Fiscal», título «Cadena fiscal (ensayo)», explicación «Es un ensayo: no se envía a la AEAT ni sale en el ticket.», «Aún no hay registros», «Registros: N», «Primero: <ticket> · Último: <ticket> (<dd/MM/yyyy HH:mm>)», botón «Comprobar la cadena», «La cadena está bien: N registros» (con 1: «La cadena está bien: 1 registro»), «La cadena se rompe en el ticket <ticket>: <motivo>» con motivos «la huella no cuadra», «no enlaza con el anterior», «falta el NIF del emisor», y «Ventas sin registro: N»; evento del Registro «Cadena fiscal comprobada».
- Solo el encargado ve la pestaña y comprueba la cadena (`exigirEncargado`).
- Fuentes oficiales en la documentación, sin datos del titular (NIF, nombre, dirección).
- Textos y comentarios en español con tildes. Ficheros con LF.
- Pruebas: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.12"; ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug` (PowerShell). Nunca dos Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (mensaje en fichero, `git commit -F`). Sin amend, reset, push, force push ni `git clean -x`. No tocar `wip/agp9-android-studio`.
- Prohibido usar adb, llamar a servicios de la AEAT, leer `PRIVATE/`, `keystore.properties` o `local.properties`, y descargar binarios.

## Review Focus

1. Cambio de hora: una venta del último domingo de octubre o marzo lleva el huso correcto (`+02:00` antes del cambio, `+01:00` después) y una venta a las 00:30 lleva la fecha de ese día en Madrid, no la de UTC (tarea 1).
2. Ticket de 0 € (solo invitaciones): genera registro con `CuotaTotal=0.00` e `ImporteTotal=0.00` (tarea 1).
3. NIF con espacios o en minúsculas en los datos del bar: se escribe recortado y tal cual lo guarda la venta; uno vacío da `IDEmisorFactura=` y la comprobación avisa «falta el NIF del emisor» (tareas 1 y 3).
4. Fallo al escribir el registro (por ejemplo, el mismo `invoice_id` dos veces): la venta queda guardada y la comprobación cuenta una venta sin registro (tarea 2).
5. Ventas anteriores a esta entrega: no cuentan como «sin registro»; solo las posteriores al primer registro (tarea 2).

---

### Task 1: Huella, formatos y comprobación (dominio puro)

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/fiscal/RegistroAlta.kt`
- Create: `app/src/main/java/es/laterraza/tpv/domain/fiscal/ComprobacionCadena.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/fiscal/RegistroAltaTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/fiscal/ComprobacionCadenaTest.kt`

**Interfaces:**
- Consumes: `Venta` (`ticket`, `cuota`, `total`, `ts`), `Cents`.
- Produces:
  - `data class RegistroAlta(val idEmisor: String, val numSerie: String, val fechaExpedicion: String, val tipoFactura: String, val cuotaTotal: String, val importeTotal: String, val huellaAnterior: String, val fechaHoraGeneracion: String)` (los ocho valores ya formateados).
  - `fun RegistroAlta.cadena(): String` y `fun RegistroAlta.huella(): String`.
  - `val ZONA_FISCAL: ZoneId = ZoneId.of("Europe/Madrid")`, `const val TIPO_FACTURA_SIMPLIFICADA = "F2"`.
  - `fun fechaExpedicion(ts: Long, zona: ZoneId = ZONA_FISCAL): String`, `fun fechaHoraGeneracion(ts: Long, zona: ZoneId = ZONA_FISCAL): String`, `fun importeFiscal(c: Cents): String`.
  - `fun registroAltaDe(venta: Venta, nif: String?, huellaAnterior: String, generadoTs: Long): RegistroAlta`.
  - `data class RegistroEncadenado(val ticket: String, val registro: RegistroAlta, val huellaGuardada: String)` (en el orden de la cadena).
  - `sealed interface ResultadoCadena { data object Vacia; data class Bien(val registros: Int, val ventasSinRegistro: Int); data class Rota(val ticket: String, val motivo: MotivoRotura, val ventasSinRegistro: Int) }`, `enum class MotivoRotura { HUELLA_NO_CUADRA, NO_ENLAZA, SIN_NIF }`.
  - `fun comprobarCadena(registros: List<RegistroEncadenado>, ventasSinRegistro: Int): ResultadoCadena` — el primer fallo en orden: el primero debe tener `huellaAnterior` vacía y cada uno la `huellaGuardada` del anterior (`NO_ENLAZA`); la huella recalculada debe ser igual a la guardada (`HUELLA_NO_CUADRA`); el NIF no puede estar vacío (`SIN_NIF`).

- [ ] **Step 1: Pruebas que fallan** (`RegistroAltaTest`, `ComprobacionCadenaTest`):
  - `ejemplo 1 de la AEAT`: `RegistroAlta("89890001K", "12345678/G33", "01-01-2024", "F1", "12.35", "123.45", "", "2024-01-01T19:20:30+01:00").huella()` = `"3C464DAF61ACB827C65FDA19F352A4E3BDC2C640E9E9FC4CC058073F38F12F60"` y su `cadena()` = `"IDEmisorFactura=89890001K&NumSerieFactura=12345678/G33&FechaExpedicionFactura=01-01-2024&TipoFactura=F1&CuotaTotal=12.35&ImporteTotal=123.45&Huella=&FechaHoraHusoGenRegistro=2024-01-01T19:20:30+01:00"`.
  - `ejemplo 2 de la AEAT`: `NumSerieFactura` `"12345679/G34"`, `huellaAnterior` = la del ejemplo 1, `"2024-01-01T19:20:35+01:00"` → `"F7B94CFD8924EDFF273501B01EE5153E4CE8F259766F88CF6ACB8935802A2B97"`.
  - `los valores se recortan`: con espacios en los extremos da la misma huella que sin ellos.
  - formatos: `importeFiscal(Cents.of(150))` = `"1.50"`, `Cents.ZERO` → `"0.00"`; `fechaExpedicion` y `fechaHoraGeneracion` en invierno (`+01:00`), en verano (`+02:00`), justo antes y después del cambio de hora de octubre, y una venta a las 00:30 de Madrid (23:30 UTC del día anterior) con la fecha de Madrid (Review Focus 1).
  - `registroAltaDe`: venta con tres líneas → `numSerie` = `venta.ticket`, `tipoFactura` `"F2"`, cuota y total de la venta; ticket de 0 € → `"0.00"` y `"0.00"` (Review Focus 2); NIF `"  12345678z "` → `"12345678z"` recortado; NIF null → `""` (Review Focus 3).
  - `comprobarCadena`: lista vacía → `Vacia`; tres bien encadenados → `Bien(3, 0)`; huella guardada cambiada en el segundo → `Rota(ticket del segundo, HUELLA_NO_CUADRA, …)`; el segundo con `huellaAnterior` distinta de la guardada del primero → `NO_ENLAZA`; el primero con `huellaAnterior` no vacía → `NO_ENLAZA`; NIF vacío → `SIN_NIF`; `ventasSinRegistro` se devuelve tal cual.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*RegistroAltaTest" --tests "*ComprobacionCadenaTest"` → FAIL (no compilan).
- [ ] **Step 3: Implementar.** `huella()` = SHA-256 de `cadena().toByteArray(UTF_8)` en hexadecimal mayúsculas; los formatos con `java.time` y `Locale.ROOT`.
- [ ] **Step 4:** mismo comando → PASS.
- [ ] **Step 5: Commit** («Fiscal: huella del registro de alta y comprobación de la cadena»).

---

### Task 2: Escribir el registro con cada venta y leer la cadena

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/States.kt` (`AeatStatus.REHEARSAL = AeatStatus("rehearsal")`)
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/Daos.kt` (consultas de `FiscalRecordDao` que falten: todos por `rowid` ascendente; ventas sin registro posteriores al primero)
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/FiscalRecordEntity.kt` (solo el comentario contradictorio: `huella` es la propia y `prev_huella` la del anterior)
- Modify: `app/src/main/java/es/laterraza/tpv/data/repo/RoomSaleRepository.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/repo/RoomCadenaFiscal.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/application/Puertos.kt` (puerto `CadenaFiscalRepository`) y el módulo de Hilt de repositorios
- Test: `app/src/test/java/es/laterraza/tpv/data/repo/CadenaFiscalRoomTest.kt`

**Interfaces:**
- Consumes: Task 1 (`registroAltaDe`, `RegistroAlta`, `huella()`, `RegistroEncadenado`); `EmisorRepository.emisor(id)` o el DAO de emisores para el NIF; el reloj inyectado para `generadoTs`.
- Produces:
  - `interface CadenaFiscalRepository { suspend fun registros(): List<RegistroEncadenado>; suspend fun ventasSinRegistro(): Int; suspend fun resumen(): ResumenCadena }` con `data class ResumenCadena(val registros: Int, val primerTicket: String?, val ultimoTicket: String?, val ultimoTs: Long?)`.
  - En `RoomSaleRepository.registrar`, después de `recordSaleWithOutbox` y en la misma transacción: lee el último registro, recalcula su huella (si no cuadra, `Log.w` y sigue), calcula el nuevo con `registroAltaDe` y lo inserta. Todo dentro de un `try` que **no** relanza (salvo `CancellationException`): un fallo deja la venta guardada y se registra en el log.
  - `ventasSinRegistro()` = ventas con `ts` mayor o igual que el `ts` de la venta del primer registro que no tienen registro (`invoice_id`).

- [ ] **Step 1: Pruebas que fallan** (`CadenaFiscalRoomTest`, Room en memoria con Robolectric, como las pruebas de Room que ya hay):
  - registrar tres ventas → tres registros en orden, el primero con `prev_huella` vacía y cada uno con la huella del anterior, estado `"rehearsal"`, `qr_payload` y `signature` vacíos, `invoice_id` = id de la venta, y `comprobarCadena(registros(), ventasSinRegistro())` = `Bien(3, 0)`.
  - `payload_json` contiene los ocho valores con los que se recalcula la misma huella.
  - fallo al escribir: un registro ya existente con el `invoice_id` de la siguiente venta (o un fallo inyectado en la escritura) → `registrar` no lanza, la venta está guardada y `ventasSinRegistro()` = 1 (Review Focus 4).
  - ventas anteriores al primer registro (guardadas directamente con el DAO antes de la primera venta con cadena) → no cuentan en `ventasSinRegistro()` (Review Focus 5).
  - venta sin emisor → registro con `IDEmisorFactura` vacío y la comprobación devuelve `SIN_NIF`.
  - `resumen()`: número, primer y último ticket y `ts` del último.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*CadenaFiscalRoomTest"` → FAIL.
- [ ] **Step 3: Implementar.** Para que un fallo de escritura no deshaga la venta, el registro se calcula antes de escribirlo y la escritura va aislada (por ejemplo, en un `SAVEPOINT` propio o capturando el error de la sentencia, de forma que la transacción de la venta siga válida); la prueba de fallo lo demuestra.
- [ ] **Step 4:** mismo comando y la batería completa → PASS. Las pruebas de cobro existentes siguen pasando (el ticket no cambia).
- [ ] **Step 5: Commit** («Fiscal: registro de alta encadenado con cada venta (ensayo)»).

---

### Task 3: Consultar y comprobar la cadena en Gestión

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/application/fiscal/CadenaFiscal.kt` (`ConsultarCadenaFiscal`, `ComprobarCadenaFiscal`)
- Modify: el enum `TipoEvento` y la lista de textos del Registro (`ui/core/gestion/RegistroViewModel.kt`) con `CADENA_FISCAL_COMPROBADA` → «Cadena fiscal comprobada»
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/FiscalPantalla.kt` y `FiscalViewModel.kt`
- Modify: la pantalla de Gestión (pestaña «Fiscal», solo encargado) y `CasosGestion`
- Test: `app/src/test/java/es/laterraza/tpv/application/fiscal/CadenaFiscalTest.kt`, `app/src/test/java/es/laterraza/tpv/ui/core/gestion/FiscalPantallaTest.kt`

**Interfaces:**
- Consumes: Task 1 (`comprobarCadena`, `ResultadoCadena`, `MotivoRotura`), Task 2 (`CadenaFiscalRepository`, `ResumenCadena`); `exigirEncargado`, `AuditLog`.
- Produces: `ConsultarCadenaFiscal.invoke(): ResumenCadena`; `ComprobarCadenaFiscal.invoke(): ResultadoCadena` (exige encargado y deja `CADENA_FISCAL_COMPROBADA` con el resultado en los datos del evento).

- [ ] **Step 1: Pruebas que fallan:**
  - `ComprobarCadenaFiscal`: devuelve el resultado de `comprobarCadena` y deja un evento; sin encargado lanza el error de permiso y no deja evento.
  - Pantalla (textos exactos de Global Constraints): sin registros → «Aún no hay registros» y el botón; con registros → «Registros: 3» y «Primero: T-000001 · Último: T-000003 (…)»; comprobar bien → «La cadena está bien: 3 registros» (y «1 registro» con uno); rota → «La cadena se rompe en el ticket T-000002: la huella no cuadra» (y los otros dos motivos); con ventas sin registro → «Ventas sin registro: 1»; la explicación fija siempre visible; la pestaña no aparece para quien no es encargado.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*CadenaFiscalTest" --tests "*FiscalPantallaTest"` → FAIL.
- [ ] **Step 3: Implementar** siguiendo el estilo de las pestañas de Gestión existentes.
- [ ] **Step 4:** batería completa → PASS.
- [ ] **Step 5: Commit** («Fiscal: pestaña de Gestión para comprobar la cadena de ensayo»).

---

### Task 4: Documentación

**Files:**
- Modify: `docs/legal.md`
- Create: `docs/fiscal/consulta-asesor.md`
- Modify: `docs/planificacion.md`, `docs/funciones.md`, `docs/runbook.md`

- [ ] **Step 1:** `legal.md` según §5.4 de la spec: fechas con el RDL 15/2025; preguntas 3 y 5 resueltas con su fuente; modalidades, permanencia de VERI*FACTU y declaración responsable con fuentes; corregir «fase 7» (es la 8) y la frase sobre datos de tarjeta (la app no guarda ninguno: solo el número de operación y, en el cobro integrado, la referencia del proveedor); enlazar la consulta al asesor y la especificación de la huella.
- [ ] **Step 2:** `docs/fiscal/consulta-asesor.md` con las preguntas abiertas de §5.4 de la spec, sin datos del titular.
- [ ] **Step 3:** planificación (fila de la fase 8: «En curso», con su estado y la entrega 1 en curso con enlaces a la spec y al plan), funciones (pestaña Fiscal) y runbook (qué es la cadena de ensayo y cómo comprobarla).
- [ ] **Step 4:** `python -I tools/check_enlaces.py` → 0 rotos.
- [ ] **Step 5: Commit** («Documentación: fiscal, dudas aclaradas y cadena de ensayo»).

---

### Task 5: Pruebas en el bar (las hace el controlador)

No es para un subagente. Con permiso del titular:
1. Parar la caja real, instalar la app de pruebas y hacer unos cobros (avisar antes: imprimen el ticket y Enviar imprime la comanda).
2. Gestión › Fiscal: comprobar la cadena («La cadena está bien: N registros») y que el ticket impreso no ha cambiado.
3. PR, squash, release encima en la tablet real (cerrando antes la app de pruebas) y, tras el primer servicio, comprobar la cadena allí.
