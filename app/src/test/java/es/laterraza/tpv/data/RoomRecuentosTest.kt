package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomRecuentosRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.inventario.EstadoRecuento
import es.laterraza.tpv.domain.inventario.LineaRecuento
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.Recuento
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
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

/** Los recuentos contra Room: el abierto, el borrador de líneas, cerrar una sola vez y lo cerrado, inalterable. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomRecuentosTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomRecuentosRepository

    private val harina = ProductoStock("st-harina", "Harina", UnidadStock.KG, Cents(95), null, true, Ejemplos.T0)
    private val cola = ProductoStock("st-cola", "Coca-Cola", UnidadStock.UD, Cents(60), null, true, Ejemplos.T0)

    private fun recuento(id: String = "rec-1") =
        Recuento(id, EstadoRecuento.ABIERTO, 1_000, "emp-encargado", null, null, LocalDate.of(2026, 11, 20))

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        RoomStockRepository(db).apply {
            insertar(harina)
            insertar(cola)
        }
        repo = RoomRecuentosRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `sin recuentos no hay abierto ni confirmados`() = runBlocking<Unit> {
        assertNull(repo.abierto())
        assertNull(repo.recuento("rec-1"))
        assertEquals(emptyList<Recuento>(), repo.confirmados())
        assertEquals(emptyList<LineaRecuento>(), repo.lineas("rec-1"))
    }

    @Test
    fun `inserta y lee el recuento abierto con todos sus campos`() = runBlocking<Unit> {
        repo.insertar(recuento())
        assertEquals(recuento(), repo.abierto())
        assertEquals(recuento(), repo.recuento("rec-1"))
        assertEquals(emptyList<Recuento>(), repo.confirmados())
    }

    @Test
    fun `guardar una línea dos veces sobrescribe y no duplica`() = runBlocking<Unit> {
        repo.insertar(recuento())
        repo.guardarLinea(LineaRecuento("rec-1", "st-harina", Milesimas(4_000), 2_000))
        repo.guardarLinea(LineaRecuento("rec-1", "st-harina", Milesimas(5_500), 3_000))
        repo.guardarLinea(LineaRecuento("rec-1", "st-cola", null, null))
        assertEquals(
            listOf(
                LineaRecuento("rec-1", "st-cola", null, null),
                LineaRecuento("rec-1", "st-harina", Milesimas(5_500), 3_000),
            ),
            repo.lineas("rec-1").sortedBy { it.productoId },
        )
    }

    @Test
    fun `una línea guarda su teórico y su coste`() = runBlocking<Unit> {
        repo.insertar(recuento())
        val l = LineaRecuento("rec-1", "st-harina", Milesimas(4_000), 2_000, Milesimas(5_000), Cents(95))
        repo.guardarLinea(l)
        assertEquals(listOf(l), repo.lineas("rec-1"))
    }

    @Test
    fun `cerrar pasa a confirmado una vez y la segunda devuelve false`() = runBlocking<Unit> {
        repo.insertar(recuento())
        assertTrue(repo.cerrar("rec-1", EstadoRecuento.CONFIRMADO, 9_000, "emp-encargado"))
        assertFalse(repo.cerrar("rec-1", EstadoRecuento.DESCARTADO, 9_500, "emp-otro"))
        val cerrado = recuento().copy(estado = EstadoRecuento.CONFIRMADO, cerradoTs = 9_000, cerradoPor = "emp-encargado")
        assertEquals(cerrado, repo.recuento("rec-1"))
        assertNull(repo.abierto())
        assertEquals(listOf(cerrado), repo.confirmados())
    }

    @Test
    fun `descartar deja el recuento descartado y fuera de los confirmados`() = runBlocking<Unit> {
        repo.insertar(recuento())
        assertTrue(repo.cerrar("rec-1", EstadoRecuento.DESCARTADO, 9_000, "emp-encargado"))
        assertEquals(EstadoRecuento.DESCARTADO, repo.recuento("rec-1")!!.estado)
        assertNull(repo.abierto())
        assertEquals(emptyList<Recuento>(), repo.confirmados())
    }

    @Test
    fun `cerrar un recuento que no existe devuelve false`() = runBlocking<Unit> {
        assertFalse(repo.cerrar("no-existe", EstadoRecuento.CONFIRMADO, 9_000, "emp-encargado"))
    }

    @Test
    fun `guardar una línea en un recuento cerrado no cambia nada`() = runBlocking<Unit> {
        repo.insertar(recuento())
        repo.guardarLinea(LineaRecuento("rec-1", "st-harina", Milesimas(4_000), 2_000))
        repo.cerrar("rec-1", EstadoRecuento.CONFIRMADO, 9_000, "emp-encargado")

        repo.guardarLinea(LineaRecuento("rec-1", "st-harina", Milesimas(9_999), 9_500))
        repo.guardarLinea(LineaRecuento("rec-1", "st-cola", Milesimas(1_000), 9_500))

        assertEquals(listOf(LineaRecuento("rec-1", "st-harina", Milesimas(4_000), 2_000)), repo.lineas("rec-1"))
    }

    @Test
    fun `los confirmados salen del más reciente al más antiguo`() = runBlocking<Unit> {
        repo.insertar(recuento("rec-1"))
        repo.cerrar("rec-1", EstadoRecuento.CONFIRMADO, 5_000, "emp-encargado")
        repo.insertar(recuento("rec-2").copy(empezadoTs = 6_000))
        repo.cerrar("rec-2", EstadoRecuento.CONFIRMADO, 8_000, "emp-encargado")
        repo.insertar(recuento("rec-3").copy(empezadoTs = 9_000))
        assertEquals(listOf("rec-2", "rec-1"), repo.confirmados().map { it.id })
        assertEquals("rec-3", repo.abierto()!!.id)
    }
}
