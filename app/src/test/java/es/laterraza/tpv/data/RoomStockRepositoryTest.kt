package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.FakeStock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.inventario.DeshacerLote
import es.laterraza.tpv.application.inventario.DetalleMovimiento
import es.laterraza.tpv.application.inventario.Elaborar
import es.laterraza.tpv.application.inventario.EntradaDeMercancia
import es.laterraza.tpv.application.inventario.ProductoConExistencias
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.StockMovementDao
import es.laterraza.tpv.data.db.StockMovementDetailDao
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.inventario.EstadoCoste
import es.laterraza.tpv.domain.inventario.Gasto
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.costeActual
import es.laterraza.tpv.domain.inventario.estadoCoste
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import java.io.File
import java.time.LocalDate
import kotlin.random.Random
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
        assertEquals(ProductoConExistencias(harina, Milesimas(9_500), Cents(95), Cents(95)), lista["st-harina"])
        assertEquals(ProductoConExistencias(cocacola, Milesimas(12_000), Cents(95), Cents(95)), lista["st-cola"])
        assertEquals(ProductoConExistencias(aceite, Milesimas(0), Cents(450)), lista["st-aceite"])
    }

    /** Escucha `observar`, hace [cambio] tras la primera emisión y devuelve las dos primeras. */
    private suspend fun dosEmisiones(repo: StockRepository = this.repo, cambio: suspend () -> Unit): List<List<ProductoConExistencias>> = coroutineScope {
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
    fun `ultimoMovimientoTs no cuenta los cambios de coste`() = enLosDos { r ->
        r.insertarMovimiento(mov("m-1", "st-harina", 1_000, 100))
        r.insertarMovimiento(coste("m-2", "st-harina", 200, Cents(120)))
        r.insertarMovimiento(coste("m-3", "st-cola", 300, Cents(80)))
        assertEquals(mapOf("st-harina" to 100L), r.ultimoMovimientoTs(listOf("st-harina", "st-cola")))
    }

    @Test
    fun `observar trae la media solo con existencias y si se sabe`() = enLosDos { r ->
        r.insertarMovimiento(mov("m-1", "st-harina", 10_000, 1, coste = Cents(100)))
        r.insertarMovimiento(mov("m-2", "st-cola", 10_000, 1, TipoMovimientoStock.RECUENTO, coste = Cents(0)))
        r.insertarMovimiento(mov("m-3", "st-aceite", -1_000, 1, TipoMovimientoStock.CORRECCION, coste = Cents(450)))
        val medias = r.observar().first().associate { it.producto.id to it.costeMedio }
        assertEquals(mapOf("st-harina" to Cents(100), "st-cola" to null, "st-aceite" to null), medias)
    }

    @Test
    fun `ultimoMovimientoTs aguanta miles de productos`() = runBlocking<Unit> {
        repo.insertarMovimiento(mov("m-1", "st-harina", 1_000, 100))
        val muchos = (1..3_000).map { "no-$it" } + "st-harina"
        assertEquals(mapOf("st-harina" to 100L), repo.ultimoMovimientoTs(muchos))
    }

    /** Las mismas pruebas para el repositorio de Room y para el falso, con los tres productos dados de alta. */
    private fun enLosDos(prueba: suspend (StockRepository) -> Unit) = runBlocking<Unit> {
        val falso = FakeStock()
        listOf(harina, cocacola, aceite).forEach { falso.insertar(it) }
        prueba(repo)
        prueba(falso)
    }

    private fun mediaVisible(estado: EstadoCoste) = estado.medio?.takeIf { estado.existencias.value > 0 }

    private fun venta(id: String, producto: String, cantidad: Long, ts: Long, coste: Cents? = null) =
        mov(id, producto, -cantidad, ts, TipoMovimientoStock.VENTA, coste)

    private fun coste(id: String, producto: String, ts: Long, coste: Cents) =
        mov(id, producto, 0, ts, TipoMovimientoStock.COSTE, coste)

    /** Un `PRODUCCION` al azar: elaborado, gastado o devuelto, con [precio], a 0 o sin él. */
    private fun produccion(id: String, producto: String, cantidad: Long, ts: Long, precio: Cents, azar: Random) = mov(
        id, producto, if (azar.nextBoolean()) cantidad else -cantidad, ts, TipoMovimientoStock.PRODUCCION,
        when (azar.nextInt(4)) { 0 -> Cents(0); 1 -> null; else -> precio },
    )

    @Test
    fun `el coste actual es la media de compra y, sin existencias, la última compra`() = enLosDos { r ->
        assertNull(r.costeActual("no-existe"))
        assertEquals(Cents(95), r.costeActual("st-harina"))
        r.insertarMovimiento(mov("m-1", "st-harina", 10_000, 1, coste = Cents(100)))
        r.insertarMovimiento(mov("m-2", "st-harina", 10_000, 2, coste = Cents(200)))
        r.insertarMovimiento(venta("m-3", "st-harina", 5_000, 3))
        assertEquals(Cents(150), r.costeActual("st-harina"))
        r.insertarMovimiento(venta("m-4", "st-harina", 1_000, 4, Cents(150)))
        r.insertarMovimiento(mov("m-5", "st-harina", 14_000, 5, coste = Cents(250)))
        assertEquals(Cents(200), r.costeActual("st-harina"))
        r.insertarMovimiento(venta("m-6", "st-harina", 28_000, 6, Cents(200)))
        assertEquals(Cents(95), r.costeActual("st-harina"))
        assertEquals(Cents(60), r.costeActual("st-cola"))
    }

    @Test
    fun `el coste fijado antes de una entrada queda entre el último movimiento y ella, sea cual sea su id`() = enLosDos { r ->
        // Lo que falta desde el último movimiento hasta la hora de la entrada; en el último, el reloj ha retrocedido.
        for (desfase in listOf(60_000L, 1L, 0L, -5_000L)) {
            val e = Escenario()
            val id = "st-fijado-$desfase"
            r.insertar(cocacola.copy(id = id, nombre = "Refresco $desfase", coste = Cents(45)))
            // Contado sin nada antes: si el coste se colara delante del recuento, se perdería.
            val ultimo = e.reloj.ts - desfase
            r.insertarMovimiento(mov("zz-$desfase", id, 50_000, ultimo, TipoMovimientoStock.RECUENTO, Cents(0)))
            // Cada id va delante del anterior: el orden solo lo puede dar la hora.
            var siguiente = 9
            val ids = object : IdGenerator {
                override fun nuevo() = "a${siguiente--}$desfase"
            }
            val entrada = EntradaDeMercancia(e.tx, r, e.jornada, e.sesion, e.auditoria, e.reloj, ids)
            e.comoEncargado { entrada(id, Milesimas(24_000), Cents(60), null) }

            assertEquals("a $desfase ms", Cents(50), r.costeActual(id))
            val libro = r.movimientos(id, 50, antesDe = null)
            assertEquals(
                "a $desfase ms",
                listOf(TipoMovimientoStock.ENTRADA, TipoMovimientoStock.COSTE, TipoMovimientoStock.RECUENTO),
                libro.map { it.tipo },
            )
            assertTrue("a $desfase ms", libro[0].ts > libro[1].ts && libro[1].ts > ultimo)
            assertEquals("a $desfase ms", maxOf(e.reloj.ts, ultimo + 2), libro[0].ts)
        }
    }

    @Test
    fun `una salida a 0 conserva la media y un coste cambiado a 0 deja que no se sabe`() = enLosDos { r ->
        r.insertarMovimiento(mov("m-1", "st-harina", 10_000, 1, coste = Cents(100)))
        r.insertarMovimiento(venta("m-2", "st-harina", 1_000, 2, Cents(0)))
        assertEquals(Cents(100), r.costeActual("st-harina"))
        r.insertarMovimiento(coste("m-3", "st-harina", 3, Cents(0)))
        assertEquals(Cents(95), r.costeActual("st-harina"))
        r.insertarMovimiento(coste("m-4", "st-harina", 4, Cents(120)))
        assertEquals(Cents(120), r.costeActual("st-harina"))
    }

    @Test
    fun `con la misma hora el coste se recorre por id`() = enLosDos { r ->
        r.insertarMovimiento(mov("m-1", "st-harina", 10_000, 1, coste = Cents(100)))
        r.insertarMovimiento(mov("m-3", "st-harina", 5_000, 2, coste = Cents(200)))
        r.insertarMovimiento(venta("m-2", "st-harina", 5_000, 2, Cents(100)))
        assertEquals(Cents(150), r.costeActual("st-harina"))   // al revés daría 1,00 €

        r.insertarMovimiento(venta("m-5", "st-harina", 1_000, 3, Cents(130)))
        r.insertarMovimiento(venta("m-4", "st-harina", 1_000, 3, Cents(110)))
        assertEquals(Cents(130), r.costeActual("st-harina"))
    }

    @Test
    fun `el coste actual coincide con recorrer el libro entero, y observar da el mismo`() = enLosDos { r ->
        val azar = Random(20261222)
        val productos = listOf(harina, cocacola, aceite)
        val libro = mutableListOf<MovimientoStock>()
        var conMedia = 0
        var enNegativo = 0
        repeat(400) { n ->
            val p = productos[azar.nextInt(3)].id
            val cantidad = azar.nextLong(1, 20_000)
            // Horas repetidas y desordenadas, e ids que no siguen el orden en que se guardan.
            val id = "m-%03d".format(n * 37 % 400)
            val ts = n / 4 - azar.nextLong(0, 3)
            val precio = Cents(azar.nextLong(0, 500))
            val m = when (azar.nextInt(14)) {
                0, 1, 2 -> mov(id, p, cantidad * 3, ts, coste = precio)
                3 -> mov(id, p, cantidad, ts, TipoMovimientoStock.RECUENTO, precio)
                4 -> mov(id, p, -cantidad, ts, TipoMovimientoStock.CORRECCION, null, MotivoCorreccionStock.ERROR)
                5 -> mov(id, p, -cantidad, ts, TipoMovimientoStock.MERMA, precio)
                6 -> if (azar.nextInt(4) == 0) coste(id, p, ts, precio) else venta(id, p, cantidad, ts, Cents(0))
                7, 8, 9, 10 -> produccion(id, p, cantidad * 2, ts, precio, azar)
                else -> venta(id, p, cantidad, ts, if (n < 150) null else precio)
            }
            r.insertarMovimiento(m)
            libro += m
            if (n % 10 != 9) return@repeat
            val vistos = r.observar().first().associateBy { it.producto.id }
            for (q in productos) {
                val suyo = libro.filter { it.productoId == q.id }.sortedWith(compareBy<MovimientoStock> { it.ts }.thenBy { it.id })
                val estado = estadoCoste(EstadoCoste.VACIO, suyo)
                val esperado = costeActual(estado, q.coste)
                if (esperado != q.coste) conMedia++
                if (estado.existencias.value < 0) enNegativo++
                assertEquals("${q.id} tras $n", esperado, r.costeActual(q.id))
                assertEquals("${q.id} tras $n", ProductoConExistencias(q, estado.existencias, esperado, mediaVisible(estado)), vistos[q.id])
            }
        }
        assertTrue("$conMedia con media y $enNegativo en negativo", conMedia > 30 && enNegativo > 10)
        val conProduccion = libro.groupBy { it.productoId to it.ts }.values
            .count { ms -> ms.size > 1 && ms.any { it.tipo == TipoMovimientoStock.PRODUCCION } }
        assertTrue("solo $conProduccion empates con lotes", conProduccion > 30)
    }

    @Test
    fun `los libros que empiezan a coste 0 dan el mismo coste que recorrerlos enteros`() = enLosDos { r ->
        val azar = Random(20261223)
        val esperados = mutableMapOf<String, ProductoConExistencias>()
        var sinPrecio = 0
        var conMedia = 0
        repeat(150) { n ->
            val p = harina.copy(id = "st-$n", nombre = "Género $n", coste = Cents(1_000))
            r.insertar(p)
            // Regalos, ventas a 0 y costes cambiados a 0, con pocas horas para que haya empates; algunos, con precio al final.
            val desdePrecio = azar.nextInt(0, 16)
            val libro = List(azar.nextInt(1, 12)) { i ->
                val precio = Cents(if (i >= desdePrecio && azar.nextInt(3) > 0) azar.nextLong(1, 500) else 0)
                val cantidad = azar.nextLong(1, 10_000)
                val id = "m-$n-%02d".format(azar.nextInt(100) / 10 * 10 + i % 10) + "-$i"
                val ts = i / 3L
                when (azar.nextInt(11)) {
                    0, 1, 2 -> mov(id, p.id, cantidad, ts, coste = precio)
                    3 -> mov(id, p.id, cantidad, ts, TipoMovimientoStock.INICIAL, precio)
                    4 -> mov(id, p.id, cantidad, ts, TipoMovimientoStock.CORRECCION, null, MotivoCorreccionStock.ERROR)
                    5 -> coste(id, p.id, ts, if (azar.nextInt(3) == 0) precio else Cents(0))
                    6, 7, 8 -> produccion(id, p.id, cantidad, ts, precio, azar)
                    else -> venta(id, p.id, cantidad, ts, if (azar.nextInt(4) == 0) precio else Cents(0))
                }
            }
            libro.forEach { r.insertarMovimiento(it) }
            val estado = estadoCoste(EstadoCoste.VACIO, libro.sortedWith(compareBy<MovimientoStock> { it.ts }.thenBy { it.id }))
            val esperado = costeActual(estado, p.coste)
            if (libro.none { (it.costeUnitario?.value ?: 0) > 0 }) sinPrecio++
            if (esperado != p.coste) conMedia++
            assertEquals("libro $n", esperado, r.costeActual(p.id))
            esperados[p.id] = ProductoConExistencias(p, estado.existencias, esperado, mediaVisible(estado))
        }
        assertEquals(esperados, r.observar().first().filter { it.producto.id in esperados }.associateBy { it.producto.id })
        assertTrue("$sinPrecio sin precio y $conMedia con media", sinPrecio > 20 && conMedia > 20)
    }

    @Test
    fun `sin salida con coste se lee desde el primer precio y, sin ninguno, solo la última hora`() = runBlocking<Unit> {
        suspend fun leidos(): List<Pair<Long, Long>> {
            val pasos = db.stock().costStepsOf("st-cola")
            assertEquals(pasos, db.stock().costSteps())
            return pasos.map { it.beforeMilli to it.qtyMilli }
        }
        repo.insertarMovimiento(mov("m-1", "st-cola", 5_000, 1, TipoMovimientoStock.INICIAL, Cents(0)))
        repo.insertarMovimiento(mov("m-2", "st-cola", 1_000, 2, coste = Cents(0)))
        repo.insertarMovimiento(venta("m-3", "st-cola", 500, 3, Cents(0)))
        assertEquals(listOf(6_000L to -500L), leidos())
        repo.insertarMovimiento(mov("m-4", "st-cola", 2_000, 4, coste = Cents(70)))
        repo.insertarMovimiento(mov("m-5", "st-cola", 2_500, 5, coste = Cents(0)))
        repo.insertarMovimiento(venta("m-6", "st-cola", 100, 6, Cents(0)))
        assertEquals(listOf(5_500L to 2_000L, 7_500L to 2_500L, 10_000L to -100L), leidos())
    }

    @Test
    fun `un tipo de movimiento desconocido deja a su producto con la última compra, sin afectar a los demás`() = runBlocking<Unit> {
        repo.insertarMovimiento(mov("m-1", "st-harina", 10_000, 1, coste = Cents(100)))
        repo.insertarMovimiento(mov("m-2", "st-cola", 10_000, 1, coste = Cents(70)))
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO stock_movements (id, product_id, ts, business_date, kind, qty_milli, unit_cost_cents, by_id) VALUES " +
                "('x-1', 'st-cola', 2, '2026-11-12', 'TIPO_NUEVO', 3000, 80, 'emp-encargado')",
        )
        repo.insertarMovimiento(mov("m-3", "st-cola", 1_000, 3, coste = Cents(90)))
        assertEquals(Cents(60), repo.costeActual("st-cola"))
        val vistos = repo.observar().first().associateBy { it.producto.id }
        assertEquals(ProductoConExistencias(cocacola, Milesimas(14_000), Cents(60)), vistos["st-cola"])
        assertEquals(ProductoConExistencias(harina, Milesimas(10_000), Cents(100), Cents(100)), vistos["st-harina"])
    }

    @Test
    fun `observar reemite el coste al entrar mercancía`() = enLosDos { r ->
        r.insertarMovimiento(mov("m-1", "st-aceite", 10_000, 1, coste = Cents(400)))
        val (antes, despues) = dosEmisiones(r) { r.insertarMovimiento(mov("m-2", "st-aceite", 10_000, 2, coste = Cents(500))) }
        assertEquals(Cents(400), antes.first { it.producto.id == "st-aceite" }.costeActual)
        assertEquals(Cents(450), despues.first { it.producto.id == "st-aceite" }.costeActual)
    }

    @Test
    fun `el coste se lee solo desde la última salida con coste o el último coste cambiado`() = runBlocking<Unit> {
        /** Los movimientos leídos de un producto, cada uno como «existencias antes, cantidad». */
        suspend fun leidos(producto: String): List<Pair<Long, Long>> {
            val pasos = db.stock().costStepsOf(producto)
            assertEquals(pasos, db.stock().costSteps().filter { it.productId == producto })
            assertTrue(pasos.all { it.stockMilli == repo.existencias(producto).value })
            return pasos.map { it.beforeMilli to it.qtyMilli }
        }
        repo.insertarMovimiento(mov("m-1", "st-harina", 10_000, 1))
        repo.insertarMovimiento(venta("m-2", "st-harina", 1_000, 2))
        repo.insertarMovimiento(venta("m-3", "st-harina", 2_000, 3))
        // Sin ancla, desde el principio; de las salidas sin coste, solo la última.
        assertEquals(listOf(0L to 10_000L, 9_000L to -2_000L), leidos("st-harina"))
        repo.insertarMovimiento(venta("m-4", "st-harina", 3_000, 4, Cents(95)))
        repo.insertarMovimiento(venta("m-5", "st-harina", 500, 5, Cents(0)))
        repo.insertarMovimiento(mov("m-6", "st-harina", 1_000, 6))
        assertEquals(listOf(7_000L to -3_000L, 3_500L to 1_000L), leidos("st-harina"))
        repo.insertarMovimiento(coste("m-7", "st-harina", 7, Cents(0)))
        repo.insertarMovimiento(mov("m-8", "st-cola", 1_500, 8))
        assertEquals(listOf(4_500L to 0L), leidos("st-harina"))
        assertEquals(listOf(0L to 1_500L), leidos("st-cola"))
        assertEquals(emptyList<Pair<Long, Long>>(), leidos("st-aceite"))
    }

    // --- Lotes de elaboración propia ---

    private fun detalle(id: String, movimiento: String, producto: String, cantidad: Long, coste: Cents? = Cents(95)) =
        DetalleMovimiento(id, movimiento, producto, Milesimas(cantidad), coste)

    private fun lote(id: String, producto: String, cantidad: Long, ts: Long, coste: Cents = Cents(100)) =
        mov(id, producto, cantidad, ts, TipoMovimientoStock.PRODUCCION, coste)

    @Test
    fun `los detalles vuelven con su movimiento, en el orden en que se apuntaron`() = enLosDos { r ->
        r.insertarMovimiento(lote("l-1", "st-harina", 1_000, 1))
        r.insertarMovimiento(lote("l-2", "st-harina", 1_000, 2))
        r.insertarMovimiento(lote("l-3", "st-harina", 1_000, 3))
        // Los ids van al revés: el orden no puede salir de ellos.
        val primero = listOf(detalle("d-9", "l-1", "st-cola", -2_000, Cents(60)), detalle("d-5", "l-1", "st-aceite", -500, null))
        val segundo = listOf(detalle("d-4", "l-2", "st-aceite", -250), detalle("d-1", "l-2", "st-cola", -1_000))
        r.insertarDetalles(primero)
        r.insertarDetalles(segundo)
        assertEquals(mapOf("l-1" to primero, "l-2" to segundo), r.detalles(listOf("l-2", "l-1", "l-3", "no-existe")))
        assertEquals(mapOf("l-2" to segundo), r.detalles(listOf("l-2")))
        assertEquals(emptyMap<String, List<DetalleMovimiento>>(), r.detalles(emptyList()))
    }

    @Test
    fun `detalles aguanta miles de movimientos y no los repite`() = enLosDos { r ->
        r.insertarMovimiento(lote("l-1", "st-harina", 1_000, 1))
        val suyos = listOf(detalle("d-1", "l-1", "st-cola", -1_000))
        r.insertarDetalles(suyos)
        assertEquals(mapOf("l-1" to suyos), r.detalles(listOf("l-1") + (1..3_000).map { "no-$it" } + "l-1"))
    }

    @Test
    fun `un detalle de lote no lleva venta, línea ni formato`() = runBlocking<Unit> {
        repo.insertarMovimiento(lote("l-1", "st-harina", 1_000, 1))
        repo.insertarDetalles(listOf(detalle("d-1", "l-1", "st-cola", -1_000, Cents(60))))
        db.openHelper.readableDatabase.query(
            "SELECT sale_line_id, order_line_id, format_id, qty_milli, unit_cost_cents FROM stock_movement_details",
        ).use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertTrue((0..2).all { c.isNull(it) })
            assertEquals(-1_000L to 60L, c.getLong(3) to c.getLong(4))
        }
    }

    @Test
    fun `ultimoLote es el último positivo con detalles`() = enLosDos { r ->
        assertNull(r.ultimoLote("st-harina"))
        val bueno = lote("l-1", "st-harina", 1_000, 10)
        r.insertarMovimiento(bueno)
        assertNull("sin detalles no cuenta", r.ultimoLote("st-harina"))
        r.insertarDetalles(listOf(detalle("d-1", "l-1", "st-cola", -1_000)))
        assertEquals(bueno, r.ultimoLote("st-harina"))

        // Después: uno sin detalles, uno en negativo con ellos, una entrada con ellos y uno de otro producto.
        r.insertarMovimiento(lote("l-2", "st-harina", 1_000, 20))
        r.insertarMovimiento(lote("l-3", "st-harina", -1_000, 30))
        r.insertarMovimiento(mov("l-4", "st-harina", 1_000, 40))
        r.insertarMovimiento(lote("l-5", "st-aceite", 1_000, 50))
        r.insertarDetalles(listOf("l-3", "l-4", "l-5").map { detalle("d-$it", it, "st-cola", -1_000) })
        assertEquals(bueno, r.ultimoLote("st-harina"))

        // Manda la hora y, a igual hora, el id; no el orden en que se guardaron.
        for ((id, ts) in listOf("l-8" to 60L, "l-7" to 60L, "l-9" to 5L)) {
            r.insertarMovimiento(lote(id, "st-harina", 1_000, ts))
            r.insertarDetalles(listOf(detalle("d-$id", id, "st-cola", -1_000)))
        }
        assertEquals("l-8", r.ultimoLote("st-harina")!!.id)
    }

    @Test
    fun `el coste tras cada lote coincide con recorrer el libro entero`() = enLosDos { r ->
        val e = Escenario()
        r.insertar(ProductoStock("st-masa", "Masa", UnidadStock.KG, Cents(300), null, true, Ejemplos.T0, tipo = TipoArticulo.ELABORACION_PROPIA))
        val inicio = e.reloj.ts
        r.insertarMovimiento(mov("m-1", "st-harina", 10_000, inicio, coste = Cents(100)))
        r.insertarMovimiento(mov("m-2", "st-aceite", 5_000, inicio, coste = Cents(400)))
        // Contada con el coste puesto a mano: el primer lote tiene que fijarlo.
        r.insertarMovimiento(mov("m-3", "st-masa", 1_000, inicio, TipoMovimientoStock.RECUENTO, Cents(0)))
        val elaborar = Elaborar(e.tx, r, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)

        suspend fun comprobar(costeMasa: Long) {
            for (id in listOf("st-masa", "st-harina", "st-aceite")) {
                val libro = r.movimientos(id, 100, antesDe = null).asReversed()
                val entero = estadoCoste(EstadoCoste.VACIO, libro)
                assertEquals(id, entero, r.estadoCoste(id))
                assertEquals(id, costeActual(entero, r.producto(id)!!.coste), r.costeActual(id))
            }
            assertEquals(Cents(costeMasa), r.costeActual("st-masa"))
        }
        suspend fun lote(salen: Long, harina: Long, aceite: Long) {
            e.reloj.ts += 1_000
            e.comoEncargado {
                elaborar("st-masa", Milesimas(salen), listOf(Gasto("st-harina", Milesimas(harina)), Gasto("st-aceite", Milesimas(aceite))), null)
            }
        }
        lote(salen = 2_000, harina = 2_000, aceite = 500)       // 4,00 € en 2 kg, con 1 kg a 3,00 €
        comprobar(233)
        r.insertarMovimiento(venta("v-1", "st-masa", 500, e.reloj.ts + 10, Cents(233)))
        lote(salen = 1_000, harina = 1_000, aceite = 500)       // 3,00 € en 1 kg, con 2,5 kg a 2,33 €
        comprobar(252)
        assertEquals(Milesimas(7_000), r.existencias("st-harina"))
        assertEquals(Milesimas(3_500), r.existencias("st-masa"))
    }

    @Test
    fun `tras un lote y deshacerlo, existencias y coste son los de antes y coinciden con el libro entero`() = enLosDos { r ->
        val e = Escenario()
        r.insertar(ProductoStock("st-masa", "Masa", UnidadStock.KG, Cents(300), null, true, Ejemplos.T0, tipo = TipoArticulo.ELABORACION_PROPIA))
        val inicio = e.reloj.ts
        r.insertarMovimiento(mov("m-1", "st-harina", 10_000, inicio, coste = Cents(100)))
        r.insertarMovimiento(mov("m-2", "st-aceite", 5_000, inicio, coste = Cents(400)))
        // Contada con el coste puesto a mano: el primer lote lo fija, y ahí se queda al deshacerlo.
        r.insertarMovimiento(mov("m-3", "st-masa", 1_000, inicio, TipoMovimientoStock.RECUENTO, Cents(0)))
        val productos = listOf("st-masa", "st-harina", "st-aceite")
        val gastos = listOf(Gasto("st-harina", Milesimas(2_000)), Gasto("st-aceite", Milesimas(500)))

        suspend fun foto() = productos.map { r.existencias(it) to r.costeActual(it) }
        suspend fun comprobar() {
            for (id in productos) {
                val entero = estadoCoste(EstadoCoste.VACIO, r.movimientos(id, 100, antesDe = null).asReversed())
                assertEquals(id, entero, r.estadoCoste(id))
                assertEquals(id, costeActual(entero, r.producto(id)!!.coste), r.costeActual(id))
            }
        }
        suspend fun elaborar(salen: Long) = e.comoEncargado {
            e.reloj.ts += 1_000
            Elaborar(e.tx, r, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)("st-masa", Milesimas(salen), gastos, null)
        }
        suspend fun deshacer() = e.comoEncargado { DeshacerLote(e.tx, r, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)("st-masa") }

        // La primera vuelta fija el coste; la segunda parte de una venta. El reloj no avanza entre el lote y deshacerlo.
        for (vuelta in 1..2) {
            val antes = foto()
            val lote = elaborar(salen = 2_000)
            assertEquals(Cents(233), r.costeActual("st-masa"))   // 4,00 € en 2 kg, con 1 kg a 3,00 €
            comprobar()
            deshacer()
            assertEquals("vuelta $vuelta", antes, foto())
            comprobar()
            assertEquals(Cents(300), r.producto("st-masa")!!.coste)
            assertEquals(lote, r.ultimoLote("st-masa")!!.id)
            r.insertarMovimiento(mov("e-$vuelta", "st-masa", 500, e.reloj.ts + 10, coste = Cents(300)))
            r.insertarMovimiento(venta("v-$vuelta", "st-masa", 500, e.reloj.ts + 20, Cents(300)))
        }
    }

    @Test
    fun `deshacer sobre existencias sin coste las deja sin él, y la siguiente entrada pone el suyo a todo`() = enLosDos { r ->
        val e = Escenario()
        r.insertar(ProductoStock("st-masa", "Masa", UnidadStock.KG, Cents(0), null, true, Ejemplos.T0, tipo = TipoArticulo.ELABORACION_PROPIA))
        r.insertarMovimiento(mov("m-1", "st-harina", 10_000, e.reloj.ts, coste = Cents(100)))
        r.insertarMovimiento(mov("m-2", "st-masa", 2_000, e.reloj.ts, TipoMovimientoStock.RECUENTO, Cents(0)))
        suspend fun comprobar(existencias: Long, medio: Cents?, ultimo: Long) {
            val estado = EstadoCoste(Milesimas(existencias), medio)
            assertEquals(estado, r.estadoCoste("st-masa"))
            assertEquals(estado, estadoCoste(EstadoCoste.VACIO, r.movimientos("st-masa", 100, antesDe = null).asReversed()))
            assertEquals(Cents(ultimo), r.producto("st-masa")!!.coste)
            assertEquals(medio ?: Cents(ultimo), r.costeActual("st-masa"))
        }
        // Dos veces: el `COSTE` a 0 de la primera no estorba a la segunda.
        repeat(2) {
            e.reloj.ts += 1_000
            e.comoEncargado {
                Elaborar(e.tx, r, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(
                    "st-masa", Milesimas(1_000), listOf(Gasto("st-harina", Milesimas(2_000))), null,
                )
            }
            comprobar(3_000, Cents(200), 200)
            e.comoEncargado { DeshacerLote(e.tx, r, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)("st-masa") }
            comprobar(2_000, null, 0)
        }
        e.reloj.ts += 1_000
        e.comoEncargado {
            EntradaDeMercancia(e.tx, r, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)("st-masa", Milesimas(1_000), Cents(350), null)
        }
        comprobar(3_000, Cents(350), 350)
    }

    @Test
    fun `si falla el Registro, en Room no queda nada del lote`() = runBlocking<Unit> {
        val e = Escenario()
        repo.insertar(ProductoStock("st-masa", "Masa", UnidadStock.KG, Cents(0), null, true, Ejemplos.T0, tipo = TipoArticulo.ELABORACION_PROPIA))
        val roto = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) = throw IllegalStateException("disco lleno")
        }
        fun filas(tabla: String) = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $tabla").use { c -> c.moveToFirst(); c.getInt(0) }
        suspend fun lote(auditoria: AuditLog) = e.comoEncargado {
            Elaborar(RoomTransaccion(db), repo, e.jornada, e.sesion, auditoria, e.reloj, e.ids)(
                "st-masa", Milesimas(1_000), listOf(Gasto("st-harina", Milesimas(1_000))), null,
            )
        }
        esperaError<IllegalStateException> { lote(roto) }
        assertEquals(0 to 0, filas("stock_movements") to filas("stock_movement_details"))
        assertEquals(Cents(0), repo.producto("st-masa")!!.coste)
        lote(e.auditoria)
        assertEquals(2 to 1, filas("stock_movements") to filas("stock_movement_details"))
        assertEquals(Cents(95), repo.producto("st-masa")!!.coste)
    }

    @Test
    fun `el DAO de los detalles solo inserta y lee`() {
        val metodos = StockMovementDetailDao::class.java.declaredMethods.map { it.name }.toSet()
        assertEquals(setOf("insertDetails", "detailsOf", "lastBatch"), metodos)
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
