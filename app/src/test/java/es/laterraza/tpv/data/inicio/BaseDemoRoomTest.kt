package es.laterraza.tpv.data.inicio

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.FakeRestauracion
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Con la base en su fichero de verdad, sin cifrar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BaseDemoRoomTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val restauracion = FakeRestauracion()
    private val fichero get() = app.getDatabasePath(PosDatabase.NOMBRE_BASE)
    private var db = abrir()

    private fun abrir() = Room.databaseBuilder(app, PosDatabase::class.java, PosDatabase.NOMBRE_BASE).addCallback(PosDatabase.ESTADO_INICIAL).build()

    @After
    fun cerrar() = db.close()

    private val orden get() = ordenDeBorrar(app)
    private var olvidados = 0
    private val olvidarPin: () -> Unit = { olvidados++ }
    private fun restos() = fichero.parentFile!!.listFiles().orEmpty().map { it.name }.filter { it.startsWith(PosDatabase.NOMBRE_BASE) && !it.endsWith(".lck") }

    @Test
    fun `da la orden, reinicia, y al arrancar no queda nada del ejemplo`() = runBlocking<Unit> {
        RoomAjustesRepository(db).guardar(Ajuste.DEMO, "1")

        BaseDemoRoom(app, db, restauracion).borrarYReiniciar()
        assertEquals(1, restauracion.reinicios)
        assertTrue("con la app en marcha no se borra", fichero.exists())
        db.close()

        assertTrue(borrarDemoAlArrancar(fichero, orden, olvidarPin))
        assertEquals(emptyList<String>(), restos())
        assertFalse(orden.exists())
        db = abrir()
        assertEquals(null, RoomAjustesRepository(db).valor(Ajuste.DEMO))
    }

    @Test
    fun `una base que no es la del ejemplo no recibe la orden y sigue abierta`() = runBlocking<Unit> {
        val ajustes = RoomAjustesRepository(db)
        ajustes.guardar(Ajuste.FONDO_FIJO_CENTS, "10000")
        for (valor in listOf(null, "0", "true")) {
            valor?.let { ajustes.guardar(Ajuste.DEMO, it) }
            assertThrows(ErrorCuenta.TransicionInvalida::class.java) { runBlocking { BaseDemoRoom(app, db, restauracion).borrarYReiniciar() } }
        }

        assertFalse(orden.exists())
        assertEquals(0, restauracion.reinicios)
        assertEquals("10000", ajustes.valor(Ajuste.FONDO_FIJO_CENTS))
    }

    private fun baseDePapel(): Pair<File, List<File>> {
        val base = File(carpeta.newFolder(), "terraza.db").also { it.writeText("base") }
        return base to listOf("-journal", "-wal", "-shm").map { File(base.path + it).also(File::createNewFile) }
    }

    @Test
    fun `sin la orden no se toca nada`() {
        val (base, resto) = baseDePapel()
        assertFalse(borrarDemoAlArrancar(base, File(carpeta.root, "orden"), olvidarPin))
        assertTrue((resto + base).all(File::exists))
    }

    @Test
    fun `si no se puede apartar, se queda entera y se olvida la orden`() {
        val (base, resto) = baseDePapel()
        val orden = carpeta.newFile("orden")
        assertThrows(IOException::class.java) { borrarDemoAlArrancar(base, orden, olvidarPin) { _, _ -> false } }
        assertTrue((resto + base).all(File::exists))
        assertFalse(orden.exists())
        assertEquals(0, olvidados)
    }

    @Test
    fun `si no se puede olvidar el PIN, la orden sigue y se repite`() {
        val (base, _) = baseDePapel()
        val orden = carpeta.newFile("orden")
        assertThrows(IllegalStateException::class.java) { borrarDemoAlArrancar(base, orden, { throw IllegalStateException("sin sitio") }) }
        assertTrue(orden.exists())

        assertTrue(borrarDemoAlArrancar(base, orden, olvidarPin))
        assertEquals(1, olvidados)
        assertFalse(orden.exists())
    }

    @Test
    fun `cortado tras apartarla, el siguiente arranque termina`() {
        val (base, resto) = baseDePapel()
        val orden = carpeta.newFile("orden")
        assertTrue(base.renameTo(File(base.path + ".borrar")))

        assertTrue(borrarDemoAlArrancar(base, orden, olvidarPin))
        assertEquals(emptyList<File>(), base.parentFile!!.listFiles().orEmpty().toList())
        assertFalse(resto.any(File::exists))
        assertFalse(orden.exists())
        // La base nueva ya no corre peligro.
        base.writeText("nueva")
        assertFalse(borrarDemoAlArrancar(base, orden, olvidarPin))
        assertEquals("nueva", base.readText())
    }
}
