package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomGestionCartaRepository
import es.laterraza.tpv.domain.Ejemplos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PuestosGestionRoomTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomGestionCartaRepository

    @Before
    fun preparar() = runTest {
        db = baseEnMemoria()
        cargarFixture(db)
        repo = RoomGestionCartaRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `guardar las impresoras de un puesto se ve al observar`() = runTest {
        repo.cambiarImpresorasPuesto(Ejemplos.COCINA.id, "imp-a", "imp-b")
        val p = repo.observar().first().puestos.single { it.id == Ejemplos.COCINA.id }
        assertEquals("imp-a", p.impresoraId)
        assertEquals("imp-b", p.respaldoId)
        repo.cambiarImpresorasPuesto(Ejemplos.COCINA.id, null, null)
        assertNull(repo.carta().puestos.single { it.id == Ejemplos.COCINA.id }.impresoraId)
    }
}
