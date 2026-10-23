package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.LineaComanda
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.LineaPapel
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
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
class RoomPrintJobRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomPrintJobRepository

    @Before
    fun preparar() = runTest {
        db = baseEnMemoria()
        cargarFixture(db)
        repo = RoomPrintJobRepository(db)
        val cuentas = RoomOrderRepository(db, FakeReloj())
        val cuenta = Ejemplos.mesaI1()
        cuentas.insertar(cuenta)
        val ensalada = Ejemplos.linea(Ejemplos.ENSALADA, id = "l-ensalada")
        cuentas.actualizar(cuenta.anadirLinea(ensalada), 0)
        val comanda = ComandaPuesto(
            "c1", cuenta.id, Ejemplos.COCINA.id, TipoComanda.COMANDA, Ejemplos.T0, Ejemplos.ACTOR.empleadoId,
            listOf(LineaComanda.de(ensalada)),
        )
        cuentas.insertarComandas(listOf(comanda))
    }

    @After
    fun cerrar() = db.close()

    private fun trabajo(id: String, creado: Long = Ejemplos.T0, origen: String = "c1") = TrabajoImpresion(
        id = id, tipo = TipoTrabajo.COMANDA, origenId = origen, puestoId = Ejemplos.COCINA.id,
        siguienteIntentoTs = creado, creadoTs = creado, creadoPor = Ejemplos.ACTOR.empleadoId,
    )

    @Test
    fun `ida y vuelta y solo los pendientes en orden`() = runTest {
        val a = trabajo("pj-b", Ejemplos.T0 + 1)
        val b = trabajo("pj-a", Ejemplos.T0 + 1)
        val c = trabajo("pj-c")
        repo.insertar(listOf(a, b, c))
        val fallado = c.trasFallo("No conecta", Ejemplos.T0).copy(desviado = true, esCopia = true)
        repo.actualizar(fallado)
        assertEquals(listOf(fallado, a, b), repo.pendientes())
        repo.actualizar(a.impreso("imp-cocina", Ejemplos.T0 + 9))
        assertEquals(listOf("pj-c", "pj-a"), repo.pendientes().map { it.id })
        assertEquals(listOf("pj-c", "pj-a"), repo.observarPendientes().first().map { it.id })
        assertEquals(EstadoTrabajo.IMPRESO, db.printJobs().byId("pj-b")!!.status.let(EstadoTrabajo::valueOf))
    }

    @Test
    fun `a igual hora salen en el orden en que se insertaron`() = runTest {
        val b = trabajo("pj-b", Ejemplos.T0)
        val a = trabajo("pj-a", Ejemplos.T0)
        repo.insertar(listOf(b, a))
        assertEquals(listOf("pj-b", "pj-a"), repo.pendientes().map { it.id })
    }

    @Test
    fun `observarDe da los trabajos de un origen`() = runTest {
        repo.insertar(
            listOf(trabajo("pj-1", origen = "venta-1"), trabajo("pj-2", origen = "venta-2"), trabajo("pj-3", origen = "venta-1")),
        )
        assertEquals(listOf("pj-1", "pj-3"), repo.observarDe("venta-1").first().map { it.id })
    }

    @Test
    fun `la comanda lleva el nombre de la mesa de cuando se abrio la cuenta`() = runTest {
        db.openHelper.writableDatabase.execSQL("UPDATE tables SET name='I9' WHERE id='mesa-i1'")
        assertEquals("I1", repo.datosComanda("c1")!!.mesa)
    }

    @Test
    fun `datos de la comanda`() = runTest {
        val d = repo.datosComanda("c1")!!
        assertEquals(TipoComanda.COMANDA, d.tipo)
        assertEquals("Cocina", d.puesto)
        assertEquals(1, d.numero)
        assertEquals(Ejemplos.T0, d.ts)
        assertEquals("I1", d.mesa)
        assertEquals(2, d.comensales)
        assertEquals("Encargado", d.camarero)
        assertEquals(listOf(LineaPapel("Primeros", 2, "Ensalada mixta", "Unidad", 1, nota = null, marchadaTs = null)), d.lineas)
        assertNull(repo.datosComanda("no-existe"))
    }

    @Test
    fun `marcar la comanda impresa no pisa la primera hora`() = runTest {
        repo.marcarComandaImpresa("c1", Ejemplos.T0 + 5)
        repo.marcarComandaImpresa("c1", Ejemplos.T0 + 9)
        assertEquals(Ejemplos.T0 + 5, db.orders().ticketsOf("cuenta-1").single().printedTs)
    }

    @Test
    fun `los fallidos de un día y desde una hora, por orden`() = runTest {
        val dia = 86_400_000L
        repo.insertar(
            listOf(
                trabajo("pj-1").copy(estado = EstadoTrabajo.FALLIDO),
                trabajo("pj-2", Ejemplos.T0 + 1),
                trabajo("pj-3", Ejemplos.T0 - 1).copy(estado = EstadoTrabajo.FALLIDO),
                trabajo("pj-4", Ejemplos.T0 + dia).copy(estado = EstadoTrabajo.FALLIDO),
            ),
        )
        assertEquals(listOf("pj-3", "pj-1"), repo.fallidosEntre(Ejemplos.T0 - 1, Ejemplos.T0 + dia).map { it.id })
        assertEquals(listOf("pj-1", "pj-4"), repo.observarFallidosDesde(Ejemplos.T0).first().map { it.id })
    }
}
