package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los escandallos contra Room: sustituir el de un formato, quién usa un producto de stock y la escucha. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomEscandallosTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomEscandallosRepository

    private val cerveza = ProductoStock("st-cerveza", "Cerveza", UnidadStock.L, Cents(120), null, true, Ejemplos.T0)
    private val lechuga = ProductoStock("st-lechuga", "Lechuga", UnidadStock.UD, Cents(60), null, true, Ejemplos.T0)
    private val aceite = ProductoStock("st-aceite", "Aceite", UnidadStock.L, Cents(450), null, true, Ejemplos.T0)

    private fun linea(producto: ProductoStock, milesimas: Long) = LineaEscandallo(producto.id, Milesimas(milesimas))

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        cargarFixture(db)
        val stock = RoomStockRepository(db)
        listOf(cerveza, lechuga, aceite).forEach { stock.insertar(it) }
        repo = RoomEscandallosRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `sin escandallos no hay nada`() = runBlocking<Unit> {
        assertEquals(emptyList<LineaEscandallo>(), repo.escandallo("fmt-cana"))
        assertEquals(emptyMap<String, List<LineaEscandallo>>(), repo.todos())
        assertEquals(emptyList<String>(), repo.formatosQueUsan("st-cerveza"))
    }

    @Test
    fun `guardar sustituye el escandallo entero del formato y respeta el orden`() = runBlocking<Unit> {
        repo.guardar("fmt-ensalada", listOf(linea(lechuga, 1_000), linea(aceite, 15)))
        repo.guardar("fmt-cana", listOf(linea(cerveza, 200)))

        repo.guardar("fmt-ensalada", listOf(linea(aceite, 20)))

        assertEquals(listOf(linea(aceite, 20)), repo.escandallo("fmt-ensalada"))
        assertEquals(listOf(linea(cerveza, 200)), repo.escandallo("fmt-cana"))
        assertEquals(
            mapOf("fmt-cana" to listOf(linea(cerveza, 200)), "fmt-ensalada" to listOf(linea(aceite, 20))),
            repo.todos(),
        )

        repo.guardar("fmt-ensalada", listOf(linea(aceite, 10), linea(lechuga, 2_000)))
        assertEquals(listOf(linea(aceite, 10), linea(lechuga, 2_000)), repo.escandallo("fmt-ensalada"))
    }

    @Test
    fun `guardar vacío quita el escandallo`() = runBlocking<Unit> {
        repo.guardar("fmt-cana", listOf(linea(cerveza, 200)))
        repo.guardar("fmt-cana", emptyList())
        assertEquals(emptyList<LineaEscandallo>(), repo.escandallo("fmt-cana"))
        assertTrue(repo.todos().isEmpty())
    }

    @Test
    fun `formatosQueUsan devuelve los formatos cuyo escandallo lleva el producto`() = runBlocking<Unit> {
        repo.guardar("fmt-ensalada", listOf(linea(lechuga, 1_000), linea(aceite, 15)))
        repo.guardar("fmt-secreto-plato", listOf(linea(aceite, 10)))
        repo.guardar("fmt-cana", listOf(linea(cerveza, 200)))

        assertEquals(listOf("fmt-ensalada", "fmt-secreto-plato"), repo.formatosQueUsan("st-aceite"))
        assertEquals(listOf("fmt-ensalada"), repo.formatosQueUsan("st-lechuga"))
        assertEquals(listOf("fmt-cana"), repo.formatosQueUsan("st-cerveza"))

        repo.guardar("fmt-secreto-plato", emptyList())
        assertEquals(listOf("fmt-ensalada"), repo.formatosQueUsan("st-aceite"))
    }

    @Test
    fun `observar reemite al guardar`() = runBlocking<Unit> {
        val (antes, despues) = coroutineScope {
            val recibidas = MutableStateFlow<List<Map<String, List<LineaEscandallo>>>>(emptyList())
            val escucha = launch { repo.observar().collect { m -> recibidas.value = recibidas.value + listOf(m) } }
            withTimeout(5_000) { recibidas.first { it.isNotEmpty() } }
            repo.guardar("fmt-cana", listOf(linea(cerveza, 200)))
            val dos = withTimeout(5_000) { recibidas.first { it.size >= 2 } }
            escucha.cancel()
            dos[0] to dos[1]
        }
        assertEquals(emptyMap<String, List<LineaEscandallo>>(), antes)
        assertEquals(mapOf("fmt-cana" to listOf(linea(cerveza, 200))), despues)
    }
}
