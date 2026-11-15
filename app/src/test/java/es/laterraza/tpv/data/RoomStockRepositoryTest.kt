package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.inventario.ProductoConExistencias
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.StockMovementDao
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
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
        assertEquals(listOf(correccion), repo.movimientos("st-harina"))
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
        // Con la misma hora, el que se guardó después va antes.
        repo.insertarMovimiento(mov("m-d", "st-harina", 1_000, Ejemplos.T0 + 5_000))
        repo.insertarMovimiento(mov("m-otro", "st-cola", 1_000, Ejemplos.T0 + 9_000))

        assertEquals(listOf("m-d", "m-c", "m-b", "m-a"), repo.movimientos("st-harina").map { it.id })
    }

    @Test
    fun `el DAO de movimientos solo inserta y lee`() {
        val metodos = StockMovementDao::class.java.declaredMethods.map { it.name }.toSet()
        assertEquals(setOf("insertMovement", "movements", "stockOf"), metodos)

        // Room guarda sus anotaciones solo en el bytecode: se mira además el código del DAO.
        val fuente = File("src/main/java/es/laterraza/tpv/data/db/StockEntities.kt").readText()
        val dao = fuente.substringAfter("interface StockMovementDao")
        assertTrue("No encuentro el DAO de movimientos", dao.length < fuente.length)
        val prohibido = Regex("""@Update\b|@Delete\b|@Upsert\b|UPDATE\s|DELETE\s|REPLACE""", RegexOption.IGNORE_CASE)
        assertTrue("El DAO de movimientos edita o borra: ${prohibido.find(dao)?.value}", !prohibido.containsMatchIn(dao))
    }
}
