package es.laterraza.tpv.data.fiscal

import android.app.Application
import es.laterraza.tpv.application.FakeAlmacenPin
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.caja.AbrirTurno
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.cuenta.CobrarACuenta
import es.laterraza.tpv.application.cuenta.CobrarConTarjetaManual
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.fiscal.ModoFiscal
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.tarjeta.CerrarConTarjeta
import es.laterraza.tpv.application.tarjeta.CobrosTarjeta
import es.laterraza.tpv.application.tarjeta.EsperasDatafono
import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.application.tarjeta.FakeCardPayment
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.cargarFixture
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCadenaFiscal
import es.laterraza.tpv.data.repo.RoomCuentasClienteRepository
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomFiscalDeliveryRepository
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.data.repo.RoomNumerosOperacionRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.data.repo.RoomPrinterRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.repo.RoomTurnosRepository
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.fiscal.ResultadoCadena
import es.laterraza.tpv.domain.fiscal.comprobarCadena
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import java.io.File
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los cuatro cobros con la base de verdad y los XSD de la AEAT: en PRUEBAS dejan factura completa, o nada. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VentasFiscalesTest {

    private lateinit var db: PosDatabase
    private var modo = ModoFiscal.PRUEBAS

    private val reloj = FakeReloj(Ejemplos.T0)
    private val ids = FakeIds("t")
    private val actor = Ejemplos.ACTOR
    private val quien = QuienOpera { actor }
    private val zona = RelojDelSistema.ZONA_BAR
    private val datafono = FakeCardPayment()

    private val tx get() = RoomTransaccion(db)
    private val cuentas get() = RoomOrderRepository(db, reloj)
    private val emisores get() = RoomEmisorRepository(db)
    private val turnos get() = RoomTurnosRepository(db)
    private val ajustes get() = RoomAjustesRepository(db)
    private val auditoria get() = RoomAuditLog(db)
    private val intentos get() = RoomIntentosCobroRepository(db)
    private val trabajos get() = RoomPrintJobRepository(db)
    private val clientes get() = RoomCuentasClienteRepository(db)
    private val descontar get() = DescontarVenta(RoomStockRepository(db), RoomEscandallosRepository(db), ids)
    private val exigir get() = ExigirTurno(turnos, ajustes, reloj, zona)
    private val sinTarjeta get() = ExigirSinCobroTarjeta(intentos)
    private val permiso
        get() = ExigirPermiso(
            AutorizarEncargado(FakeAlmacenPin().apply { pin = "1234" }, SesionEncargado(reloj, actor), auditoria, reloj, ids), ajustes,
        )
    private val ventas
        get() = VentasFiscales(
            RoomSaleRepository(db, reloj), db, emisores, { modo }, PerfilFiscal.SINTETICO, reloj,
        ) { validador.validar(it).valido }

    private val efectivo
        get() = CobrarEnEfectivo(
            tx, cuentas, ventas, emisores, trabajos, RoomPrinterRepository(db), ajustes, exigir, reloj, ids, quien, permiso,
            auditoria, descontar, sinTarjeta,
        )
    private val manual
        get() = CobrarConTarjetaManual(
            tx, cuentas, ventas, emisores, trabajos, exigir, reloj, ids, quien, permiso, auditoria, descontar,
            RoomNumerosOperacionRepository(db), sinTarjeta,
        )
    private val aCuenta
        get() = CobrarACuenta(
            tx, cuentas, clientes, ventas, emisores, trabajos, exigir, reloj, ids, quien, permiso, auditoria, descontar, sinTarjeta,
        )

    /** Cobra con el datáfono de mentira y espera a que acabe. */
    private suspend fun integrada(c: Cuenta, datos: DatosFactura? = null): String = coroutineScope {
        val cerrar = CerrarConTarjeta(cuentas, ventas, emisores, trabajos, turnos, descontar, intentos, auditoria, ids)
        CobrosTarjeta(
            tx, cuentas, intentos, cerrar, exigir, reloj, ids, quien, permiso, auditoria, { datafono }, actor, EsperasDatafono(), this,
        ).empezar(c.id, c.version, datosFactura = datos)
    }

    @Before
    fun abrir() = runBlocking<Unit> {
        db = baseEnMemoria()
        cargarFixture(db)
        DatosDeReferencia.cargar(db)
        emisores.insertar(Ejemplos.EMISOR.copy(nif = PerfilFiscal.SINTETICO.nif, titular = "TITULAR SINTÉTICO & CÍA"))
        AbrirTurno(tx, turnos, ajustes, auditoria, reloj, zona, ids, quien)(Cents.of(100), null)
    }

    @After
    fun cerrar() = db.close()

    private suspend fun cuenta(n: Int, invitada: Boolean = false): Cuenta {
        val linea = Ejemplos.linea(Ejemplos.CANA, cantidad = 2).copy(id = "linea-$n", estado = EstadoLinea.SERVIDA)
        val lineas = listOfNotNull(
            linea,
            linea.copy(id = "invitada-$n", esInvitacion = true, precioUnitario = Cents.ZERO).takeIf { invitada },
        )
        cuentas.insertar(Cuenta.deBarra("cuenta-$n", Ejemplos.BARRA.id, "Barra $n", reloj.ts, actor).copy(lineas = lineas))
        return cuentas.cuenta("cuenta-$n")!!
    }

    private val completa = DatosFactura(
        TipoDocumentoFactura.COMPLETA_ART_6,
        DestinatarioFiscal("Cliente Sintético <S.L.>", "Calle 1", IdentificacionDestinatario(nif = "B12345678")),
    )

    private suspend fun ticketsImpresos() = trabajos.pendientes().size

    private suspend fun comprobarFactura(ventaId: String, ticket: String) {
        val venta = ventas.venta(ventaId)!!
        assertEquals(ticket, venta.ticket)
        val registro = db.fiscalRecords().findByInvoiceId(ventaId)!!
        assertEquals("pending", registro.aeatStatus)
        assertTrue(registro.xmlPayload.contains(ticket))
        assertTrue(venta.qrPayload!!, venta.qrPayload!!.contains("nif=00000000T&numserie=$ticket"))
    }

    private suspend fun error(bloque: suspend () -> Unit): String? =
        (runCatching { bloque() }.exceptionOrNull() as? ErrorCuenta.TransicionInvalida)?.message

    @Test
    fun `los cuatro cobros dejan venta registro QR y cola, en una sola cadena y con su serie`() = runBlocking<Unit> {
        clientes.insertar(CuentaCliente("c-1", "Paco"), reloj.ts, actor.empleadoId)
        datafono.cobrarAprobado(codigo = "TX1")

        val a = cuenta(1).let { efectivo(it.id, it.version, Cents.of(5)) }.venta
        val b = cuenta(2).let { manual(it.id, it.version, null, datosFactura = completa) }
        val c = cuenta(3).let { integrada(it, completa) }.let { intentos.intento(it)!!.ventaId!! }
        val d = cuenta(4).let { aCuenta(it.id, it.version, "c-1") }.venta

        comprobarFactura(a.id, "T-000001")
        comprobarFactura(b.id, "F-000001")
        comprobarFactura(c, "F-000002")
        comprobarFactura(d.id, "T-000002")
        assertEquals(4, db.fiscalOutbox().count())
        val registros = RoomCadenaFiscal(db).registros()
        assertEquals(listOf("T-000001", "F-000001", "F-000002", "T-000002"), registros.map { it.ticket })
        assertEquals(ResultadoCadena.Bien(4, 0), comprobarCadena(registros, 0))
        assertTrue(RoomCadenaFiscal(db).resumen().conFacturas)
        // Y lo que hay en la cola se puede enviar tal cual.
        val lote = RoomFiscalDeliveryRepository(db).reservarLote(reloj.ts + 1, 1000)!!
        assertEquals(4, lote.registros.size)
    }

    @Test
    fun `en ENSAYO el cobro es el de siempre y nada entra en la cola fiscal`() = runBlocking<Unit> {
        modo = ModoFiscal.ENSAYO
        val venta = cuenta(1, invitada = true).let { efectivo(it.id, it.version, Cents.of(5)) }.venta
        assertEquals("rehearsal", db.fiscalRecords().findByInvoiceId(venta.id)!!.aeatStatus)
        assertNull(ventas.venta(venta.id)!!.qrPayload)
        assertEquals(0, db.fiscalOutbox().count())
    }

    @Test
    fun `sin los datos fiscales inventados no se factura y la cuenta queda como estaba`() = runBlocking<Unit> {
        emisores.insertar(Ejemplos.EMISOR.copy(id = "emisor-2", ts = Ejemplos.EMISOR.ts + 1))
        val c = cuenta(1)
        val antes = ticketsImpresos()

        assertEquals(DATOS_NO_SINTETICOS, error { efectivo(c.id, c.version, Cents.of(5)) })

        assertEquals(EstadoCuenta.ABIERTA, cuentas.cuenta(c.id)!!.estado)
        assertEquals(0, db.sales().countSales())
        assertEquals(0, db.fiscalRecords().count())
        assertEquals(antes, ticketsImpresos())
        assertEquals("el número no se gasta", 1L, ventas.siguienteNumero("T"))
    }

    @Test
    fun `lo que no se puede facturar no llega al datafono`() = runBlocking<Unit> {
        datafono.cobrarAprobado(codigo = "TX1")
        val invitada = cuenta(1, invitada = true)
        assertNotNull(error { integrada(invitada) })
        val sinCliente = cuenta(2)
        assertNotNull(error { integrada(sinCliente, DatosFactura(TipoDocumentoFactura.COMPLETA_ART_6)) })
        emisores.insertar(Ejemplos.EMISOR.copy(id = "emisor-2", ts = Ejemplos.EMISOR.ts + 1))
        assertEquals(DATOS_NO_SINTETICOS, error { integrada(cuenta(3)) })

        assertTrue(datafono.cobros.isEmpty())
        assertNull(intentos.pendienteDeCuenta(invitada.id))
        assertEquals(0, db.sales().countSales())
    }

    @Test
    fun `un dato que la AEAT no admite se descubre antes del datafono`() = runBlocking<Unit> {
        val nombreLargo = completa.copy(destinatario = completa.destinatario!!.copy(nombreRazon = "X".repeat(121)))
        assertEquals(NO_CUMPLE_FORMATO, error { integrada(cuenta(1), nombreLargo) })
        assertTrue(datafono.cobros.isEmpty())
    }

    @Test
    fun `el ensayo de la factura no guarda nada ni gasta numero`() = runBlocking<Unit> {
        ventas.comprobarFactura(cuenta(1), completa)
        assertEquals(0, db.fiscalRecords().count())
        assertEquals(0, db.sales().countSales())
        assertEquals(1L, ventas.siguienteNumero("F"))
    }

    @Test
    fun `el NIF sintetico lo admite la ficha de datos fiscales`() {
        assertFalse(
            es.laterraza.tpv.domain.emisor.erroresEmisor(
                es.laterraza.tpv.domain.emisor.BorradorEmisor(titular = "TITULAR SINTÉTICO", nif = PerfilFiscal.SINTETICO.nif),
            ).any { it.campo == "nif" },
        )
    }

    private companion object {
        /** Compilar los esquemas tarda: uno para toda la clase. */
        val validador by lazy { AeatXmlValidator { File("src/main/assets/verifactu/xsd/$it").inputStream() } }
    }
}
