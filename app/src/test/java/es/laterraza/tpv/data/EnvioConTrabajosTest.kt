package es.laterraza.tpv.data

import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.application.personal.QuienOpera
import android.app.Application
import android.database.sqlite.SQLiteFullException
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.cuenta.EditorCuenta
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EnvioConTrabajosTest {

    private lateinit var db: PosDatabase
    private lateinit var cuentas: RoomOrderRepository

    @Before
    fun preparar() = runTest {
        db = baseEnMemoria()
        cargarFixture(db)
        cuentas = RoomOrderRepository(db, FakeReloj())
        val cuenta = Ejemplos.mesaI1()
        cuentas.insertar(cuenta)
        cuentas.actualizar(cuenta.anadirLinea(Ejemplos.linea(Ejemplos.ENSALADA, id = "l-ensalada")), 0)
    }

    @After
    fun cerrar() = db.close()

    private fun enviar(trabajos: PrintJobRepository) = EnviarComanda(
        EditorCuenta(RoomTransaccion(db), cuentas, trabajos, FakeIds("pj"), ExigirSinCobroTarjeta(RoomIntentosCobroRepository(db))),
        RoomCatalogRepository(db), FakeReloj(), FakeIds(), QuienOpera { Ejemplos.ACTOR },
    )

    @Test
    fun `insertar una cuenta con un id ya usado da IdRepetido y no toca la existente`() = runTest {
        val otra = Ejemplos.mesaI1()
        try {
            cuentas.insertar(otra)
            org.junit.Assert.fail()
        } catch (e: es.laterraza.tpv.domain.cuenta.ErrorCuenta.IdRepetido) {
            assertEquals("cuenta-1", e.id)
        }
        assertEquals(1, cuentas.cuenta("cuenta-1")!!.lineas.size)
    }

    @Test
    fun `al enviar queda un trabajo por comanda`() = runTest {
        val c = cuentas.cuenta("cuenta-1")!!
        enviar(RoomPrintJobRepository(db))(c.id, c.version)
        val tickets = db.orders().ticketsOf(c.id)
        val pendientes = RoomPrintJobRepository(db).pendientes()
        assertEquals(tickets.map { it.id }.toSet(), pendientes.map { it.origenId }.toSet())
        assertEquals(1, pendientes.size)
    }

    @Test
    fun `si no se puede guardar el trabajo no se envía nada`() = runTest {
        val c = cuentas.cuenta("cuenta-1")!!
        val roto = object : PrintJobRepository by RoomPrintJobRepository(db) {
            override suspend fun insertar(trabajos: List<TrabajoImpresion>) = throw SQLiteFullException("disco lleno")
        }
        esperaError<SQLiteFullException> { enviar(roto)(c.id, c.version) }
        assertEquals(c.version, cuentas.cuenta(c.id)!!.version)
        assertTrue(db.orders().ticketsOf(c.id).isEmpty())
    }
}
