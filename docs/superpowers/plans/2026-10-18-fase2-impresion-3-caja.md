# Fase 2 impresión, entrega 3 («Caja»): plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Imprimir en la impresora de caja el ticket del cobro (con apertura del cajón), la precuenta, la reimpresión con «COPIA» y la apertura manual del cajón con PIN.

**Architecture:** Los documentos de ticket y precuenta pasan de `ui/core/ticket/Maqueta.kt` (líneas de texto) a `domain/impresion/Ticket.kt` (un `Documento` de bloques); la pantalla los pinta con `Documento.lineas()`. Los casos de uso crean `TrabajoImpresion` en la cola persistente dentro de su misma transacción; `ColaImpresion` sabe generar TICKET, PRECUENTA y CAJON. La UI observa el estado del trabajo por su origen.

**Tech Stack:** Kotlin, Room/SQLCipher, Hilt (KSP), Jetpack Compose, corrutinas, JUnit 4 + Robolectric para Room.

**Spec:** `docs/superpowers/specs/2026-10-16-fase2-impresion-design.md` (§5.1, §6.2, §6.3, §7 y §8.2.2).

## Global Constraints

- Rama `feat/impresion-caja`, desde `main` (62a23f2). LF. Commits solo con aprobación del usuario; pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- `domain/` y `application/` no importan nada de Android.
- Textos de la UI en español, tal cual: «Precuenta enviada a la impresora», «Sin impresora configurada», «Sin impresora configurada: abre el cajón con la llave», «No se ha podido abrir el cajón: usa la llave», «Copia enviada a la impresora», «Imprimiendo…», «Impreso», «No se ha impreso», «Reimprimir», «Abrir cajón», «COPIA».
- Cobrar crea, en la misma tx que la venta, primero un CAJON y luego un TICKET. Ni los reintentos ni las reimpresiones abren el cajón otra vez.
- La COPIA lleva «COPIA» y el mismo número de ticket; no crea registro fiscal ni toca la serie.
- El cajón no se reintenta salvo con NO_CONECTA; caduca a los 30 s (`CADUCIDAD_CAJON_MS = 30_000`).
- En tests: IP 192.168.1.x, PIN «1234», DNI inventados (12345678Z…). Nunca datos reales.
- Gradle: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"`. Batería: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`.
- Rutas: `M=app/src/main/java/es/laterraza/tpv`, `T=app/src/test/java/es/laterraza/tpv`.

---

### Task 1: Orden de la cola, `observarDe` y la mesa congelada en la comanda

**Files:**
- Modify: `$M/application/impresion/PuertosImpresion.kt` (interfaz `PrintJobRepository`)
- Modify: `$M/data/db/.../PrintJobDao.kt` (búscalo con `grep -rln "interface PrintJobDao" app/src/main`)
- Modify: `$M/data/.../RoomPrintJobRepository.kt`
- Modify: `$T/application/Fakes.kt` (`FakeTrabajos`)
- Test: `$T/data/.../RoomPrintJobRepositoryTest.kt`

**Interfaces:**
- Produces: `fun PrintJobRepository.observarDe(origenId: String): Flow<List<TrabajoImpresion>>` (por `created_ts`, luego orden de inserción). `observarPendientes()` ordena por `created_ts, rowid`.

- [ ] **Step 1: Tests que fallan** en `RoomPrintJobRepositoryTest`:

```kotlin
@Test
fun `a igual hora salen en el orden en que se insertaron`() = runTest {
    val b = trabajo("pj-b", ts = Ejemplos.T0)
    val a = trabajo("pj-a", ts = Ejemplos.T0)
    repo.insertar(listOf(b, a))
    assertEquals(listOf("pj-b", "pj-a"), repo.pendientes().map { it.id })
}

@Test
fun `observarDe da los trabajos de un origen`() = runTest {
    repo.insertar(listOf(trabajo("pj-1", origen = "venta-1"), trabajo("pj-2", origen = "venta-2"), trabajo("pj-3", origen = "venta-1")))
    assertEquals(listOf("pj-1", "pj-3"), repo.observarDe("venta-1").first().map { it.id })
}

@Test
fun `la comanda lleva el nombre de la mesa de cuando se abrió la cuenta`() = runTest {
    // Prepara la comanda de la mesa I1 como en el test de datosComanda que ya existe y luego:
    db.openHelper.writableDatabase.execSQL("UPDATE tables SET name='I9' WHERE id='mesa-i1'")
    assertEquals("I1", repo.datosComanda(comandaId)!!.mesa)
}
```

Usa el helper de trabajos que ya tenga el fichero (si se llama distinto, adapta los nombres, no el comportamiento). Ajusta el test de orden existente: el resultado esperado pasa a `listOf(fallado, a, b)`.

- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests '*RoomPrintJobRepositoryTest*' -q` → FALLA (`observarDe` no existe).

- [ ] **Step 3: Implementación.**
  - En `PrintJobDao`: cambia `ORDER BY created_ts, id` por `ORDER BY created_ts, rowid` en la consulta de pendientes; añade
    ```kotlin
    @Query("SELECT * FROM print_jobs WHERE source_id = :origenId ORDER BY created_ts, rowid")
    fun observeBySource(origenId: String): Flow<List<PrintJobEntity>>
    ```
    (usa el nombre real de la columna de origen y de la entidad). En la consulta de `datosComanda`, sustituye el nombre de la mesa por `COALESCE(o.table_name, t.name) AS tableName` (`o` = la cuenta, que guarda `mesaNombre` congelado).
  - `PrintJobRepository`: añade `fun observarDe(origenId: String): Flow<List<TrabajoImpresion>>` y cambia el KDoc de `observarPendientes` a «por hora de creación y luego por orden de inserción».
  - `RoomPrintJobRepository.observarDe` = `dao.observeBySource(origenId).map { l -> l.map { it.aDominio() } }`.
  - `FakeTrabajos`: `observarPendientes` usa `sortedBy { it.creadoTs }` (estable: respeta la inserción) y añade
    ```kotlin
    override fun observarDe(origenId: String): Flow<List<TrabajoImpresion>> =
        flujo.map { l -> l.filter { it.origenId == origenId }.sortedBy { it.creadoTs } }
    ```

- [ ] **Step 4:** el mismo comando → PASA, y `--tests '*ColaImpresionTest*'` sigue verde.
- [ ] **Step 5: Commit** `Impresión: orden de inserción en la cola, trabajos por origen y mesa congelada en la comanda`.

---

### Task 2: Ticket y precuenta como `Documento` en el dominio

**Files:**
- Create: `$M/domain/impresion/Ticket.kt`
- Delete: `$M/ui/core/ticket/Maqueta.kt`
- Move/rewrite: `$T/ui/core/ticket/MaquetaTest.kt` → `$T/domain/impresion/TicketTest.kt`
- Modify: `$M/ui/core/ticket/TicketPantalla.kt`, `$M/ui/core/gestion/EmisorGestionViewModel.kt` (líneas 11 y 28: `ANCHO_PAPEL` → `COLUMNAS_PANTALLA`)

**Interfaces:**
- Consumes: `Documento`, `Bloque`, `Estilo` (`Documento.kt`); `fila`, `cortar` (`Columnas.kt`); `cabeceraTicket(emisor, ancho)` (`Emisor.kt:121`); `Venta`, `Cuenta.total()`, `Cuenta.desgloseIva()`.
- Produces:
  - `const val COLUMNAS_PANTALLA = 48`
  - `const val AVISO_LIMITE_PANTALLA = "Más de 3.000 €: conviene hacer factura completa."`
  - `const val AVISO_LIMITE_PAPEL = "Más de 3.000 €: conviene factura completa."`
  - `fun maquetaTicket(venta: Venta, emisor: Emisor?, zona: ZoneId, columnas: Int, copia: Boolean = false): Documento`
  - `fun maquetaPrecuenta(cuenta: Cuenta, titulo: String, ts: Long, emisor: Emisor?, zona: ZoneId, columnas: Int): Documento`
  - `fun tituloCuenta(cuenta: Cuenta): String` — mesa: `"Mesa " + (cuenta.mesaNombre ?: "")`; si no: `cuenta.nombre ?: "Barra"`.
  - `fun Documento.lineas(columnas: Int): List<String>`

- [ ] **Step 1: Test que falla.** Reescribe los 7 tests de `MaquetaTest` en `TicketTest` sobre `maquetaTicket(...).lineas(48)` con las mismas aserciones (pasa `ANCHO_PAPEL` → `48`) y añade:

```kotlin
@Test
fun `la copia lleva COPIA arriba y el mismo número`() = runTest {
    val venta = cobrarUnaCana()
    val l = maquetaTicket(venta, emisor, zona, 48, copia = true).lineas(48)
    assertTrue(l.any { it.trim() == "COPIA" })
    assertEquals(1, l.count { "T-000001" in it })
}

@Test
fun `el ticket cabe en 42, 40 y 33 columnas`() = runTest {
    val venta = cobrarUnaCana()
    for (c in listOf(42, 40, 33)) {
        val l = maquetaTicket(venta, emisor, zona, c).lineas(c)
        assertTrue("$c: ${l.filter { it.length > c }}", l.all { it.length <= c })
    }
}

@Test
fun `lineas centra el doble ancho sobre la mitad y la raya llena la fila`() {
    val d = Documento(listOf(Bloque.Texto("AB", Estilo(dobleAncho = true, centrado = true)), Bloque.Raya, Bloque.Salto, Bloque.Corte, Bloque.Cajon))
    assertEquals(listOf("   AB", "-".repeat(10), ""), d.lineas(10))
}

@Test
fun `el ticket termina cortando`() = runTest {
    assertEquals(Bloque.Corte, maquetaTicket(cobrarUnaCana(), emisor, zona, 48).bloques.last())
}
```

- [ ] **Step 2:** `--tests '*TicketTest*'` → FALLA (no compila).

- [ ] **Step 3: Implementación** de `Ticket.kt`:

```kotlin
package es.laterraza.tpv.domain.impresion

const val COLUMNAS_PANTALLA = 48
const val AVISO_LIMITE_PANTALLA = "Más de 3.000 €: conviene hacer factura completa."
const val AVISO_LIMITE_PAPEL = "Más de 3.000 €: conviene factura completa."
private const val NO_ES_FACTURA = "*** NO ES FACTURA ***"
private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
private val GRANDE = Estilo(negrita = true, dobleAlto = true, dobleAncho = true, centrado = true)
private val CENTRADO = Estilo(centrado = true)

fun tituloCuenta(cuenta: Cuenta): String =
    if (cuenta.mesaId != null) "Mesa " + (cuenta.mesaNombre ?: "") else cuenta.nombre ?: "Barra"

fun maquetaTicket(venta: Venta, emisor: Emisor?, zona: ZoneId, columnas: Int, copia: Boolean = false): Documento {
    val b = mutableListOf<Bloque>()
    if (copia) { b += Bloque.Texto("COPIA", GRANDE); b += Bloque.Salto }
    cabecera(b, emisor, columnas)
    b += Bloque.Texto(fila("Factura simplificada", venta.ticket, columnas))
    b += Bloque.Texto(fecha(venta.ts, zona)); b += Bloque.Raya
    venta.lineas.forEach { b += filasProducto(it.cantidad, it.nombre, it.nombreFormato, it.esInvitacion, it.importe, columnas) }
    pie(b, venta.total, venta.desgloseIva, columnas)
    b += Bloque.Raya
    venta.pago.entregado?.let { b += Bloque.Texto(fila("Entregado", it.toString(), columnas)) }
    venta.pago.cambio?.let { b += Bloque.Texto(fila("Cambio", it.toString(), columnas)) }
    if (venta.superaLimiteSimplificada) { b += Bloque.Salto; b += Bloque.Texto(AVISO_LIMITE_PAPEL) }
    b += Bloque.Salto; b += Bloque.Texto("Gracias por su visita", CENTRADO)
    b += Bloque.Raya; b += Bloque.Salto; b += Bloque.Corte
    return Documento(b)
}

fun maquetaPrecuenta(cuenta: Cuenta, titulo: String, ts: Long, emisor: Emisor?, zona: ZoneId, columnas: Int): Documento {
    val b = mutableListOf<Bloque>()
    cabecera(b, emisor, columnas)
    b += Bloque.Texto(NO_ES_FACTURA, CENTRADO)
    b += Bloque.Texto(fila("Precuenta", titulo, columnas))
    b += Bloque.Texto(fecha(ts, zona)); b += Bloque.Raya
    cuenta.lineasVivas.forEach { b += filasProducto(it.cantidad, it.nombre, it.nombreFormato, it.esInvitacion, it.importe, columnas) }
    pie(b, cuenta.total(), cuenta.desgloseIva(), columnas)
    b += Bloque.Salto; b += Bloque.Texto(NO_ES_FACTURA, CENTRADO)
    b += Bloque.Raya; b += Bloque.Salto; b += Bloque.Corte
    return Documento(b)
}

/** Lo que se ve en pantalla: lo mismo que sale en papel, sin estilos. */
fun Documento.lineas(columnas: Int): List<String> = bloques.mapNotNull { bl ->
    when (bl) {
        is Bloque.Texto -> {
            val ancho = if (bl.estilo.dobleAncho) columnas / 2 else columnas
            if (bl.estilo.centrado) " ".repeat(((ancho - bl.texto.length) / 2).coerceAtLeast(0)) + bl.texto else bl.texto
        }
        Bloque.Raya -> "-".repeat(columnas)
        Bloque.Salto -> ""
        Bloque.Corte, Bloque.Cajon -> null
    }
}
```

`cabecera`, `filasProducto`, `pie` y `fecha` son privadas y copian la lógica que hoy tienen `maquetaTicket`/`maquetaPrecuenta` en `Maqueta.kt` (cabecera = `cabeceraTicket(emisor, columnas)` + raya; producto = `"$cantidad x $nombre"` + `" ($formato)"` si difiere + `" (invitación)"`, con `fila(texto, importe, columnas)`; pie = raya, `fila("TOTAL")`, columnas IVA/Base/Cuota con `col = columnas/3` y una fila por tipo). Cada fila sale como un `Bloque.Texto` sin estilo. Si `fila` admite un texto más largo que el ancho, corta con «…» (ya lo hace `Columnas.kt`). Ajusta los nombres de campos de `Venta`/`Pago`/línea a los reales que usa `Maqueta.kt` hoy.

`TicketPantalla`: `Papel(maquetaTicket(venta, v.emisor, zona, COLUMNAS_PANTALLA).lineas(COLUMNAS_PANTALLA))`; los imports de `AVISO_LIMITE_PANTALLA` pasan a `domain.impresion`. `PrecuentaPantalla` se queda por ahora (se borra en la tarea 5) usando `maquetaPrecuenta(...).lineas(COLUMNAS_PANTALLA)`. Borra `Maqueta.kt` y `MaquetaTest.kt`.

- [ ] **Step 4:** `--tests '*TicketTest*' --tests '*TicketViewModelTest*' --tests '*EmisorGestion*'` → PASA; `:app:assembleDebug -q` compila.
- [ ] **Step 5: Commit** `Impresión: ticket y precuenta como documento del dominio`.

---

### Task 3: La cola imprime TICKET, PRECUENTA y CAJON

**Files:**
- Modify: `$M/application/impresion/ColaImpresion.kt`
- Modify: `$M/domain/impresion/Trabajo.kt` (constante y fábrica)
- Modify: `$T/application/Fakes.kt` (`Escenario.impresion` recibe los repos nuevos)
- Test: `$T/application/impresion/ColaImpresionTest.kt`, `$T/domain/impresion/TrabajoTest.kt`

**Interfaces:**
- Consumes: `maquetaTicket`, `maquetaPrecuenta`, `tituloCuenta` (tarea 2); `observarDe` (tarea 1).
- Produces:
  - `const val CADUCIDAD_CAJON_MS = 30_000L`
  - `TrabajoImpresion.Companion.deCaja(id: String, tipo: TipoTrabajo, origenId: String, ts: Long, creadoPor: String, esCopia: Boolean = false): TrabajoImpresion` (`puestoId = null`, `creadoTs = siguienteIntentoTs = ts`).
  - Constructor: `ColaImpresion(tx, trabajos, impresoras, catalogo, ajustes, cuentas: CuentaRepository, ventas: VentaRepository, emisores: EmisorRepository, codificador, puerto, reloj, zona)` (usa los nombres reales de las interfaces de `Puertos.kt`).

- [ ] **Step 1: Tests que fallan** en `ColaImpresionTest` (con la caja de 48 columnas y `Ajuste.IMPRESORA_CAJA = "imp-caja"`):

```kotlin
@Test fun `un ticket sale por la caja con la venta y el emisor de la venta`()   // cobrar una caña; encolar deCaja(TICKET, venta.id); avanzar; codificador.documentos.last() == maquetaTicket(venta, emisorDeLaVenta, zona, 48); estado IMPRESO; comandasImpresas vacío
@Test fun `una copia sale con COPIA`()                                          // esCopia = true → documento == maquetaTicket(..., copia = true)
@Test fun `una precuenta sale con el título y la hora de la precuenta`()       // documento == maquetaPrecuenta(cuenta, "Mesa I1", cuenta.precuentaTs!!, emisores.vigente(), zona, 48)
@Test fun `el cajón manda solo la orden de abrir`()                             // documento == Documento(listOf(Bloque.Cajon))
@Test fun `un ticket de una venta que no existe queda fallido`()                // ultimoError "No se encuentra el ticket"
@Test fun `el cajón no se reintenta si se corta`()                              // puerto.resultado = CORTADO → FALLIDO tras 1 envío
@Test fun `el cajón con la impresora sin papel queda fallido`()                // puerto.estado = SIN_PAPEL → FALLIDO, 0 envíos
@Test fun `el cajón se reintenta si no conecta`()                               // NO_CONECTA, NO_CONECTA, OK → IMPRESO, 3 envíos
@Test fun `el cajón caducado no se abre`()                                      // creadoTs = T0; reloj = T0 + 30_001 → FALLIDO, 0 envíos
@Test fun `un error de la base no deja el trabajo fallido y se reintenta`()     // sustituye al test «un error inesperado…»: trabajos.fallo = RuntimeException("disco"); avanzar; sigue PENDIENTE y alFallar recibió el error; fallo = null; avanzar ESPERA_AVERIA_MS; IMPRESO
```

Escribe cada test completo siguiendo la forma de los de comanda que ya hay en el fichero (mismo `arrancar`, `advanceUntilIdle`/`advanceTimeBy`). En `TrabajoTest`: `deCaja` pone `puestoId = null`, `estado = PENDIENTE`, `intentos = 0` y los dos ts iguales.

- [ ] **Step 2:** `--tests '*ColaImpresionTest*' --tests '*TrabajoTest*'` → FALLA.

- [ ] **Step 3: Implementación.**

En `Trabajo.kt`:
```kotlin
/** §6.3: un cajón que se abre medio minuto tarde ya no sirve. */
const val CADUCIDAD_CAJON_MS = 30_000L
// en el companion:
fun deCaja(id: String, tipo: TipoTrabajo, origenId: String, ts: Long, creadoPor: String, esCopia: Boolean = false) =
    TrabajoImpresion(id = id, tipo = tipo, origenId = origenId, puestoId = null, esCopia = esCopia,
        siguienteIntentoTs = ts, creadoTs = ts, creadoPor = creadoPor)
```

En `ColaImpresion.procesar`:
```kotlin
private suspend fun procesar(t: TrabajoImpresion, impresora: Impresora, averia: Averia?, alFallar: (Exception) -> Unit): Averia? {
    val cajon = t.tipo == TipoTrabajo.CAJON
    if (cajon && reloj.ahora() - t.creadoTs > CADUCIDAD_CAJON_MS) {
        trabajos.actualizar(t.fallido("Caducado"))
        return null
    }
    val documento = documento(t, impresora.columnas) ?: return null
    when (val estado = puerto.estado(impresora)) {
        EstadoImpresora.SIN_PAPEL, EstadoImpresora.TAPA_ABIERTA, EstadoImpresora.CON_ERROR ->
            return if (cajon) fallar(t, estado.texto) else aplazarPorAveria(t, estado.texto, averia)
        EstadoImpresora.LISTA, EstadoImpresora.SIN_RESPUESTA -> Unit
    }
    return when (val r = puerto.enviar(impresora, codificador.codificar(documento, impresora.columnas))) {
        ResultadoEnvio.OK -> { marcarImpreso(t, impresora.id, reloj.ahora(), alFallar); null }
        ResultadoEnvio.SIN_PAPEL, ResultadoEnvio.TAPA_ABIERTA, ResultadoEnvio.CON_ERROR ->
            if (cajon) fallar(t, r.texto) else aplazarPorAveria(t, r.texto, averia)
        // El cajón solo se repite si no llegó a conectar: si se cortó, quizá ya se abrió.
        ResultadoEnvio.TIEMPO_AGOTADO, ResultadoEnvio.CORTADO -> if (cajon) fallar(t, r.texto) else { trabajos.actualizar(t.trasFallo(r.texto, reloj.ahora())); null }
        ResultadoEnvio.NO_CONECTA -> { trabajos.actualizar(t.trasFallo(r.texto, reloj.ahora())); null }
    }
}

private suspend fun fallar(t: TrabajoImpresion, texto: String): Averia? { trabajos.actualizar(t.fallido(texto)); return null }
```
Se quita el `try/catch Exception`: un error de la base sube a `aguantando`, que avisa y espera; el trabajo sigue PENDIENTE. Mantén el KDoc del bucle diciendo esto.

`marcarImpreso`: `if (t.tipo == TipoTrabajo.COMANDA || t.tipo == TipoTrabajo.ANULACION) trabajos.marcarComandaImpresa(t.origenId, ts)`.

`documento()`:
```kotlin
TipoTrabajo.TICKET -> ventas.venta(t.origenId)
    ?.let { v -> maquetaTicket(v, v.emisorId?.let { emisores.emisor(it) }, zona, columnas, copia = t.esCopia) }
    ?: noEncontrado(t, "No se encuentra el ticket")
TipoTrabajo.PRECUENTA -> cuentas.cuenta(t.origenId)
    ?.let { c -> maquetaPrecuenta(c, tituloCuenta(c), c.precuentaTs ?: c.abiertaTs, emisores.vigente(), zona, columnas) }
    ?: noEncontrado(t, "No se encuentra la cuenta")
TipoTrabajo.CAJON -> Documento(listOf(Bloque.Cajon))
TipoTrabajo.PRUEBA -> noEncontrado(t, "Aún no se imprime")
```
con `private suspend fun noEncontrado(t: TrabajoImpresion, texto: String): Documento? { trabajos.actualizar(t.fallido(texto)); return null }` (úsala también para la comanda).

`Escenario`: pasa `cuentas`, `ventas` y `emisores` al construir `impresion`.

- [ ] **Step 4:** el mismo comando → PASA, y `:app:testDebugUnitTest -q` entero en verde (Hilt compila el constructor nuevo).
- [ ] **Step 5: Commit** `Impresión: la cola imprime ticket, precuenta y cajón`.

---

### Task 4: Cobrar encola el cajón y el ticket

**Files:**
- Modify: `$M/application/cuenta/Cobrar.kt`
- Modify: `$T/application/Fakes.kt` (`Escenario.cobrar`)
- Test: `$T/application/cuenta/CobroEmisorTest.kt` (o un `CobroImpresionTest.kt` nuevo junto a él)

**Interfaces:**
- Consumes: `TrabajoImpresion.deCaja` (tarea 3).
- Produces: `CobrarEnEfectivo(tx, cuentas, ventas, emisores, trabajos: PrintJobRepository, reloj, ids, actor)`.

- [ ] **Step 1: Tests que fallan:**

```kotlin
@Test
fun `cobrar encola primero el cajón y después el ticket`() = runTest {
    val venta = cobrarUnaCana()
    val t = e.trabajos.flujo.value.filter { it.origenId == venta.id }
    assertEquals(listOf(TipoTrabajo.CAJON, TipoTrabajo.TICKET), t.map { it.tipo })
    assertTrue(t.all { it.puestoId == null && !it.esCopia && it.creadoTs == venta.ts && it.creadoPor == e.actor.empleadoId })
}

@Test
fun `si el cobro falla no queda nada en la cola`() = runTest {
    // cuenta con versión vieja → ErrorCuenta.VersionCaducada (o la que lance exigirVersion)
    assertTrue(e.trabajos.flujo.value.none { it.tipo == TipoTrabajo.TICKET || it.tipo == TipoTrabajo.CAJON })
}
```

- [ ] **Step 2:** → FALLA.
- [ ] **Step 3:** tras `ventas.registrar(venta)` y dentro de la misma `tx.ejecutar`:
```kotlin
trabajos.insertar(listOf(
    TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.CAJON, venta.id, ts, actor.empleadoId),
    TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.TICKET, venta.id, ts, actor.empleadoId),
))
```
Añade `trabajos` al constructor y al `Escenario` (y a cualquier otro `CobrarEnEfectivo(` que salga con `grep -rn "CobrarEnEfectivo(" app/src`).
- [ ] **Step 4:** `--tests '*Cobr*' --tests '*AnularYCobrar*'` → PASA.
- [ ] **Step 5: Commit** `Cobro: encola el cajón y el ticket con la venta`.

---

### Task 5: La precuenta se imprime y no se enseña en pantalla

**Files:**
- Create: `$M/application/impresion/Caja.kt` (helper compartido)
- Modify: `$M/application/cuenta/Pedir.kt` (`PedirPrecuenta`)
- Modify: `$M/ui/core/cuenta/CuentaViewModel.kt:255`, `$M/ui/core/cuenta/CuentaPantalla.kt:72,124`
- Modify: `$M/ui/core/MainActivity.kt`, `$M/ui/core/Navegacion.kt`, `$M/ui/core/ticket/TicketPantalla.kt` (borra `PrecuentaPantalla`)
- Modify: `$T/application/Fakes.kt` (mueve `impresoras` antes de `precuenta`)
- Test: `$T/application/PedirTest.kt`, `$T/ui/core/cuenta/CuentaViewModelTest.kt:184`

**Interfaces:**
- Produces:
  - `const val SIN_IMPRESORA_CAJA = "Sin impresora configurada"`
  - `suspend fun impresoraDeCaja(impresoras: PrinterRepository, ajustes: AjustesRepository): Impresora?` — la de `Ajuste.IMPRESORA_CAJA` si existe y está activa.
  - `PedirPrecuenta(editor, impresoras, ajustes, trabajos, reloj, ids, actor)`; lanza `ErrorCuenta.TransicionInvalida(SIN_IMPRESORA_CAJA)` sin caja.
  - `CuentaViewModel.pedirPrecuenta()` sin parámetros; `CuentaPantalla` pierde `alPrecuenta`.

- [ ] **Step 1: Tests que fallan.** En `PedirTest`:
```kotlin
@Test fun `pedir la precuenta la encola en la caja`()             // con caja configurada: estado PRECUENTA y un trabajo PRECUENTA con origenId = cuenta.id, puestoId null
@Test fun `sin impresora de caja no se pide ni se encola`()         // sin ajuste: assertFailsWith<ErrorCuenta.TransicionInvalida>, mensaje SIN_IMPRESORA_CAJA, cuenta sigue ABIERTA, cola vacía
@Test fun `con la caja desactivada tampoco`()                        // impresora activa = false → igual que arriba
```
En `CuentaViewModelTest`, sustituye «pedir la precuenta la deja pedida y navega a ella» por:
```kotlin
@Test
fun `pedir la precuenta la imprime y avisa`() = runTest {
    configurarCaja()          // e.impresoras.insertar(caja); e.ajustes.guardar(Ajuste.IMPRESORA_CAJA, "imp-caja")
    abrirI1()
    vm.anadir(Ejemplos.CANA.id, "fmt-cana")
    vm.pedirPrecuenta()
    assertEquals(EstadoCuenta.PRECUENTA, vm.estado.value.cuenta!!.estado)
    assertEquals("Precuenta enviada a la impresora", vm.mensaje.value)
}
```
- [ ] **Step 2:** → FALLA.
- [ ] **Step 3: Implementación.**

`Caja.kt`:
```kotlin
package es.laterraza.tpv.application.impresion

const val SIN_IMPRESORA_CAJA = "Sin impresora configurada"

/** La impresora de caja, si está configurada y activa. */
suspend fun impresoraDeCaja(impresoras: PrinterRepository, ajustes: AjustesRepository): Impresora? =
    ajustes.valor(Ajuste.IMPRESORA_CAJA)?.let { impresoras.impresora(it) }?.takeIf { it.activa }
```
`PedirPrecuenta`:
```kotlin
suspend operator fun invoke(cuentaId: String, version: Long): Precuenta {
    impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(SIN_IMPRESORA_CAJA)
    val ts = reloj.ahora()
    return Precuenta(editor.editar(cuentaId, version) { c ->
        trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.PRECUENTA, c.id, ts, actor.empleadoId)))
        Cambio(c.pedirPrecuenta(ts))
    })
}
```
(`editor.editar` abre la tx; si `pedirPrecuenta` lanza, el insert se deshace.) Si el mensaje de `TransicionInvalida` lleva prefijo, usa el texto tal cual en la UI: el aviso debe ser exactamente «Sin impresora configurada».

`CuentaViewModel.pedirPrecuenta()`:
```kotlin
fun pedirPrecuenta() = operar { casos.precuenta(it.id, it.version).cuenta.also { avisar("Precuenta enviada a la impresora") } }
```
`CuentaPantalla`: quita el parámetro `alPrecuenta` y pasa `alPrecuenta = vm::pedirPrecuenta` a `Lineas`. `Navegacion`: borra `Destino.Precuenta`. `MainActivity`: quita `alPrecuenta = …`, la rama `is Destino.Precuenta` y el import de la línea 41. Borra `PrecuentaPantalla` de `TicketPantalla.kt` (y sus imports sin uso).

- [ ] **Step 4:** `:app:testDebugUnitTest -q` → PASA; `:app:assembleDebug -q` compila.
- [ ] **Step 5: Commit** `Precuenta: se imprime en la caja y la cuenta avisa`.

---

### Task 6: «Abrir cajón» con PIN desde la Sala

**Files:**
- Create: `$M/application/impresion/AbrirCajon.kt`
- Modify: `$M/application/Puertos.kt:186` (`TipoEntidad.CAJON = "cash_drawer"`, `VENTA = "sale"`)
- Modify: `$M/ui/core/sala/SalaViewModel.kt`, `$M/ui/core/sala/SalaPantalla.kt:83-86`, `$M/ui/core/MainActivity.kt`, `$M/ui/core/CasosCore.kt`
- Test: `$T/application/impresion/AbrirCajonTest.kt`, `$T/ui/core/sala/SalaViewModelTest.kt`

**Interfaces:**
- Consumes: `impresoraDeCaja` (tarea 5), `AutorizarEncargado.invoke(pin): String` (`Pin.kt:105`), `nuevoEvento` (`Auditar.kt:8`, `internal`; mismo módulo).
- Produces:
  - `const val CAJON_SIN_IMPRESORA = "Sin impresora configurada: abre el cajón con la llave"`
  - `const val CAJON_NO_ABIERTO = "No se ha podido abrir el cajón: usa la llave"`
  - `class AbrirCajon(tx, impresoras, ajustes, trabajos, auditoria, autorizar, reloj, ids, actor) { suspend operator fun invoke(pin: String): String }` — devuelve el id del evento, que es el `origenId` del trabajo.
  - `SalaViewModel(..., abrirCajon: AbrirCajon, trabajos: PrintJobRepository)`, `errorPin: StateFlow<String?>`, `fun abrirCajon(pin: String, alCerrar: () -> Unit)`.

- [ ] **Step 1: Tests que fallan** (`AbrirCajonTest`, con `e.almacenPin.pin = "1234"` y la caja configurada):
```kotlin
@Test fun `con el PIN encola el cajón y deja el evento`()           // id = e.abrirCajon("1234"); un trabajo CAJON con origenId = id; evento CAJON_ABIERTO, entidad TipoEntidad.CAJON, datos["autorizadoPor"] == SesionEncargado.ENCARGADO_ID
@Test fun `con un PIN malo no encola nada`()                         // assertFailsWith<ErrorCuenta.PinIncorrecto>; cola y eventos de cajón vacíos
@Test fun `sin impresora de caja avisa de usar la llave`()           // TransicionInvalida con CAJON_SIN_IMPRESORA; no pide el PIN (no gasta intento)
```
`SalaViewModelTest`:
```kotlin
@Test fun `abrir el cajón cierra el diálogo y avisa si no se abre`() // vm.abrirCajon("1234") { cerrado = true }; cerrado; marca el trabajo FALLIDO en e.trabajos; mensaje == CAJON_NO_ABIERTO
@Test fun `un PIN malo deja el diálogo abierto con el error`()       // errorPin no null, alCerrar no llamado
```
- [ ] **Step 2:** → FALLA.
- [ ] **Step 3: Implementación.**
```kotlin
class AbrirCajon @Inject constructor(
    private val tx: Transaccion, private val impresoras: PrinterRepository, private val ajustes: AjustesRepository,
    private val trabajos: PrintJobRepository, private val auditoria: AuditLog, private val autorizar: AutorizarEncargado,
    private val reloj: Clock, private val ids: IdGenerator, private val actor: Actor,
) {
    suspend operator fun invoke(pin: String): String {
        impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(CAJON_SIN_IMPRESORA)
        val autorizadoPor = autorizar(pin)
        return tx.ejecutar {
            val ts = reloj.ahora()
            val ev = nuevoEvento(ids, ts, actor, TipoEvento.CAJON_ABIERTO, TipoEntidad.CAJON, "cajon", mapOf("autorizadoPor" to autorizadoPor))
            auditoria.registrar(ev)
            trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.CAJON, ev.id, ts, actor.empleadoId)))
            ev.id
        }
    }
}
```
`SalaViewModel.abrirCajon`:
```kotlin
fun abrirCajon(pin: String, alCerrar: () -> Unit) = lanzar {
    _errorPin.value = null
    val id = try { abrirCajon(pin) } catch (e: ErrorCuenta) {
        if (e.esDelPin()) { _errorPin.value = e.message; return@lanzar }
        alCerrar(); throw e
    }
    alCerrar()
    val t = trabajos.observarDe(id).first { l -> l.isNotEmpty() && l.all { it.estado != EstadoTrabajo.PENDIENTE } }
    if (t.any { it.estado == EstadoTrabajo.FALLIDO }) avisar(CAJON_NO_ABIERTO)
}
```
`esDelPin()` es privado de `CuentaViewModel`: muévelo a `ui/core/Comun.kt` como `internal fun ErrorCuenta.esDelPin()` y úsalo en los dos.

`SalaPantalla`: en `acciones`, antes de «Tickets», `AccionBarra("Abrir cajón") { pidiendoCajon = true }`; con `pidiendoCajon`, un `AlertDialog` con el campo de PIN igual al de anular en `CuentaPantalla` (mismo teclado numérico y `errorPin`), que llama `vm.abrirCajon(pin) { pidiendoCajon = false }`. `CasosCore` gana `abrirCajon: AbrirCajon` y `trabajos: PrintJobRepository`; `MainActivity` los pasa al construir `SalaViewModel`.

- [ ] **Step 4:** `--tests '*AbrirCajon*' --tests '*SalaViewModel*' --tests '*CuentaViewModel*'` → PASA; `assembleDebug` compila.
- [ ] **Step 5: Commit** `Caja: abrir el cajón con PIN desde la Sala`.

---

### Task 7: Reimprimir y el estado de impresión en el ticket

**Files:**
- Create: `$M/application/impresion/Reimprimir.kt`, `$M/domain/impresion/EstadoImpresion.kt`
- Modify: `$M/ui/core/ticket/TicketViewModel.kt`, `$M/ui/core/ticket/TicketPantalla.kt`, `$M/ui/core/gestion/RegistroViewModel.kt:147`, `$M/ui/core/CasosCore.kt`, `$M/ui/core/MainActivity.kt`
- Test: `$T/application/impresion/ReimprimirTest.kt`, `$T/domain/impresion/EstadoImpresionTest.kt`, `$T/ui/core/ticket/TicketViewModelTest.kt`, el test del Registro que ya cubre `linea()`

**Interfaces:**
- Produces:
  - `enum class EstadoImpresion(val texto: String) { IMPRIMIENDO("Imprimiendo…"), IMPRESO("Impreso"), NO_IMPRESO("No se ha impreso") }`
  - `fun estadoImpresion(trabajos: List<TrabajoImpresion>): EstadoImpresion?` — mira solo los TICKET; el último por `creadoTs` manda: PENDIENTE → IMPRIMIENDO, IMPRESO → IMPRESO, FALLIDO → NO_IMPRESO; sin TICKET → null.
  - `class Reimprimir(tx, ventas, impresoras, ajustes, trabajos, auditoria, reloj, ids, actor) { suspend operator fun invoke(ventaId: String): Boolean }` — devuelve `esCopia`.
  - `TicketViewModel(ventas, emisores, trabajos, reimprimir)` con `impresion: StateFlow<EstadoImpresion?>` y `fun reimprimir()`.

- [ ] **Step 1: Tests que fallan.**

`EstadoImpresionTest`: los cuatro casos de arriba, más «un CAJON fallido no cuenta» y «si el último ticket está pendiente tras uno impreso, imprimiendo».

`ReimprimirTest` (con caja configurada):
```kotlin
@Test fun `si el ticket ya salió la reimpresión es COPIA`()           // cobrar; marcar el TICKET IMPRESO en e.trabajos; reimprimir(venta.id) == true; nuevo TICKET con esCopia; ningún CAJON nuevo
@Test fun `si el ticket no llegó a salir se imprime el original`()   // TICKET FALLIDO → false; esCopia = false
@Test fun `deja el evento de reimpresión con el número`()             // TICKET_REIMPRESO, TipoEntidad.VENTA, entidadId venta.id, datos ticket = "T-000001", copia = "1"
@Test fun `no toca la serie ni las ventas`()                           // e.ventas sigue con una venta y el siguiente número sigue siendo 2
@Test fun `sin impresora de caja no encola`()                          // TransicionInvalida(SIN_IMPRESORA_CAJA)
@Test fun `un ticket que no existe`()                                  // ErrorCuenta.NoEncontrado
```
`TicketViewModelTest`: tras abrir, `impresion` refleja el TICKET de la cola; `reimprimir()` avisa «Copia enviada a la impresora» cuando devuelve true y «Ticket enviado a la impresora» cuando devuelve false.

Registro: un evento `TICKET_REIMPRESO` con `ticket = "T-000001"` da `sobre == "T-000001"`.

- [ ] **Step 2:** → FALLA.
- [ ] **Step 3: Implementación.**
```kotlin
class Reimprimir @Inject constructor(
    private val tx: Transaccion, private val ventas: VentaRepository, private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository, private val trabajos: PrintJobRepository, private val auditoria: AuditLog,
    private val reloj: Clock, private val ids: IdGenerator, private val actor: Actor,
) {
    /** Nunca abre el cajón ni toca la serie: es el mismo ticket otra vez (§6.2). */
    suspend operator fun invoke(ventaId: String): Boolean {
        impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(SIN_IMPRESORA_CAJA)
        return tx.ejecutar {
            val venta = ventas.venta(ventaId) ?: throw ErrorCuenta.NoEncontrado("el ticket")
            val copia = trabajos.observarDe(ventaId).first().any { it.tipo == TipoTrabajo.TICKET && it.estado == EstadoTrabajo.IMPRESO }
            val ts = reloj.ahora()
            trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.TICKET, venta.id, ts, actor.empleadoId, esCopia = copia)))
            auditoria.registrar(nuevoEvento(ids, ts, actor, TipoEvento.TICKET_REIMPRESO, TipoEntidad.VENTA, venta.id,
                mapOf("ticket" to venta.ticket, "copia" to if (copia) "1" else "0")))
            copia
        }
    }
}
```
`TicketViewModel`: en `abrir(ventaId)`, además, lanza `trabajos.observarDe(ventaId).map(::estadoImpresion)` hacia `_impresion` (cancela la observación anterior al abrir otro). `reimprimir()` = `lanzar { val copia = reimprimir(ventaId); avisar(if (copia) "Copia enviada a la impresora" else "Ticket enviado a la impresora") }`.

`TicketPantalla`: encima de los botones, una línea con `impresion?.texto`; si es `NO_IMPRESO`, al lado un `TextButton("Reimprimir")`; si es `IMPRESO`, un `OutlinedButton("Reimprimir")` junto al de terminar. Durante `IMPRIMIENDO` no se ofrece. `MostrarMensaje(vm, avisos)` con su `SnackbarHost` si aún no lo tiene.

`RegistroViewModel.linea()`, junto a `PUESTO_CAMBIADO`: `TipoEvento.TICKET_REIMPRESO -> sobre = d["ticket"]`.

`CasosCore` gana `reimprimir: Reimprimir`; `MainActivity` construye `TicketViewModel(casos.ventas, casos.emisores, casos.trabajos, casos.reimprimir)`.

- [ ] **Step 4:** `--tests '*Reimprimir*' --tests '*EstadoImpresion*' --tests '*TicketViewModel*' --tests '*Registro*'` → PASA.
- [ ] **Step 5: Commit** `Ticket: estado de impresión y reimpresión con COPIA`.

---

### Task 8: «Reimprimir» en la lista de Tickets

**Files:**
- Modify: `$M/ui/core/tickets/TicketsViewModel.kt`, `$M/ui/core/tickets/TicketsPantalla.kt:67-80`, `$M/ui/core/MainActivity.kt`
- Test: `$T/ui/core/tickets/TicketsViewModelTest.kt`

**Interfaces:**
- Consumes: `Reimprimir` (tarea 7).
- Produces: `TicketsViewModel(consultar, zona, reimprimir: Reimprimir)`, `fun reimprimir(ventaId: String)`.

- [ ] **Step 1: Test que falla:**
```kotlin
@Test
fun `reimprimir desde la lista encola el ticket y avisa`() = runTest {
    // caja configurada, una venta cobrada con su TICKET marcado IMPRESO
    vm.reimprimir(venta.id)
    assertEquals("Copia enviada a la impresora", vm.mensaje.value)
    assertEquals(1, e.trabajos.flujo.value.count { it.esCopia && it.origenId == venta.id })
}
```
- [ ] **Step 2:** → FALLA.
- [ ] **Step 3:** `reimprimir(ventaId)` como en `TicketViewModel`. En la fila, tras el total, `TextButton(onClick = { vm.reimprimir(f.ventaId) }) { Text("Reimprimir") }` (el clic de la fila sigue abriendo el ticket). La pantalla gana `SnackbarHost` + `MostrarMensaje(vm, avisos)` si no los tiene. `MainActivity`: `TicketsViewModel(casos.tickets, RelojDelSistema.ZONA_BAR, casos.reimprimir)`.
- [ ] **Step 4:** `--tests '*TicketsViewModel*'` → PASA.
- [ ] **Step 5: Commit** `Tickets: reimprimir desde la lista`.

---

### Task 9: Cierre — batería, tablet y prueba manual

- [ ] **Step 1:** `grep -rn "PrecuentaPantalla\|Destino.Precuenta\|ANCHO_PAPEL\|maquetaTicket(.*ANCHO" app/src` → nada.
- [ ] **Step 2:** batería completa → verde; cuenta los tests con `awk` sobre `app/build/test-results/test{Debug,Release}UnitTest/*.xml` (antes: 673 / 659) y apúntalo.
- [ ] **Step 3:** instalar la debug en la tablet (`adb -d install -r app/build/outputs/apk/debug/app-debug.apk`) y lanzarla. La release no se toca.
- [ ] **Step 4: Prueba manual §8.2.2** (la hace el usuario; los cobros los lanza él):
  1. Comanda a cocina como en la entrega 2 (no ha cambiado).
  2. Precuenta: sale en la caja con «NO ES FACTURA», título de la mesa y el aviso en pantalla; la cuenta no navega.
  3. Cobro en efectivo: se abre el cajón y después sale el ticket; la pantalla del ticket dice «Imprimiendo…» → «Impreso».
  4. «Abrir cajón» desde la Sala con el PIN: se abre; queda en el Registro como «Cajón abierto».
  5. Reimprimir desde el ticket y desde la lista: sale con «COPIA» y el mismo número; el cajón no se abre; queda «Ticket reimpreso» en el Registro.
  6. Con la impresora de caja apagada: el ticket pasa a «No se ha impreso · Reimprimir»; «Abrir cajón» acaba en «No se ha podido abrir el cajón: usa la llave».
- [ ] **Step 5:** PR a `main` con el resumen y las pruebas, terminada en «🤖 Generated with [Claude Code](https://claude.com/claude-code)»; después `ccd_pr get_status`/`bind_pr`. Merge solo con su confirmación.
