package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.domain.Ejemplos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
class RoomEmisorRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomEmisorRepository

    @Before
    fun abrir() {
        db = baseEnMemoria()
        repo = RoomEmisorRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `sin versiones no hay emisor vigente`() = runBlocking<Unit> {
        assertNull(repo.vigente())
        assertNull(repo.observar().first())
    }

    @Test
    fun `el vigente es la versión más reciente y las anteriores se siguen leyendo por id`() = runBlocking<Unit> {
        val a = Ejemplos.EMISOR
        val b = a.copy(id = "emisor-2", nombreComercial = null, telefono = null, ts = a.ts + 1)
        repo.insertar(a)
        repo.insertar(b)
        assertEquals(b, repo.vigente())
        assertEquals(b, repo.observar().first())
        assertEquals(a, repo.emisor("emisor-1"))
        assertNull(repo.emisor("no-existe"))
    }
}
