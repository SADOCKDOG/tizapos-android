package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.FakeAlmacenPin
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.caja.AbrirTurno
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.tarjeta.CerrarConTarjeta
import es.laterraza.tpv.application.tarjeta.CobrosTarjeta
import es.laterraza.tpv.application.tarjeta.ConfigDatafono
import es.laterraza.tpv.application.tarjeta.EsperasDatafono
import es.laterraza.tpv.application.tarjeta.FormaTarjeta
import es.laterraza.tpv.application.tarjeta.ModoPruebasTarjeta
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.repo.RoomTurnosRepository
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.data.tarjeta.DatafonoConfigurado
import es.laterraza.tpv.data.tarjeta.RespuestaSimulada
import es.laterraza.tpv.data.tarjeta.SimuladorComercia
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.ui.core.gestion.FakeConfigDatafono
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El camino entero con la base de verdad: el cobro, el conector de Comercia por HTTPS y el datáfono simulado. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CobroComerciaConRoomTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private lateinit var db: PosDatabase
    private var simulador: SimuladorComercia? = null

    @Before
    fun abrir() {
        db = baseEnMemoria()
        runBlocking {
            cargarFixture(db)
            DatosDeReferencia.cargar(db)
        }
    }

    @After
    fun cerrar() {
        simulador?.parar()
        db.close()
    }

    /** Un proceso de la app: otro nuevo sobre la misma base y la misma carpeta es la app que vuelve a arrancar. */
    private inner class Proceso(prefijo: String) {
        val reloj = FakeReloj(Ejemplos.T0)
        val ids = FakeIds(prefijo)
        val actor = Ejemplos.ACTOR
        val quien = QuienOpera { actor }
        val tx = RoomTransaccion(db)
        val turnos = RoomTurnosRepository(db)
        val ajustes = RoomAjustesRepository(db)
        val cuentas = RoomOrderRepository(db, reloj)
        val auditoria = RoomAuditLog(db)
        val intentos = RoomIntentosCobroRepository(db)
        val terminal = SimuladorComercia(carpeta.root).also { simulador = it }
        val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val almacen = FakeConfigDatafono().also { it.flujo.value = ConfigDatafono(FormaTarjeta.SIMULADO) }
        private val permiso =
            ExigirPermiso(AutorizarEncargado(FakeAlmacenPin().apply { pin = "1234" }, SesionEncargado(reloj, actor), auditoria, reloj, ids), ajustes)
        val cobros = CobrosTarjeta(
            tx, cuentas, intentos,
            CerrarConTarjeta(
                cuentas, RoomSaleRepository(db), RoomEmisorRepository(db), RoomPrintJobRepository(db), turnos,
                DescontarVenta(RoomStockRepository(db), RoomEscandallosRepository(db), ids), intentos, auditoria, ids,
            ),
            ExigirTurno(turnos, ajustes, reloj, RelojDelSistema.ZONA_BAR), reloj, ids, quien, permiso, auditoria,
            DatafonoConfigurado(almacen, ModoPruebasTarjeta(ajustes, true), ajustes, terminal),
            RoomEmisorRepository(db), actor, EsperasDatafono(), alcance,
        )

        suspend fun preparar(): Cuenta {
            AbrirTurno(tx, turnos, ajustes, auditoria, reloj, RelojDelSistema.ZONA_BAR, ids, quien)(Cents.of(100), null)
            val c = Cuenta.deMesa("cuenta-1", Ejemplos.I1, 2, reloj.ts, actor)
                .copy(lineas = listOf(Ejemplos.linea(Ejemplos.CANA, cantidad = 2).copy(estado = EstadoLinea.SERVIDA)))
            cuentas.insertar(c)
            return cuentas.cuenta(c.id)!!
        }

        /** Empieza el cobro y espera a que el datáfono pida la tarjeta. */
        suspend fun empezar(c: Cuenta): String {
            reloj.ts += 1_000 // el más reciente de la cuenta se elige por la hora
            val id = cobros.empezar(c.id, c.version)
            assertEquals(Cents.of(3), terminal.pendiente.filterNotNull().first().importe)
            return id
        }

        suspend fun acaba(id: String): IntentoCobroTarjeta =
            cobros.observar("cuenta-1").filterNotNull().first { it.id == id && it.estado != EstadoIntento.IN_PROGRESS }

        /** Como si Android matara la app. */
        fun morir() {
            alcance.cancel()
            terminal.parar()
        }
    }

    private fun caso(bloque: suspend () -> Unit) = runBlocking { withTimeout(40_000) { bloque() } }

    private suspend fun ventas() = db.sales().salesOfShift(RoomTurnosRepository(db).abierto()!!.id, es.laterraza.tpv.data.db.SaleStatus.COMPLETED.value)

    @Test
    fun `aprobar cierra la cuenta con su número de operación`() = caso {
        val p = Proceso("a")
        val c = p.preparar()
        val id = p.empezar(c)
        p.terminal.responder(RespuestaSimulada.APROBAR)
        val i = p.acaba(id)
        assertEquals(EstadoIntento.APPROVED, i.estado)
        assertEquals("SIM-0001", i.codigoTransaccion)
        assertEquals(ProveedorTarjeta.COMERCIA, i.proveedor)
        val venta = RoomSaleRepository(db).venta(i.ventaId!!)!!
        assertEquals(MetodoPago.TARJETA, venta.pago.metodo)
        assertEquals(Cents.of(3), venta.pago.importe)
        assertEquals(EstadoCuenta.COBRADA, p.cuentas.cuenta(c.id)!!.estado)
    }

    @Test
    fun `denegar y cancelar dejan la cuenta abierta y se puede volver a cobrar`() = caso {
        val p = Proceso("a")
        val c = p.preparar()
        val uno = p.empezar(c)
        p.terminal.responder(RespuestaSimulada.DENEGAR)
        assertEquals(EstadoIntento.DECLINED, p.acaba(uno).estado)
        val dos = p.empezar(c)
        assertTrue(p.cobros.cancelar(dos))
        assertEquals(EstadoIntento.CANCELLED, p.acaba(dos).estado)
        assertTrue(ventas().isEmpty())
        assertEquals(EstadoCuenta.ABIERTA, p.cuentas.cuenta(c.id)!!.estado)
        val tres = p.empezar(c)
        p.terminal.responder(RespuestaSimulada.APROBAR)
        assertEquals(EstadoIntento.APPROVED, p.acaba(tres).estado)
        assertEquals(1, ventas().size)
    }

    @Test
    fun `cortar la deja pendiente y al comprobar queda una sola venta`() = caso {
        val p = Proceso("a")
        val c = p.preparar()
        val id = p.empezar(c)
        p.terminal.responder(RespuestaSimulada.CORTAR)
        assertEquals(EstadoIntento.UNKNOWN, p.acaba(id).estado)
        assertTrue(ventas().isEmpty())
        assertTrue("con uno pendiente no se empieza otro", runCatching { p.cobros.empezar(c.id, c.version) }.isFailure)
        p.cobros.comprobar(id)
        p.cobros.comprobar(id)
        assertEquals(EstadoIntento.APPROVED, p.intentos.intento(id)!!.estado)
        assertEquals(1, ventas().size)
    }

    @Test
    fun `la app muere después de pasar la tarjeta y al arrancar cierra la cuenta una vez`() = caso {
        val p = Proceso("a")
        val c = p.preparar()
        val id = p.empezar(c)
        // La respuesta se pierde y la app muere sin haberla aplicado.
        p.terminal.responder(RespuestaSimulada.CORTAR)
        p.acaba(id)
        p.morir()
        val q = Proceso("b")
        q.cobros.recuperar()
        q.cobros.recuperar()
        assertEquals(EstadoIntento.APPROVED, q.intentos.intento(id)!!.estado)
        assertEquals(1, ventas().size)
        assertEquals(EstadoCuenta.COBRADA, q.cuentas.cuenta(c.id)!!.estado)
    }

    @Test
    fun `la app muere esperando la tarjeta y al arrancar no la da por cobrada ni por no cobrada`() = caso {
        val p = Proceso("a")
        val c = p.preparar()
        val id = p.empezar(c)
        p.morir()
        assertEquals(EstadoIntento.IN_PROGRESS, p.intentos.intento(id)!!.estado)
        val q = Proceso("b")
        q.cobros.recuperar()
        assertEquals(EstadoIntento.UNKNOWN, q.intentos.intento(id)!!.estado)
        assertTrue(ventas().isEmpty())
        assertEquals(EstadoCuenta.ABIERTA, q.cuentas.cuenta(c.id)!!.estado)
    }
}
