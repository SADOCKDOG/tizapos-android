package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.inventario.ProductoConExistencias
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.StockMovementDao
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los productos de stock y su libro contra Room: existencias como suma, orden del libro y solo inserciones. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomStockRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomStockRepository

    private val jornada = LocalDate.of(2026, 11, 12)

    private val harina = ProductoStock("st-harina", "Harina", UnidadStock.KG, Cents(95), Milesimas(5_000), true, Ejemplos.T0)
    private val cocacola = ProductoStock("st-cola", "Coca-Cola", UnidadStock.UD, Cents(60), null, true, Ejemplos.T0)
    private val aceite = ProductoStock("st-aceite", "Aceite", UnidadStock.L, Cents(450), null, true, Ejemplos.T0)

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        repo = RoomStockRepository(db)
        repo.insertar(harina)
        repo.insertar(cocacola)
        repo.insertar(aceite)
    }

    @After
    fun cerrar() = db.close()

    private fun mov(
        id: String,
        producto: String,
        cantidad: Long,
        ts: Long,
        tipo: TipoMovimientoStock = TipoMovimientoStock.ENTRADA,
        coste: Cents? = Cents(95),
        motivo: MotivoCorreccionStock? = null,
        nota: String? = null,
    ) = MovimientoStock(id, producto, ts, jornada, tipo, Milesimas(cantidad), coste, motivo, nota, "emp-encargado")

    @Test
    fun `guarda y lee un producto y un movimiento con todos sus campos`() = runBlocking<Unit> {
        assertEquals(harina, repo.producto("st-harina"))
        assertNull(repo.producto("no-existe"))
        val correccion = mov(
            "m-1", "st-harina", -250, Ejemplos.T0 + 1, TipoMovimientoStock.CORRECCION, coste = null,
            motivo = MotivoCorreccionStock.OTRO, nota = "Se cayó un saco",
        )
        repo.insertarMovimiento(correccion)
        assertEquals(listOf(correccion), repo.movimientos("st-harina", 50, antesDe = null))
    }

    @Test
    fun `los enumerados se guardan por nombre`() = runBlocking<Unit> {
        repo.insertarMovimiento(
            mov("m-1", "st-harina", -250, Ejemplos.T0, TipoMovimientoStock.CORRECCION, null, MotivoCorreccionStock.ERROR),
        )
        fun texto(sql: String): String = db.openHelper.readableDatabase.query(sql).use { c -> c.moveToFirst(); c.getString(0) }
        assertEquals("KG", texto("SELECT unit FROM stock_products WHERE id = 'st-harina'"))
        assertEquals("CORRECCION:ERROR:2026-11-12", texto("SELECT kind || ':' || reason || ':' || business_date FROM stock_movements"))
    }

    @Test
    fun `existencias suma con signo y da 0 sin movimientos`() = runBlocking<Unit> {
        assertEquals(Milesimas(0), repo.existencias("st-harina"))
        repo.insertarMovimiento(mov("m-1", "st-harina", 10_000, Ejemplos.T0, TipoMovimientoStock.INICIAL))
        repo.insertarMovimiento(mov("m-2", "st-harina", 2_500, Ejemplos.T0 + 1))
        repo.insertarMovimiento(mov("m-3", "st-harina", -1_250, Ejemplos.T0 + 2, TipoMovimientoStock.CORRECCION, null, MotivoCorreccionStock.ERROR))
        repo.insertarMovimiento(mov("m-4", "st-cola", 24_000, Ejemplos.T0 + 3))
        assertEquals(Milesimas(11_250), repo.existencias("st-harina"))
        assertEquals(Milesimas(24_000), repo.existencias("st-cola"))
        assertEquals(Milesimas(0), repo.existencias("st-aceite"))
    }

    @Test
    fun `existencias pueden quedar negativas`() = runBlocking<Unit> {
        repo.insertarMovimiento(mov("m-1", "st-cola", -3_000, Ejemplos.T0, TipoMovimientoStock.CORRECCION, null, MotivoCorreccionStock.ERROR))
        assertEquals(Milesimas(-3_000), repo.existencias("st-cola"))
    }

    @Test
    fun `observar trae las existencias de todos, también del que no tiene movimientos`() = runBlocking<Unit> {
        repo.insertarMovimiento(mov("m-1", "st-harina", 10_000, Ejemplos.T0, TipoMovimientoStock.INICIAL))
        repo.insertarMovimiento(mov("m-2", "st-harina", -500, Ejemplos.T0 + 1, TipoMovimientoStock.CORRECCION, null, MotivoCorreccionStock.ERROR))
        repo.insertarMovimiento(mov("m-3", "st-cola", 12_000, Ejemplos.T0 + 2))

        val lista = repo.observar().first().associate { it.producto.id to it }
        assertEquals(ProductoConExistencias(harina, Milesimas(9_500)), lista["st-harina"])
        assertEquals(ProductoConExistencias(cocacola, Milesimas(12_000)), lista["st-cola"])
        assertEquals(ProductoConExistencias(aceite, Milesimas(0)), lista["st-aceite"])
    }

    /** Escucha `observar`, hace [cambio] tras la primera emisión y devuelve las dos primeras. */
    private suspend fun dosEmisiones(cambio: suspend () -> Unit): List<List<ProductoConExistencias>> = coroutineScope {
        val recibidas = MutableStateFlow<List<List<ProductoConExistencias>>>(emptyList())
        val escucha = launch { repo.observar().collect { l -> recibidas.value = recibidas.value + listOf(l) } }
        withTimeout(5_000) { recibidas.first { it.isNotEmpty() } }
        cambio()
        val dos = withTimeout(5_000) { recibidas.first { it.size >= 2 } }
        escucha.cancel()
        dos.take(2)
    }

    @Test
    fun `observar reemite al insertar un movimiento`() = runBlocking<Unit> {
        val (antes, despues) = dosEmisiones { repo.insertarMovimiento(mov("m-1", "st-aceite", 3_000, Ejemplos.T0)) }
        assertEquals(Milesimas(0), antes.first { it.producto.id == "st-aceite" }.existencias)
        assertEquals(Milesimas(3_000), despues.first { it.producto.id == "st-aceite" }.existencias)
    }

    @Test
    fun `observar reemite al cambiar un producto`() = runBlocking<Unit> {
        val (_, despues) = dosEmisiones { repo.actualizar(aceite.copy(nombre = "Aceite de oliva")) }
        assertEquals("Aceite de oliva", despues.first { it.producto.id == "st-aceite" }.producto.nombre)
    }

    @Test
    fun `actualizar cambia nombre, coste, mínimo y activo, pero no la unidad`() = runBlocking<Unit> {
        repo.actualizar(
            harina.copy(nombre = "Harina de trigo", unidad = UnidadStock.UD, coste = Cents(110), minimo = null, activo = false),
        )
        val leido = repo.producto("st-harina")!!
        assertEquals("Harina de trigo", leido.nombre)
        assertEquals(UnidadStock.KG, leido.unidad)
        assertEquals(Cents(110), leido.coste)
        assertNull(leido.minimo)
        assertFalse(leido.activo)
        assertEquals(harina.creadoTs, leido.creadoTs)
    }

    @Test
    fun `todos trae los productos, también los de baja`() = runBlocking<Unit> {
        repo.actualizar(cocacola.copy(activo = false))
        assertEquals(setOf("st-harina", "st-cola", "st-aceite"), repo.todos().map { it.id }.toSet())
    }

    @Test
    fun `movimientos devuelve del más reciente al más antiguo`() = runBlocking<Unit> {
        repo.insertarMovimiento(mov("m-b", "st-harina", 1_000, Ejemplos.T0 + 2_000))
        repo.insertarMovimiento(mov("m-a", "st-harina", 1_000, Ejemplos.T0, TipoMovimientoStock.INICIAL))
        repo.insertarMovimiento(mov("m-c", "st-harina", 1_000, Ejemplos.T0 + 5_000))
        // Con la misma hora, el de id mayor va antes.
        repo.insertarMovimiento(mov("m-d", "st-harina", 1_000, Ejemplos.T0 + 5_000))
        repo.insertarMovimiento(mov("m-otro", "st-cola", 1_000, Ejemplos.T0 + 9_000))

        assertEquals(listOf("m-d", "m-c", "m-b", "m-a"), repo.movimientos("st-harina", 50, antesDe = null).map { it.id })
    }

    @Test
    fun `120 movimientos se leen en páginas de 50, 50 y 20 sin repetir ni perder ninguno`() = runBlocking<Unit> {
        // Muchos con la misma hora, para que el desempate por id cuente también entre páginas.
        val guardados = (0 until 120).map { i ->
            mov("m-%03d".format((i * 37) % 120), "st-harina", 1_000, Ejemplos.T0 + i / 7)
        }
        guardados.forEach { repo.insertarMovimiento(it) }
        repo.insertarMovimiento(mov("m-otro", "st-cola", 1_000, Ejemplos.T0 + 50))

        val primera = repo.movimientos("st-harina", 50, antesDe = null)
        val segunda = repo.movimientos("st-harina", 50, antesDe = primera.last())
        val tercera = repo.movimientos("st-harina", 50, antesDe = segunda.last())
        val cuarta = repo.movimientos("st-harina", 50, antesDe = tercera.last())

        assertEquals(listOf(50, 50, 20, 0), listOf(primera.size, segunda.size, tercera.size, cuarta.size))
        val esperado = guardados.sortedWith(compareByDescending<MovimientoStock> { it.ts }.thenByDescending { it.id })
        assertEquals(esperado.map { it.id }, (primera + segunda + tercera).map { it.id })
    }

    @Test
    fun `guarda y lee la venta de un movimiento`() = runBlocking<Unit> {
        val venta = mov("m-1", "st-cola", -2_000, Ejemplos.T0, TipoMovimientoStock.VENTA, coste = null).copy(ventaId = "venta-1")
        repo.insertarMovimiento(venta)
        repo.insertarMovimiento(mov("m-2", "st-cola", 1_000, Ejemplos.T0 + 1))
        assertEquals(listOf("m-2:null", "m-1:venta-1"), repo.movimientos("st-cola", 50, antesDe = null).map { "${it.id}:${it.ventaId}" })
    }

    @Test
    fun `una merma guarda y lee su motivo, la anulación, la cuenta y el coste`() = runBlocking<Unit> {
        val merma = mov("m-1", "st-cola", -1_000, Ejemplos.T0, TipoMovimientoStock.MERMA, coste = Cents(60))
            .copy(motivoMerma = MotivoMermaStock.ANULACION, motivoAnulacionId = "void-error", cuentaId = "cuenta-1", nota = "Barra")
        repo.insertarMovimiento(merma)
        assertEquals(listOf(merma), repo.movimientos("st-cola", 50, antesDe = null))
        fun texto(sql: String): String = db.openHelper.readableDatabase.query(sql).use { c -> c.moveToFirst(); c.getString(0) }
        assertEquals(
            "MERMA:ANULACION:void-error:cuenta-1:60",
            texto("SELECT kind || ':' || reason || ':' || void_reason_id || ':' || order_id || ':' || unit_cost_cents FROM stock_movements"),
        )
    }

    @Test
    fun `un movimiento de recuento guarda y lee su recuento`() = runBlocking<Unit> {
        val ajuste = mov("m-1", "st-cola", 2_000, Ejemplos.T0, TipoMovimientoStock.RECUENTO, coste = Cents(60)).copy(recuentoId = "rec-1")
        repo.insertarMovimiento(ajuste)
        assertEquals(listOf(ajuste), repo.movimientos("st-cola", 50, antesDe = null))
    }

    @Test
    fun `un motivo desconocido se lee como null sin romper el libro`() = runBlocking<Unit> {
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO stock_movements (id, product_id, ts, business_date, kind, qty_milli, unit_cost_cents, reason, note, by_id) VALUES " +
                "('x-1', 'st-cola', 1, '2026-11-12', 'CORRECCION', -1, NULL, 'MOTIVO_VIEJO', NULL, 'emp-encargado'), " +
                "('x-2', 'st-cola', 2, '2026-11-12', 'MERMA', -1, 60, 'MOTIVO_VIEJO', NULL, 'emp-encargado'), " +
                "('x-3', 'st-cola', 3, '2026-11-12', 'CORRECCION', -1, NULL, 'ANULACION', NULL, 'emp-encargado'), " +
                "('x-4', 'st-cola', 4, '2026-11-12', 'MERMA', -1, 60, 'ERROR', NULL, 'emp-encargado')",
        )
        val leidos = repo.movimientos("st-cola", 50, antesDe = null).associateBy { it.id }
        assertNull(leidos.getValue("x-1").motivo)
        assertNull(leidos.getValue("x-2").motivoMerma)
        assertNull(leidos.getValue("x-3").motivo)
        assertNull(leidos.getValue("x-4").motivoMerma)
        assertNull(leidos.getValue("x-4").motivo)
    }

    @Test
    fun `mermas filtra por tipo y por jornada inclusiva`() = runBlocking<Unit> {
        fun apunte(id: String, dia: Int, tipo: TipoMovimientoStock = TipoMovimientoStock.MERMA) =
            mov(id, "st-cola", -1_000, Ejemplos.T0 + dia, tipo, coste = Cents(60)).copy(
                jornada = LocalDate.of(2026, 11, dia),
                motivoMerma = if (tipo == TipoMovimientoStock.MERMA) MotivoMermaStock.ROTURA else null,
            )
        repo.insertarMovimiento(apunte("a", 9))
        repo.insertarMovimiento(apunte("b", 10))
        repo.insertarMovimiento(apunte("c", 12))
        repo.insertarMovimiento(apunte("d", 13))
        repo.insertarMovimiento(apunte("e", 11, TipoMovimientoStock.RECUENTO))
        repo.insertarMovimiento(apunte("f", 11, TipoMovimientoStock.VENTA))
        val entre = repo.mermas(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 12))
        assertEquals(listOf("b", "c"), entre.map { it.id })
        assertTrue(entre.all { it.tipo == TipoMovimientoStock.MERMA && it.motivoMerma == MotivoMermaStock.ROTURA })
        assertEquals(emptyList<MovimientoStock>(), repo.mermas(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
    }

    @Test
    fun `ultimoMovimientoTs devuelve el último por producto y omite los que no tienen`() = runBlocking<Unit> {
        repo.insertarMovimiento(mov("m-1", "st-harina", 1_000, 100))
        repo.insertarMovimiento(mov("m-2", "st-harina", 1_000, 300))
        repo.insertarMovimiento(mov("m-3", "st-harina", 1_000, 200))
        repo.insertarMovimiento(mov("m-4", "st-cola", 1_000, 50))
        repo.insertarMovimiento(mov("m-5", "st-aceite", 1_000, 999))
        assertEquals(
            mapOf("st-harina" to 300L, "st-cola" to 50L),
            repo.ultimoMovimientoTs(listOf("st-harina", "st-cola", "st-inexistente")),
        )
        assertEquals(emptyMap<String, Long>(), repo.ultimoMovimientoTs(emptyList()))
    }

    @Test
    fun `ultimoMovimientoTs aguanta miles de productos`() = runBlocking<Unit> {
        repo.insertarMovimiento(mov("m-1", "st-harina", 1_000, 100))
        val muchos = (1..3_000).map { "no-$it" } + "st-harina"
        assertEquals(mapOf("st-harina" to 100L), repo.ultimoMovimientoTs(muchos))
    }

    @Test
    fun `el DAO de movimientos solo inserta y lee`() {
        val metodos = StockMovementDao::class.java.declaredMethods.map { it.name }.toSet()
        assertEquals(setOf("insertMovement", "firstPage", "pageBefore", "stockOf", "wasteBetween", "lastTsOf"), metodos)

        // Room guarda sus anotaciones solo en el bytecode: se mira además el código del DAO.
        val fuente = File("src/main/java/es/laterraza/tpv/data/db/StockEntities.kt").readText()
        val dao = fuente.substringAfter("interface StockMovementDao")
        assertTrue("No encuentro el DAO de movimientos", dao.length < fuente.length)
        val prohibido = Regex("""@Update\b|@Delete\b|@Upsert\b|UPDATE\s|DELETE\s|REPLACE""", RegexOption.IGNORE_CASE)
        assertTrue("El DAO de movimientos edita o borra: ${prohibido.find(dao)?.value}", !prohibido.containsMatchIn(dao))
    }
}
