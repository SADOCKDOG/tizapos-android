package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomNumerosOperacionRepository
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.ReferenciaOperacion
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los números de operación contra Room: solo se insertan, se leen por origen y por id, ordenados por ts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomNumerosOperacionTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomNumerosOperacionRepository

    private fun ref(id: String, origen: OrigenCobroTarjeta, origenId: String, numero: String?, ts: Long) =
        ReferenciaOperacion(id, origen, origenId, numero, ts, "emp-paco")

    @Before
    fun abrir() {
        db = baseEnMemoria()
        repo = RoomNumerosOperacionRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `sin filas devuelve vacío`() = runBlocking<Unit> {
        assertEquals(emptyList<ReferenciaOperacion>(), repo.de(OrigenCobroTarjeta.SALE, "venta-1"))
        assertEquals(emptyMap<String, List<ReferenciaOperacion>>(), repo.deVarios(OrigenCobroTarjeta.SALE, listOf("venta-1")))
    }

    @Test
    fun `de devuelve las filas de un origen ordenadas por ts, con todos sus campos`() = runBlocking<Unit> {
        val tarde = ref("r-2", OrigenCobroTarjeta.SALE, "venta-1", "123456", 2_000)
        val pronto = ref("r-1", OrigenCobroTarjeta.SALE, "venta-1", null, 1_000)
        repo.insertar(tarde)
        repo.insertar(pronto)
        repo.insertar(ref("r-3", OrigenCobroTarjeta.FIADO_PAYMENT, "venta-1", "999", 1_500))
        repo.insertar(ref("r-4", OrigenCobroTarjeta.SALE, "venta-2", "555", 1_200))

        assertEquals(listOf(pronto, tarde), repo.de(OrigenCobroTarjeta.SALE, "venta-1"))
        assertEquals(listOf("r-3"), repo.de(OrigenCobroTarjeta.FIADO_PAYMENT, "venta-1").map { it.id })
    }

    @Test
    fun `deVarios agrupa por id y omite los que no tienen filas`() = runBlocking<Unit> {
        repo.insertar(ref("r-1", OrigenCobroTarjeta.SALE, "venta-1", "111", 2_000))
        repo.insertar(ref("r-2", OrigenCobroTarjeta.SALE, "venta-1", "222", 1_000))
        repo.insertar(ref("r-3", OrigenCobroTarjeta.SALE, "venta-2", null, 1_000))
        repo.insertar(ref("r-4", OrigenCobroTarjeta.FIADO_PAYMENT, "venta-3", "444", 1_000))

        val r = repo.deVarios(OrigenCobroTarjeta.SALE, listOf("venta-1", "venta-2", "venta-3", "venta-4"))
        assertEquals(setOf("venta-1", "venta-2"), r.keys)
        assertEquals(listOf("r-2", "r-1"), r.getValue("venta-1").map { it.id })
        assertEquals(listOf("r-3"), r.getValue("venta-2").map { it.id })
    }

    @Test
    fun `deVarios con una lista vacía no consulta nada`() = runBlocking<Unit> {
        assertEquals(emptyMap<String, List<ReferenciaOperacion>>(), repo.deVarios(OrigenCobroTarjeta.SALE, emptyList()))
    }

    @Test(expected = Exception::class)
    fun `un id repetido se rechaza, no se sobrescribe`() = runBlocking<Unit> {
        repo.insertar(ref("r-1", OrigenCobroTarjeta.SALE, "venta-1", "111", 1_000))
        repo.insertar(ref("r-1", OrigenCobroTarjeta.SALE, "venta-1", "222", 2_000))
    }
}
