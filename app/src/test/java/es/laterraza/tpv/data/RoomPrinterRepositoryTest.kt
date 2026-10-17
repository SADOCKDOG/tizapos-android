package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomPrinterRepository
import es.laterraza.tpv.domain.impresion.Impresora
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
class RoomPrinterRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomPrinterRepository

    private val barra = Impresora("imp-barra", "Barra", "192.168.1.50", 9100, 48, tieneCajon = true, activa = true, creadaTs = 1L)
    private val cocina = Impresora("imp-cocina", "Cocina", "192.168.1.51", 9100, 40, tieneCajon = false, activa = true, creadaTs = 2L)

    @Before
    fun abrir() {
        db = baseEnMemoria()
        repo = RoomPrinterRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `guarda y devuelve la impresora tal cual`() = runBlocking<Unit> {
        repo.insertar(barra)
        assertEquals(barra, repo.impresora("imp-barra"))
        assertNull(repo.impresora("no-existe"))
    }

    @Test
    fun `las activas primero y por nombre`() = runBlocking<Unit> {
        repo.insertar(cocina)
        repo.insertar(barra.copy(activa = false))
        repo.insertar(barra.copy(id = "imp-aux", nombre = "Auxiliar", host = "192.168.1.52"))
        assertEquals(listOf("Auxiliar", "Cocina", "Barra"), repo.todas().map { it.nombre })
        assertEquals(listOf("Auxiliar", "Cocina", "Barra"), repo.observar().first().map { it.nombre })
    }

    @Test
    fun `actualizar cambia los datos y la baja no borra`() = runBlocking<Unit> {
        repo.insertar(barra)
        repo.actualizar(barra.copy(nombre = "Barra nueva", puerto = 9101, activa = false))
        assertEquals(barra.copy(nombre = "Barra nueva", puerto = 9101, activa = false), repo.impresora("imp-barra"))
        assertEquals(1, repo.todas().size)
    }

    @Test
    fun `dice qué puestos la usan, de principal o de respaldo`() = runBlocking<Unit> {
        cargarFixture(db)
        repo.insertar(barra)
        db.openHelper.writableDatabase.execSQL("UPDATE prep_stations SET printer_id = 'imp-barra' WHERE id = 'puesto-barra'")
        db.openHelper.writableDatabase.execSQL("UPDATE prep_stations SET backup_printer_id = 'imp-barra' WHERE id = 'puesto-cocina'")
        assertEquals(listOf("Barra", "Cocina"), repo.puestosQueUsan("imp-barra"))
        assertEquals(emptyList<String>(), repo.puestosQueUsan("imp-cocina"))
    }
}
