# Fase 4, entrega 1: turno y arqueo — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** abrir la caja con un fondo, apuntar movimientos, cerrar cada jornada con recuento ciego, descuadre explicado e informe Z inalterable, e imprimir X y Z.

**Architecture:** dominio puro en `domain/caja/` (jornada, arqueo, resumen); un puerto `TurnosRepository` con su adaptador Room (esquema 9); casos de uso en `application/caja/` que el cobro y el cajón consultan dentro de su transacción; maquetación de X y Z en `domain/impresion/`; en la tablet, un botón **Caja** en la Sala, una pestaña **Caja** en Gestión y **Cierres** en Tickets. Lo esperado se calcula siempre de ventas y movimientos; al cerrar se guarda una foto fija.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Hilt/KSP, Room/SQLCipher (esquema 8 → 9), JUnit 4, Robolectric, Turbine donde ya se use.

**Spec:** `docs/superpowers/specs/2026-11-05-fase4-caja-1-turno-arqueo-design.md`

## Global Constraints

- Todo el texto visible, los comentarios y los mensajes de commit, en español con tildes; ficheros en UTF-8 con LF.
- Esquema de Room de `version = 8` a `version = 9`, con `MIGRACION_8_9` probada en `MigracionTest`; nunca `fallbackToDestructiveMigration`. Exportar `app/schemas/.../9.json`.
- Sin dependencias nuevas.
- Dinero siempre en `Cents` (Long de céntimos), nunca `Double`. Formato con `Cents.format()`.
- Un turno por jornada; fondo fijo; arqueo ciego; propinas fuera de la caja.
- Lo esperado = fondo + ventas en efectivo del turno + entradas − salidas. Descuadre = contado − esperado.
- Cerrar caja, informe X y salidas de dinero piden el PIN del encargado (`AutorizarEncargado`). Abrir caja y entradas, no. Abrir el cajón sin cobro sigue pidiendo PIN.
- Sin turno abierto de la jornada actual no se cobra ni se abre el cajón; mesas, comandas, precuenta y comanderas funcionan igual.
- Hora de inicio de jornada por defecto `06:00`, zona `Europe/Madrid` (`RelojDelSistema.ZONA_BAR`).
- Turno cerrado, recuento y Z son inalterables: ninguna función los modifica tras cerrar.
- El cierre se guarda en una sola transacción.
- Z correlativo `Z-0001`, `Z-0002`…
- Motivos (listas fijas): entradas «Cambio», «Reposición de fondo», «Otro»; salidas «Pago a proveedor», «Retirada a caja fuerte», «Otro»; descuadre «Cambio mal dado», «Venta sin cobrar», «Entrada o salida sin apuntar», «Error al contar», «Otro». «Otro» exige nota.
- Denominaciones del recuento: 50000, 20000, 10000, 5000, 2000, 1000, 500, 200, 100, 50, 20, 10, 5, 2, 1 céntimos.
- Todo lo de la caja va al Registro.
- Las comanderas no cambian.
- Sin IP real, MAC, SSID, número de serie ni huella real en código, documentos o commits.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest --tests '<patrón>'`. Antes de cada commit, `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest`, en primer plano y nunca dos Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- No leer `keystore.properties` ni credenciales. Los subagentes no usan `adb`.

## Contexto del código (comprobado)

Rutas bajo `app/src/main/java/es/laterraza/tpv/` (`P/`) y `app/src/test/java/es/laterraza/tpv/` (`T/`).

- Cobro: `P/application/cuenta/Cobrar.kt`, `class CobrarEnEfectivo @Inject constructor(tx, cuentas, ventas, emisores, trabajos, impresoras, ajustes, reloj, ids, actor)`, `invoke(cuentaId, version, entregado): Cobro`, todo dentro de `tx.ejecutar`; encola `CAJON` y `TICKET`. `Venta` (`P/domain/venta/Venta.kt`) no tiene turno; `P/data/repo/Mapeos.kt:231-232` pone `shiftId = null`.
- Turnos: `P/data/db/CashShiftEntity.kt` (`cash_shifts`: id, opened_ts, closed_ts, initial_cents, cash_sales_cents, card_sales_cents, qr_sales_cents, cash_in_cents, cash_out_cents, counted_cents, discrepancy_cents, notes) y `CashShiftDao` en `P/data/db/Daos.kt:116-150` (`observeOpen`, `openShift` transaccional). `SaleDao.salesOfShift(shiftId, completedOrder)`. Nada más los usa.
- Migraciones: `P/data/db/Migraciones.kt` (`val MIGRACION_7_8 = object : Migration(7, 8) {...}`), registro en `PosDatabase.kt:136` (`.addMigrations(...)`), `version = 8` en la línea 82. Prueba: `T/data/MigracionTest.kt` con `MigrationTestHelper` (`createDatabase(nombre, 8)` y `runMigrationsAndValidate(nombre, 9, true, MIGRACION_8_9)`). Base en memoria: `T/data/BaseDePrueba.kt`.
- Ajustes: `AjustesRepository` (`observar`, `valor`, `guardar`) y `object Ajuste` en `P/application/Puertos.kt:234-248`. Patrón de cambio con Registro: `CambiarPermisoAgotado` y `CambiarCierreGestion` en `P/application/gestion/Calendario.kt:85-127`.
- Registro: `AuditLog.registrar`, `nuevoEvento(ids, ts, actor, tipo, entidad, entidadId, datos, motivo)` en `P/application/gestion/Auditar.kt:8`, `object TipoEvento` y `object TipoEntidad` en `Puertos.kt`. Textos en `P/ui/core/gestion/RegistroViewModel.kt` (`queEs`, `linea`, `nombreDeAjuste`).
- PIN: `AutorizarEncargado(pin, por)` en `P/application/gestion/Pin.kt:107` devuelve `SesionEncargado.ENCARGADO_ID`; errores `ErrorCuenta.PinIncorrecto/PinBloqueado/PinSinCrear` (`P/domain/cuenta/ErrorCuenta.kt`). `e.esDelPin()` existe en `ui/core` (localizarlo antes de reutilizar).
- Cajón: `P/application/impresion/AbrirCajon.kt` (`invoke(pin): String`), llamado desde `SalaViewModel.abrirCajon` (`P/ui/core/sala/SalaViewModel.kt:106`) y `SalaPantalla` (líneas 98-103, 160-171).
- Impresión: `enum TipoTrabajo` y `TrabajoImpresion.deCaja(...)` y `ruta(...)` en `P/domain/impresion/Trabajo.kt`; `ColaImpresion.documento(...)` (`P/application/impresion/ColaImpresion.kt:380`); maquetación en `P/domain/impresion/Ticket.kt` (`Documento`, `Bloque`, `fila`, `cortar`), impresora de caja con `impresoraDeCaja(impresoras, ajustes)` (`P/application/impresion/Caja.kt`); patrón de reimpresión en `P/application/impresion/Reimprimir.kt`.
- Tickets: `TicketsViewModel` (`enum Filtro { DIA, SIN_IMPRIMIR }`) y `TicketsPantalla` en `P/ui/core/tickets/`.
- Gestión: `enum class Pestana` y `when (pestana)` en `P/ui/core/gestion/GestionPantalla.kt:38,96-106`; `CasosGestion` en `GestionViewModel.kt:75`; ejemplo de pestaña de ajustes `PermisosPantalla.kt`; cableado en `MainActivity.kt:276-283,333`; casos de la tablet en `P/ui/core/CasosCore.kt`.
- Actor: en la tablet siempre `Actor(ENCARGADO_ID, "core")` (`P/di/ClockModule.kt:27`).
- Reloj: `Clock.ahora()`, `Clock.inicioDelDia(ts)`; `RelojDelSistema.ZONA_BAR`.
- Pruebas: `T/application/Fakes.kt` (fakes en memoria) y `class Escenario` (línea 541) con los casos ya montados; `esperaError<T> {}` en `T/Errores.kt`; ViewModels con `ReglaMain()`; Compose con `ReglaActividadCompose()` y `createComposeRule()`.

## Estructura de ficheros

| Fichero | Responsabilidad |
|---|---|
| `domain/caja/Caja.kt` (nuevo) | Turno, movimientos, motivos, recuento, `jornadaDe`, `arqueo` |
| `domain/caja/ResumenCaja.kt` (nuevo) | `ResumenCaja` (contenido del X y del Z) y `resumir(...)` |
| `domain/impresion/Cierre.kt` (nuevo) | `maquetaResumen(...)` para X y Z |
| `application/caja/PuertosCaja.kt` (nuevo) | `TurnosRepository` |
| `application/caja/CasosCaja.kt` (nuevo) | Abrir, movimiento, X, cerrar, consultar, reimprimir, exigir turno |
| `data/repo/RoomTurnosRepository.kt` (nuevo) | Adaptador Room |
| `data/db/CajaEntities.kt` (nuevo) | `cash_movements`, `cash_counts`, `z_reports` |
| `ui/core/caja/` (nuevo) | Diálogo Caja, abrir, movimiento, cierre, y su ViewModel |
| `ui/core/gestion/CajaGestionPantalla.kt` (nuevo) | Pestaña Caja de Gestión |

---

### Task 1: Dominio de la caja

**Files:**
- Create: `P/domain/caja/Caja.kt`, `P/domain/caja/ResumenCaja.kt`
- Test: `T/domain/caja/CajaTest.kt`, `T/domain/caja/ResumenCajaTest.kt`

**Interfaces:**
- Produces:
  - `const val HORA_INICIO_JORNADA_POR_DEFECTO = "06:00"`
  - `fun jornadaDe(ts: Long, horaInicio: LocalTime, zona: ZoneId): LocalDate`
  - `fun leerHora(texto: String?): LocalTime` (por defecto 06:00 si es nulo o no válido)
  - `enum class TipoMovimiento { ENTRADA, SALIDA }`
  - `enum class MotivoMovimiento(val tipo: TipoMovimiento, val texto: String, val pideNota: Boolean)` con `CAMBIO, REPOSICION_FONDO, OTRA_ENTRADA, PAGO_PROVEEDOR, RETIRADA_CAJA_FUERTE, OTRA_SALIDA`
  - `enum class MotivoDescuadre(val texto: String, val pideNota: Boolean)` con `CAMBIO_MAL_DADO, VENTA_SIN_COBRAR, MOVIMIENTO_SIN_APUNTAR, ERROR_AL_CONTAR, OTRO`
  - `val DENOMINACIONES: List<Long>` (las 15 de las restricciones, en céntimos)
  - `data class Recuento(val porDenominacion: Map<Long, Int>?, val total: Cents)` con `companion fun dePiezas(m: Map<Long, Int>): Recuento` y `fun deTotal(c: Cents): Recuento`
  - `data class Turno(val id: String, val jornada: LocalDate, val abiertoTs: Long, val abiertoPor: String, val fondo: Cents, val fondoEsperado: Cents?, val motivoFondo: String?, val cerrado: Cierre?)`
  - `data class Movimiento(val id: String, val turnoId: String, val ts: Long, val motivo: MotivoMovimiento, val importe: Cents, val nota: String?, val porId: String)`
  - `data class Arqueo(val fondo: Cents, val ventasEfectivo: Cents, val entradas: Cents, val salidas: Cents) { val esperado: Cents; fun descuadre(contado: Cents): Cents; fun retirada(contado: Cents, fondoFijo: Cents): Cents }`
  - `data class Cierre(val ts: Long, val porId: String, val recuento: Recuento, val esperado: Cents, val descuadre: Cents, val motivo: MotivoDescuadre?, val nota: String?, val numeroZ: Int)`
  - `class ErrorCaja` sellada: `CajaCerrada`, `CajaDeOtraJornada(val jornada: LocalDate)`, `YaAbierta`, `MotivoNecesario`, `NotaNecesaria`, `ImporteNoValido`
  - `fun numeroZ(n: Int): String` → `"Z-0001"`

- [ ] **Step 1: Pruebas que fallan** (`CajaTest`):

```kotlin
private val madrid = ZoneId.of("Europe/Madrid")
private fun ts(fecha: String, hora: String) = LocalDateTime.parse("${fecha}T$hora").atZone(madrid).toInstant().toEpochMilli()

@Test fun `la madrugada cuenta en el día anterior`() =
    assertEquals(LocalDate.parse("2026-11-04"), jornadaDe(ts("2026-11-05", "02:00"), LocalTime.of(6, 0), madrid))
@Test fun `desde la hora de inicio es el mismo día`() =
    assertEquals(LocalDate.parse("2026-11-05"), jornadaDe(ts("2026-11-05", "06:00"), LocalTime.of(6, 0), madrid))
@Test fun `el cambio de hora de octubre no mueve la jornada`() =
    assertEquals(LocalDate.parse("2026-10-24"), jornadaDe(ts("2026-10-25", "02:30"), LocalTime.of(6, 0), madrid))
@Test fun `hora mal escrita usa las 6`() = assertEquals(LocalTime.of(6, 0), leerHora("25:99"))
@Test fun `esperado suma fondo ventas y entradas y resta salidas`() {
    val a = Arqueo(Cents(15000), Cents(32050), Cents(2000), Cents(5000))
    assertEquals(Cents(44050), a.esperado)
    assertEquals(Cents(-550), a.descuadre(Cents(43500)))
    assertEquals(Cents(0), a.descuadre(Cents(44050)))
}
@Test fun `retirada deja el fondo fijo`() = assertEquals(Cents(29400), Arqueo(Cents(15000), Cents(29400), Cents(0), Cents(0)).retirada(Cents(44400), Cents(15000)))
@Test fun `retirada nunca negativa`() = assertEquals(Cents(0), Arqueo(Cents(15000), Cents(0), Cents(0), Cents(0)).retirada(Cents(10000), Cents(15000)))
@Test fun `recuento por piezas suma`() = assertEquals(Cents(7385), Recuento.dePiezas(mapOf(5000L to 1, 2000L to 1, 200L to 1, 100L to 1, 50L to 1, 20L to 1, 10L to 1, 5L to 1)).total)
@Test fun `recuento rechaza denominaciones raras`() { assertThrows(IllegalArgumentException::class.java) { Recuento.dePiezas(mapOf(300L to 1)) } }
@Test fun `recuento rechaza piezas negativas`() { assertThrows(IllegalArgumentException::class.java) { Recuento.dePiezas(mapOf(100L to -1)) } }
@Test fun `numero de Z con cuatro cifras`() = assertEquals("Z-0007", numeroZ(7))
@Test fun `los motivos otros piden nota`() {
    assertTrue(MotivoMovimiento.OTRA_ENTRADA.pideNota); assertTrue(MotivoDescuadre.OTRO.pideNota); assertFalse(MotivoMovimiento.CAMBIO.pideNota)
}
```

- [ ] **Step 2: Comprobar que fallan.** `./gradlew :app:testDebugUnitTest --tests '*CajaTest'`.

- [ ] **Step 3: Implementar `Caja.kt`.**

```kotlin
package es.laterraza.tpv.domain.caja

const val HORA_INICIO_JORNADA_POR_DEFECTO = "06:00"

/** La jornada de negocio: antes de [horaInicio], cuenta como el día anterior (spec §4.1). */
fun jornadaDe(ts: Long, horaInicio: LocalTime, zona: ZoneId): LocalDate {
    val local = Instant.ofEpochMilli(ts).atZone(zona).toLocalDateTime()
    return if (local.toLocalTime() < horaInicio) local.toLocalDate().minusDays(1) else local.toLocalDate()
}

fun leerHora(texto: String?): LocalTime =
    runCatching { LocalTime.parse(texto ?: HORA_INICIO_JORNADA_POR_DEFECTO) }.getOrDefault(LocalTime.of(6, 0))

val DENOMINACIONES: List<Long> = listOf(50000, 20000, 10000, 5000, 2000, 1000, 500, 200, 100, 50, 20, 10, 5, 2, 1)

data class Recuento(val porDenominacion: Map<Long, Int>?, val total: Cents) {
    companion object {
        fun dePiezas(m: Map<Long, Int>): Recuento {
            require(m.keys.all { it in DENOMINACIONES }) { "Denominación no válida" }
            require(m.values.all { it >= 0 }) { "Cantidad negativa" }
            return Recuento(m.filterValues { it > 0 }, Cents(m.entries.sumOf { it.key * it.value }))
        }
        fun deTotal(c: Cents): Recuento { require(c.value >= 0); return Recuento(null, c) }
    }
}

data class Arqueo(val fondo: Cents, val ventasEfectivo: Cents, val entradas: Cents, val salidas: Cents) {
    val esperado: Cents get() = fondo + ventasEfectivo + entradas - salidas
    fun descuadre(contado: Cents): Cents = contado - esperado
    fun retirada(contado: Cents, fondoFijo: Cents): Cents = Cents(maxOf(0L, (contado - fondoFijo).value))
}

fun numeroZ(n: Int): String = "Z-%04d".format(n)
```

Los `enum` con los textos exactos de las restricciones, las `data class` y `ErrorCaja` (sellada, `: Exception(mensaje)`), con estos mensajes:
`CajaCerrada` «La caja está cerrada: ábrela para cobrar»; `CajaDeOtraJornada` «Hay una caja sin cerrar del día %d: ciérrala antes» (día del mes de `jornada`); `YaAbierta` «La caja ya está abierta»; `MotivoNecesario` «Elige un motivo»; `NotaNecesaria` «Escribe una nota»; `ImporteNoValido` «Escribe un importe mayor que cero».

- [ ] **Step 4: `ResumenCaja.kt` y su prueba.**

```kotlin
data class LineaResumen(val nombre: String, val tickets: Int, val importe: Cents)

data class ResumenCaja(
    val jornada: LocalDate, val abiertoTs: Long, val abiertoPor: String, val hastaTs: Long,
    val numeroTickets: Int, val primerTicket: String?, val ultimoTicket: String?, val total: Cents,
    val iva: List<Triple<Int, Cents, Cents>>,                 // tipo %, base, cuota
    val porPago: List<LineaResumen>, val porFamilia: List<LineaResumen>, val porZona: List<LineaResumen>,
    val invitaciones: Pair<Int, Cents>, val anulaciones: Pair<Int, Cents>,
    val aperturasCajon: List<Pair<Long, String>>,            // hora, motivo
    val movimientos: List<Movimiento>, val arqueo: Arqueo,
)
```

`fun resumir(turno: Turno, ventas: List<Venta>, movimientos: List<Movimiento>, aperturasCajon: List<Pair<Long, String>>, familiaDe: (productoId: String) -> String, zonaDe: (cuentaId: String) -> String, hastaTs: Long): ResumenCaja`. Solo cuenta ventas en efectivo para `ventasEfectivo`; el IVA sale de las líneas de la venta igual que `maquetaTicket`; invitaciones y anulaciones de las líneas de `Venta` (mirar cómo `Venta` marca una línea invitada o anulada antes de escribir). Pruebas en `ResumenCajaTest`: dos ventas, una invitación, una anulación, una entrada y una salida dan los totales esperados; ventas vacías dan ceros y tickets nulos.

- [ ] **Step 5: Comprobar que pasan** y suite entera. **Step 6: Commit** «Caja: jornada, arqueo y resumen en el dominio».

---

### Task 2: Datos de la caja (esquema 9)

**Files:**
- Create: `P/data/db/CajaEntities.kt`, `P/data/repo/RoomTurnosRepository.kt`, `P/application/caja/PuertosCaja.kt`
- Modify: `P/data/db/CashShiftEntity.kt`, `P/data/db/Daos.kt` (`CashShiftDao`), `P/data/db/PosDatabase.kt`, `P/data/db/Migraciones.kt`, `P/domain/venta/Venta.kt`, `P/data/repo/Mapeos.kt:231-232`, `P/di/RepositoryModule.kt`, `P/application/Puertos.kt` (`Ajuste`, `TipoEvento`, `TipoEntidad`)
- Test: `T/data/MigracionTest.kt`, `T/data/RoomTurnosRepositoryTest.kt`, `T/application/Fakes.kt` (`FakeTurnos`)

**Interfaces:**
- Consumes: Task 1.
- Produces:

```kotlin
interface TurnosRepository {
    fun observarAbierto(): Flow<Turno?>
    suspend fun abierto(): Turno?
    /** false si ya hay uno abierto. */
    suspend fun abrir(turno: Turno): Boolean
    suspend fun registrarMovimiento(m: Movimiento)
    suspend fun movimientos(turnoId: String): List<Movimiento>
    /** Guarda cierre, recuento y Z; falla si el turno ya está cerrado. Se llama dentro de una transacción. */
    suspend fun cerrar(turnoId: String, cierre: Cierre, resumenJson: String)
    suspend fun siguienteNumeroZ(): Int
    suspend fun turno(id: String): Turno?
    fun observarCerrados(limite: Int = 100): Flow<List<Turno>>
    suspend fun resumenGuardado(turnoId: String): String?
}
```

`Venta` gana `val turnoId: String? = null`; `aEntidad()` escribe `shiftId = turnoId` y la lectura lo devuelve. `SaleRepository` gana `suspend fun ventasDelTurno(turnoId: String): List<Venta>` (usa `salesOfShift(turnoId, <estado completado que ya usa el repositorio>)`).

`object Ajuste`: `FONDO_FIJO_CENTS = "cash_float_cents"`, `INICIO_JORNADA = "business_day_start"`. `TipoEvento`: `CAJA_ABIERTA = "SHIFT_OPENED"`, `MOVIMIENTO_CAJA = "CASH_MOVEMENT"`, `INFORME_X = "X_REPORT"`, `CAJA_CERRADA = "SHIFT_CLOSED"`, `CIERRE_REIMPRESO = "Z_REPRINTED"`. `TipoEntidad.TURNO = "cash_shift"`.

- [ ] **Step 1: Migración que falla.** En `MigracionTest`: `de la 8 a la 9 añade la caja y no toca las ventas`. Crear base 8 con una fila en `sales` (`shift_id` NULL) y una en `cash_shifts`; `runMigrationsAndValidate(nombre, 9, true, MIGRACION_8_9)`; comprobar que la venta sigue, que `cash_shifts` tiene las columnas nuevas con valores por defecto, que existen `cash_movements`, `cash_counts` y `z_reports`, y que `settings` tiene `business_day_start = '06:00'`.

- [ ] **Step 2: Entidades y migración.** Columnas nuevas en `cash_shifts` (con `ALTER TABLE ... ADD COLUMN`): `business_date TEXT NOT NULL DEFAULT ''`, `opened_by TEXT NOT NULL DEFAULT ''`, `closed_by TEXT`, `expected_float_cents INTEGER`, `float_reason TEXT`, `expected_cents INTEGER`, `discrepancy_reason TEXT`, `discrepancy_note TEXT`, `z_number INTEGER`. Índice único `index_cash_shifts_z_number` sobre `z_number`. Tablas nuevas:
  - `cash_movements(id TEXT PK, shift_id TEXT NOT NULL REFERENCES cash_shifts(id), ts INTEGER NOT NULL, kind TEXT NOT NULL, reason TEXT NOT NULL, amount_cents INTEGER NOT NULL, note TEXT, by_id TEXT NOT NULL)`, índice `shift_id`.
  - `cash_counts(shift_id TEXT NOT NULL REFERENCES cash_shifts(id), denomination_cents INTEGER NOT NULL, quantity INTEGER NOT NULL, PRIMARY KEY(shift_id, denomination_cents))`.
  - `z_reports(shift_id TEXT PK REFERENCES cash_shifts(id), number INTEGER NOT NULL, created_ts INTEGER NOT NULL, content_json TEXT NOT NULL)`, índice único `number`.
  - `INSERT OR IGNORE INTO settings VALUES ('business_day_start', '06:00')`.
  Las sentencias `CREATE` se copian del `createSql` de `9.json` tras compilar una vez (como dice el patrón de `MIGRACION_7_8`). Subir `version = 9` y añadir `MIGRACION_8_9` a `.addMigrations`.

- [ ] **Step 3: DAO y repositorio.** En `CashShiftDao`: `movements(shiftId)`, `insertMovement`, `insertCounts`, `insertZ`, `maxZ(): Int?`, `observeClosed(limit)`, `byId`, y `@Transaction closeShift(...)` que actualiza el turno solo si `closed_ts IS NULL` (devuelve filas afectadas; si 0, lanza `IllegalStateException("El turno ya está cerrado")`). `RoomTurnosRepository` mapea a dominio. `FakeTurnos` en `Fakes.kt` con el mismo contrato; se añade al `Escenario`.

- [ ] **Step 4: Pruebas de repositorio** (`RoomTurnosRepositoryTest` con `baseEnMemoria()`): abrir dos veces da `false` la segunda; movimientos por turno; cerrar guarda recuento, Z y foto; cerrar dos veces falla; `siguienteNumeroZ` empieza en 1 y crece; una venta registrada con `turnoId` sale en `ventasDelTurno`.

- [ ] **Step 5: Suite entera.** **Step 6: Commit** «Caja: esquema 9 con turnos, movimientos, recuento y Z».

---

### Task 3: Casos de uso de la caja

**Files:**
- Create: `P/application/caja/CasosCaja.kt`
- Modify: `P/application/cuenta/Cobrar.kt`, `P/application/impresion/AbrirCajon.kt`, `P/application/gestion/Calendario.kt` (cambios de ajustes), `T/application/Fakes.kt` (`Escenario`)
- Test: `T/application/caja/CasosCajaTest.kt`, `T/application/cuenta/CobroImpresionTest.kt`, `T/application/impresion/AbrirCajonTest.kt`

**Interfaces:**
- Consumes: Task 1 y 2; `AutorizarEncargado`, `AuditLog`, `nuevoEvento`, `PrintJobRepository`, `impresoraDeCaja`.
- Produces (todas `@Inject constructor`, `suspend operator fun invoke`):
  - `ExigirTurno(turnos, ajustes, reloj, zona)`: `suspend fun invoke(): Turno` — lanza `ErrorCaja.CajaCerrada` sin turno y `CajaDeOtraJornada` si su jornada no es la de `reloj.ahora()`.
  - `EstadoCaja` = `data class EstadoCaja(val turno: Turno?, val deOtraJornada: Boolean, val fondoFijo: Cents?)` y `ObservarCaja`: `operator fun invoke(): Flow<EstadoCaja>`.
  - `AbrirTurno(tx, turnos, ajustes, auditoria, reloj, zona, ids, actor)`: `invoke(contado: Cents, motivo: String?): Turno`. Fondo fijo de `Ajuste.FONDO_FIJO_CENTS`; si existe y `contado != fijo`, exige motivo no vacío. Guarda `fondoEsperado` = fijo. Evento `CAJA_ABIERTA` con `fondo`, `esperado`, `motivo`. Lanza `YaAbierta` si ya hay uno (de cualquier jornada).
  - `RegistrarMovimiento(tx, turnos, exigir, autorizar, trabajos, impresoras, ajustes, auditoria, reloj, ids, actor)`: `invoke(motivo: MotivoMovimiento, importe: Cents, nota: String?, pin: String?): Movimiento`. Importe > 0; nota si `pideNota`; salida exige `pin` y `autorizar(pin)`; guarda, evento `MOVIMIENTO_CAJA` (`tipo`, `motivo`, `importe`, `autorizadoPor`) y encola `CAJON` con `origenId = movimiento.id` si la caja tiene cajón.
  - `PedirInformeX(autorizar, exigir, trabajos, impresoras, ajustes, auditoria, reloj, ids, actor)`: `invoke(pin: String)`. Encola `TipoTrabajo.INFORME_X` con `origenId = turno.id`; evento `INFORME_X`.
  - `PrepararCierre(turnos, ventas, cuentas, exigirAbierto...)`: `invoke(): PreparacionCierre` con `cuentasAbiertas: List<String>` (nombres de mesas o barras abiertas) y `arqueo: Arqueo`. **No** se muestra `arqueo.esperado` hasta confirmar el recuento (lo decide la pantalla).
  - `CerrarTurno(tx, turnos, ventas, autorizar, trabajos, impresoras, ajustes, auditoria, catalogo, cuentas, reloj, zona, ids, actor)`: `invoke(pin: String, recuento: Recuento, motivo: MotivoDescuadre?, nota: String?): Turno`. Autoriza fuera de la transacción (como `AbrirCajon`); dentro de `tx.ejecutar`: calcula arqueo y descuadre, exige motivo si descuadre ≠ 0 y nota si `pideNota`, obtiene `siguienteNumeroZ()`, construye `resumir(...)`, lo serializa a JSON (`kotlinx.serialization`, ya en el proyecto) y llama a `turnos.cerrar(...)`; evento `CAJA_CERRADA`; encola `TipoTrabajo.CIERRE` con `origenId = turno.id`. Cierra un turno abierto aunque sea de otra jornada: es el modo de desbloquear (spec §6). Su `jornada` no cambia.
  - `ReimprimirCierre(trabajos, impresoras, ajustes, auditoria, turnos, reloj, ids, actor)`: `invoke(turnoId: String): Boolean`, como `Reimprimir`, evento `CIERRE_REIMPRESO`.
  - `CambiarAjustesCaja(tx, ajustes, sesion, auditoria, reloj, ids)`: `fondoFijo(c: Cents)` y `inicioJornada(h: LocalTime)`, con `exigirEncargado` y `AJUSTE_CAMBIADO`, como `CambiarCierreGestion`.
- Cambios en lo existente:
  - `CobrarEnEfectivo`: recibe `exigir: ExigirTurno`; al empezar `tx.ejecutar` llama `val turno = exigir()` y pone `turnoId = turno.id` en la `Venta`.
  - `AbrirCajon`: recibe `exigir: ExigirTurno`; llama a `exigir()` antes de pedir el PIN, y el evento `CAJON_ABIERTO` lleva `turnoId` en `datos`. Recibe además `motivo: String` y lo guarda en el evento.

- [ ] **Step 1: Pruebas que fallan** (`CasosCajaTest`, con `Escenario`, `FakeReloj` en un martes a las 10:00 de Madrid):

```kotlin
@Test fun `cobrar sin caja abierta lanza CajaCerrada`()
@Test fun `cobrar con caja de ayer lanza CajaDeOtraJornada y no crea venta`()
@Test fun `abrir con el fondo fijo no pide motivo`()
@Test fun `abrir con otro fondo exige motivo y lo guarda`()
@Test fun `no se abren dos cajas`()
@Test fun `la venta cobrada queda en el turno`()
@Test fun `una entrada no pide PIN y abre el cajón`()
@Test fun `una salida sin PIN o con PIN malo no se guarda`()
@Test fun `motivo Otro sin nota se rechaza`()
@Test fun `cerrar sin descuadre no pide motivo y numera el Z`()
@Test fun `cerrar con descuadre exige motivo`()
@Test fun `cerrar dos veces falla`()
@Test fun `cerrar la caja de ayer desbloquea el cobro de hoy`()
@Test fun `el resumen del Z cuenta solo ventas del turno`()
@Test fun `cada acción deja su evento en el Registro`()
@Test fun `abrir el cajón sin caja abierta lanza CajaCerrada antes de pedir el PIN`()
```

Actualizar `CobroImpresionTest` y `AbrirCajonTest`: abren turno antes (ayudante `suspend fun Escenario.abrirCaja()` en `Fakes.kt`).

- [ ] **Step 2: Comprobar que fallan.** **Step 3: Implementar.** **Step 4: Suite entera** (arreglar las pruebas que ahora cobran sin turno abriéndolo con `abrirCaja()`). **Step 5: Commit** «Caja: abrir, movimientos, informe X y cierre».

---

### Task 4: Imprimir X y Z

**Files:**
- Create: `P/domain/impresion/Cierre.kt`
- Modify: `P/domain/impresion/Trabajo.kt` (`TipoTrabajo`, `ruta`), `P/application/impresion/ColaImpresion.kt` (`documento`)
- Test: `T/domain/impresion/CierreTest.kt`, `T/application/impresion/ColaImpresionTest.kt` (si existe; si no, el que pruebe `documento`)

**Interfaces:**
- Consumes: `ResumenCaja`, `Cierre`, `Turno` (Task 1), `TurnosRepository.resumenGuardado` (Task 2).
- Produces: `TipoTrabajo.INFORME_X` y `TipoTrabajo.CIERRE` (por la impresora de caja, como `TICKET`); `fun maquetaResumen(r: ResumenCaja, cierre: Cierre?, emisor: Emisor?, zona: ZoneId, columnas: Int, copia: Boolean = false): Documento`.

- [ ] **Step 1: Pruebas de maquetación** (`CierreTest`, 48 y 33 columnas): título «INFORME X» sin bloque de arqueo, o «CIERRE Z-0003» con arqueo; jornada en `dd/MM/yyyy`; apertura y cierre con hora y quién; total, número de tickets, primero y último; IVA en tres columnas; secciones «Por forma de pago», «Por familia», «Por zona», «Invitaciones», «Anulaciones», «Cajón sin cobro», «Entradas y salidas»; arqueo con fondo, esperado, contado, «Sobran»/«Faltan» y motivo; ninguna línea más larga que `columnas`; «COPIA» si `copia`.
- [ ] **Step 2: Implementar** con `fila`, `cortar` y los bloques de `Documento`, siguiendo el estilo de `maquetaTicket`. En `ColaImpresion.documento`: `CIERRE` lee `turnos.resumenGuardado(t.origenId)`, lo deserializa y maqueta; `INFORME_X` construye el resumen en ese momento con `resumir(...)` sobre el turno `t.origenId` (sin cierre). Inyectar en `ColaImpresion` lo necesario (`TurnosRepository`, `SaleRepository`, catálogo) siguiendo cómo recibe hoy `ventas`.
- [ ] **Step 3: Suite entera. Step 4: Commit** «Impresión: informe X y cierre Z».

---

### Task 5: Caja en la Sala, cobro y cajón

**Files:**
- Create: `P/ui/core/caja/CajaViewModel.kt`, `P/ui/core/caja/CajaDialogos.kt`
- Modify: `P/ui/core/sala/SalaPantalla.kt` (barra superior, diálogo del cajón con motivo), `P/ui/core/sala/SalaViewModel.kt`, `P/ui/core/cobro/CobroViewModel.kt`, `P/ui/core/cobro/CobroPantalla.kt`, `P/ui/core/CasosCore.kt`, `P/ui/core/MainActivity.kt`
- Test: `T/ui/core/caja/CajaViewModelTest.kt`, `T/ui/core/caja/CajaDialogosTest.kt`, `T/ui/core/cobro/CobroViewModelTest.kt`

**Interfaces:**
- Consumes: Task 3.
- Produces: `class CajaViewModel(casos: CasosCore)` con `estado: StateFlow<EstadoCaja>`, `abrir(contado: Cents, motivo: String?)`, `movimiento(motivo, importe, nota, pin)`, `informeX(pin)`, y errores de PIN como `SalaViewModel`. El cierre es Task 6.

- [ ] **Step 1: Pruebas** de ViewModel y de pantalla (Compose): el botón **Caja** de la Sala abre un diálogo con el estado («Caja cerrada» o «Abierta desde las 09:12 · Jornada del 05/11») y las acciones **Abrir caja**, **Movimiento de caja**, **Informe X**, **Cerrar caja** (las tres últimas solo con caja abierta; con caja de otra jornada solo **Cerrar caja**, con el aviso de §6). **Abrir caja**: «Comprueba que hay 150,00 € de cambio» con **Es correcto** y **No coincide** (campo de importe con `leerImporte` y motivo obligatorio); sin fondo fijo, solo el campo. **Movimiento de caja**: **Entrada**/**Salida**, importe, motivos de la lista, nota si «Otro», PIN si salida. En **Cobro**: al cobrar sin caja, el diálogo de abrir caja y, al abrirla, se reintenta el cobro; con caja de otra jornada, el aviso con el texto de `ErrorCaja.CajaDeOtraJornada`. En la Sala, **Abrir cajón** pide además un motivo y con caja cerrada ofrece abrirla.
- [ ] **Step 2: Implementar.** **Step 3: Suite entera. Step 4: Commit** «Caja: abrir, movimientos e informe X desde la Sala».

---

### Task 6: Cerrar la caja

**Files:**
- Create: `P/ui/core/caja/CierreCaja.kt` (pantalla o diálogo a pantalla completa, por pasos)
- Modify: `P/ui/core/caja/CajaViewModel.kt`, `P/ui/core/MainActivity.kt` si hace falta un `Destino`
- Test: `T/ui/core/caja/CierreCajaTest.kt`, `T/ui/core/caja/CajaViewModelTest.kt`

**Interfaces:**
- Consumes: `PrepararCierre`, `CerrarTurno` (Task 3).
- Produces: `CajaViewModel.prepararCierre()`, `contar(recuento: Recuento)`, `cerrar(pin, motivo, nota)` y un `pasoCierre: StateFlow<PasoCierre>` con `CuentasAbiertas(nombres)`, `Recuento`, `Resultado(arqueo, contado, retirada, fondoFijo)`, `Hecho(numeroZ)`.

- [ ] **Step 1: Pruebas.** Con cuentas abiertas, se enumeran y **Cerrar igualmente** sigue. Recuento: una fila por denominación con su cantidad y el total al pie, o **Escribir el total**; **en ningún momento antes de confirmar el recuento aparece el importe esperado** (prueba que busca su texto y no lo encuentra). Resultado: esperado, contado, «Sobran 5,50 €» o «Faltan 5,50 €», motivos obligatorios si hay descuadre y nota si «Otro»; «Retira 294,00 € y deja el fondo de 150,00 €», o el aviso si no llega. **Cerrar caja** pide el PIN; con PIN malo no se cierra y se puede reintentar; al cerrar, «Caja cerrada · Z-0001» y se imprime. **Volver** antes de confirmar no guarda nada.
- [ ] **Step 2: Implementar. Step 3: Suite entera. Step 4: Commit** «Caja: cierre con recuento ciego, descuadre y Z».

---

### Task 7: Gestión › Caja, Tickets › Cierres y Registro

**Files:**
- Create: `P/ui/core/gestion/CajaGestionPantalla.kt`, `P/ui/core/tickets/CierresLista.kt`
- Modify: `P/ui/core/gestion/GestionPantalla.kt` (`Pestana.CAJA("Caja")` después de `PERMISOS`, rama del `when`), `GestionViewModel.kt` (`CasosGestion`), `RegistroViewModel.kt` (`queEs`, `linea`, `nombreDeAjuste`), `P/ui/core/tickets/TicketsViewModel.kt` (`Filtro.CIERRES`), `TicketsPantalla.kt`, `MainActivity.kt`
- Test: `T/ui/core/gestion/CajaGestionTest.kt`, `T/ui/core/gestion/RegistroViewModelTest.kt`, `T/ui/core/tickets/TicketsViewModelTest.kt`

**Interfaces:**
- Consumes: `CambiarAjustesCaja`, `ReimprimirCierre`, `TurnosRepository.observarCerrados` (Tasks 2-3).

- [ ] **Step 1: Pruebas.** Gestión › Caja: «Fondo fijo» con importe y **Guardar**, «Hora de inicio de jornada» (`HH:mm`, por defecto 06:00) con **Guardar**; importes y horas no válidos dan error en el campo; cada cambio deja `AJUSTE_CAMBIADO` con antes y después. Registro: textos «Caja abierta», «Movimiento de caja», «Informe X», «Caja cerrada», «Cierre reimpreso», y los ajustes «Fondo fijo» e «Inicio de jornada»; el cierre muestra el Z y el descuadre. Tickets: tercera pestaña **Cierres** con una fila por Z (número, jornada, total, descuadre) y **Reimprimir**; al tocar una fila se ve su resumen.
- [ ] **Step 2: Implementar. Step 3: Suite entera. Step 4: Commit** «Gestión y Tickets: ajustes de caja y cierres».

---

### Task 8: Documentación

**Files:** `docs/modelo-datos.md`, `docs/runbook.md`, `docs/funciones.md`.

- [ ] **Step 1:** `modelo-datos.md`: esquema 9, columnas de `cash_shifts` y las tres tablas nuevas, `sales.shift_id` ya en uso.
- [ ] **Step 2:** `runbook.md`: «Abrir la caja», «Movimientos de caja», «Cerrar la caja» (recuento ciego, descuadre, retirada, Z), «Caja sin cerrar de otro día», «Reimprimir un cierre»; actualizar «Los descuadres de caja no cuadran».
- [ ] **Step 3:** `funciones.md`: turno y arqueo.
- [ ] **Step 4: Commit** «Documentación: turno y arqueo».

---

### Task 9: Pruebas en el bar (controlador)

No la hace un subagente: necesita `adb` y al usuario.

- [ ] **Step 1:** avisar antes: estas pruebas **imprimen y abren el cajón**. Caja de pruebas (debug).
- [ ] **Step 2:** las seis pruebas de la spec §9.2, con evidencias en `PRIVATE/evidencias/`.
- [ ] **Step 3:** comprobar la migración 8 → 9 con una copia de los datos de pruebas (instalar encima la debug nueva sobre la anterior y ver que los tickets siguen).
- [ ] **Step 4:** `docs/planificacion.md`: entrega 1 de la fase 4 hecha. Commit «Planificación: fase 4, entrega 1 hecha».
