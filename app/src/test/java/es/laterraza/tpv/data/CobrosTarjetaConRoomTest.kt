package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.FakeAlmacenPin
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.caja.AbrirTurno
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.tarjeta.CerrarConTarjeta
import es.laterraza.tpv.application.tarjeta.CobrosTarjeta
import es.laterraza.tpv.application.tarjeta.EsperasDatafono
import es.laterraza.tpv.application.tarjeta.FakeCardPayment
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
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.venta.MetodoPago
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Con la base de verdad: aplicar un cobro con tarjeta aprobado deja venta, ticket, intento y cuenta, o nada. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CobrosTarjetaConRoomTest {

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
        runBlocking {
            cargarFixture(db)
            DatosDeReferencia.cargar(db)
        }
    }

    @After
    fun cerrar() = db.close()

    private inner class Mundo(trabajos: PrintJobRepository = RoomPrintJobRepository(db)) {
        val reloj = FakeReloj(Ejemplos.T0)
        val zona = RelojDelSistema.ZONA_BAR
        val ids = FakeIds("t")
        val actor = Ejemplos.ACTOR
        val quien = QuienOpera { actor }
        val tx = RoomTransaccion(db)
        val turnos = RoomTurnosRepository(db)
        val ajustes = RoomAjustesRepository(db)
        val cuentas = RoomOrderRepository(db, reloj)
        val ventas = RoomSaleRepository(db)
        val auditoria = RoomAuditLog(db)
        val intentos = RoomIntentosCobroRepository(db)
        val autorizar = AutorizarEncargado(FakeAlmacenPin().apply { pin = "1234" }, SesionEncargado(reloj, actor), auditoria, reloj, ids)
        val exigir = ExigirTurno(turnos, ajustes, reloj, zona)
        val permiso = ExigirPermiso(autorizar, ajustes)
        val cerrar = CerrarConTarjeta(
            cuentas, ventas, RoomEmisorRepository(db), trabajos, turnos,
            DescontarVenta(RoomStockRepository(db), RoomEscandallosRepository(db), ids), intentos, auditoria, ids,
        )
        val datafono = FakeCardPayment()

        suspend fun preparar(): Cuenta {
            AbrirTurno(tx, turnos, ajustes, auditoria, reloj, zona, ids, quien)(Cents.of(100), null)
            val c = Cuenta.deMesa("cuenta-1", Ejemplos.I1, 2, reloj.ts, actor)
                .copy(lineas = listOf(Ejemplos.linea(Ejemplos.CANA, cantidad = 2).copy(estado = EstadoLinea.SERVIDA)))
            cuentas.insertar(c)
            return cuentas.cuenta(c.id)!!
        }

        /** Empieza el cobro y espera a que acabe: el ámbito del Core es el de la prueba. */
        suspend fun cobrar(c: Cuenta): String = coroutineScope {
            CobrosTarjeta(tx, cuentas, intentos, cerrar, exigir, reloj, ids, quien, permiso, auditoria, { datafono }, actor, EsperasDatafono(), this)
                .empezar(c.id, c.version)
        }
    }

    @Test
    fun `el aprobado deja venta, ticket, intento y cuenta cerrada`() = runBlocking<Unit> {
        val m = Mundo()
        val c = m.preparar()
        m.datafono.cobrarAprobado(codigo = "TX123")

        val id = m.cobrar(c)

        val intento = m.intentos.intento(id)!!
        assertEquals(EstadoIntento.APPROVED, intento.estado)
        assertEquals("TX123", intento.codigoTransaccion)
        val venta = m.ventas.venta(intento.ventaId!!)!!
        assertEquals(MetodoPago.TARJETA, venta.pago.metodo)
        assertEquals(Cents.of(3), venta.pago.importe)
        assertEquals("T-000001", venta.ticket)
        assertEquals(EstadoCuenta.COBRADA, m.cuentas.cuenta(c.id)!!.estado)
        assertEquals(listOf(TipoTrabajo.TICKET), RoomPrintJobRepository(db).pendientes().filter { it.origenId == venta.id }.map { it.tipo })
        assertEquals(mapOf(venta.id to intento), m.intentos.deVentas(listOf(venta.id)))
    }

    @Test
    fun `si falla el ticket no queda venta ni cuenta cerrada y el intento queda desconocido`() = runBlocking<Unit> {
        val roomTrabajos = RoomPrintJobRepository(db)
        val falla = object : PrintJobRepository by roomTrabajos {
            override suspend fun insertar(trabajos: List<TrabajoImpresion>) = error("Se ha llenado el disco")
        }
        val m = Mundo(falla)
        val c = m.preparar()
        m.datafono.cobrarAprobado(codigo = "TX123")

        val id = m.cobrar(c)

        val intento = m.intentos.intento(id)!!
        assertEquals(EstadoIntento.UNKNOWN, intento.estado)
        assertNull(intento.ventaId)
        assertEquals(EstadoCuenta.ABIERTA, m.cuentas.cuenta(c.id)!!.estado)
        assertTrue(db.sales().salesOfShift(m.turnos.abierto()!!.id, es.laterraza.tpv.data.db.SaleStatus.COMPLETED.value).isEmpty())
        assertTrue(roomTrabajos.pendientes().isEmpty())
        // El número de ticket no se gastó.
        assertEquals(1L, m.ventas.siguienteNumero(SERIE))
    }

    private companion object {
        const val SERIE = es.laterraza.tpv.application.cuenta.SERIE_TICKETS
    }
}
