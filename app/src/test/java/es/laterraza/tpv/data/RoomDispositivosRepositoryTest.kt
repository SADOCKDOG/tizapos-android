package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomDispositivosRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.personal.Dispositivo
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
class RoomDispositivosRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomDispositivosRepository

    @Before
    fun preparar() = runTest {
        db = baseEnMemoria()
        cargarFixture(db)
        repo = RoomDispositivosRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `alta, token, contacto, revocación y orden`() = runTest {
        val a = Dispositivo("dev-a", "Móvil A", "emp-encargado", Ejemplos.T0)
        val b = Dispositivo("dev-b", "Móvil B", "emp-encargado", Ejemplos.T0 + 1)
        repo.insertar(a, "hash-a")
        repo.insertar(b, "hash-b")
        assertEquals("dev-b", repo.porTokenHash("hash-b")!!.id)
        assertNull(repo.porTokenHash("otro"))
        repo.tocar("dev-a", Ejemplos.T0 + 50)
        assertEquals(Ejemplos.T0 + 50, repo.dispositivo("dev-a")!!.ultimoContactoTs)
        repo.actualizar(repo.dispositivo("dev-a")!!.copy(revocadoTs = Ejemplos.T0 + 60))
        assertEquals(listOf("dev-b", "dev-a"), repo.observar().first().map { it.id })
    }
}
