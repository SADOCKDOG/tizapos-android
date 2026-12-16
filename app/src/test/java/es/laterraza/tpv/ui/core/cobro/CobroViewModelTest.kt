package es.laterraza.tpv.ui.core.cobro

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.application.fiscal.ModoFiscal
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CobroViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }
    private val vm by lazy { CobroViewModel(e.cuentas, e.cobrar, e.cobrarConTarjetaManual) }

    /** I1 con dos cañas y un secreto en ración, enviada: 21,00 €. */
    private suspend fun lista(enviar: Boolean = true): String {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion")
        if (enviar) c = e.enviar(c.id, c.version)
        vm.abrir(c.id)
        return c.id
    }

    @Test
    fun `al abrir enseña el total y el desglose, todavía sin cambio`() = runTest {
        lista()
        val v = vm.estado.value
        assertTrue(v.cargada)
        assertEquals(Cents.of(21), v.total)
        val d = v.desglose.single()
        assertEquals(VatRate.REDUCED, d.iva)
        assertEquals(Cents.of(19, 9), d.base)
        assertEquals(Cents.of(1, 91), d.cuota)
        assertNull(v.entregado)
        assertNull(v.cambio)
        assertFalse(v.puedeCobrar)
        assertFalse(v.superaLimite)
    }

    @Test
    fun `los billetes rápidos se suman y el cambio sale solo`() = runTest {
        lista()
        vm.billete(20)
        vm.billete(5)
        assertEquals("25", vm.estado.value.texto)
        assertEquals(Cents.of(4), vm.estado.value.cambio)
        assertTrue(vm.estado.value.puedeCobrar)

        vm.borrar()
        assertEquals("", vm.estado.value.texto)
        assertNull(vm.estado.value.cambio)
    }

    @Test
    fun `lo tecleado admite coma y punto, y si no es un importe no se puede cobrar`() = runTest {
        lista()
        vm.teclear("21,5")
        assertEquals(Cents.of(21, 50), vm.estado.value.entregado)
        assertEquals(Cents.of(0, 50), vm.estado.value.cambio)

        vm.teclear("21.5€")
        assertEquals("21.5", vm.estado.value.texto)
        assertEquals(Cents.of(21, 50), vm.estado.value.entregado)

        vm.teclear("1,234")
        assertNull(vm.estado.value.entregado)
        assertFalse(vm.estado.value.puedeCobrar)
    }

    @Test
    fun `exacto pone el total y el cambio es cero`() = runTest {
        lista()
        vm.exacto()
        assertEquals("21", vm.estado.value.texto)
        assertEquals(Cents.ZERO, vm.estado.value.cambio)
    }

    @Test
    fun `cobrar con 50 euros da el ticket T-000001 y 29 de cambio`() = runTest {
        val id = lista()
        vm.billete(50)
        var ventaId: String? = null
        vm.cobrar { ventaId = it }

        val venta = e.ventas.ventas.getValue(ventaId!!)
        assertEquals("T-000001", venta.ticket)
        assertEquals(Cents.of(29), venta.pago.cambio)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(id).estado)
    }

    private fun vmEn(modo: ModoFiscal) = CobroViewModel(e.cuentas, e.cobrar, e.cobrarConTarjetaManual, modoFiscal = { modo })

    private val completa = DatosFactura(
        TipoDocumentoFactura.COMPLETA_ART_6,
        DestinatarioFiscal("Cliente de pruebas", "Calle Sintética 1", IdentificacionDestinatario(nif = "X1234567T")),
    )

    @Test
    fun `en PRUEBAS la factura completa elegida llega a la venta con la serie F`() = runTest {
        val id = lista()
        val pruebas = vmEn(ModoFiscal.PRUEBAS).also { it.abrir(id) }
        assertTrue(pruebas.estado.value.emiteFacturas)
        pruebas.elegirFactura(completa)
        pruebas.exacto()
        assertEquals(completa, pruebas.estado.value.factura)
        pruebas.cobrar { }

        assertEquals(completa, e.ventas.ventas.values.single().datosFactura)
        assertEquals("F-000001", e.ventas.ventas.values.single().ticket)
    }

    @Test
    fun `en ENSAYO elegir factura no hace nada y el ticket es el de siempre`() = runTest {
        lista()
        assertFalse(vm.estado.value.emiteFacturas)
        vm.elegirFactura(completa)
        vm.exacto()
        vm.cobrar { }
        assertEquals("T-000001", e.ventas.ventas.values.single().ticket)
    }

    @Test
    fun `en PRUEBAS una factura sin los datos del cliente no deja cobrar de ninguna forma`() = runTest {
        val id = lista()
        val pruebas = vmEn(ModoFiscal.PRUEBAS).also { it.abrir(id) }
        pruebas.exacto()
        assertTrue(pruebas.estado.value.puedeCobrar)
        pruebas.elegirFactura(DatosFactura(TipoDocumentoFactura.COMPLETA_ART_6))
        assertFalse(pruebas.estado.value.puedeCobrar)
        assertFalse(pruebas.estado.value.puedeCobrarSinEntregado)
        assertEquals(listOf("Faltan el nombre y el domicilio del cliente"), pruebas.estado.value.avisosFactura)
    }

    @Test
    fun `en PRUEBAS por encima de 3000 euros solo se cobra con factura completa`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", cantidad = 170)
        e.enviar(c.id, c.version)
        vm.abrir(c.id)
        assertTrue(vm.estado.value.puedeCobrarSinEntregado)
        val pruebas = vmEn(ModoFiscal.PRUEBAS).also { it.abrir(c.id) }
        assertEquals(Cents.of(3060), pruebas.estado.value.total)
        assertFalse(pruebas.estado.value.puedeCobrarSinEntregado)
        assertEquals(listOf("Pasa de 3.000 €: hace falta factura completa"), pruebas.estado.value.avisosFactura)
        pruebas.elegirFactura(completa)
        assertTrue(pruebas.estado.value.puedeCobrarSinEntregado)
    }

    @Test
    fun `en PRUEBAS una cuenta con invitaciones avisa y no deja cobrar`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion")
        c = e.enviar(c.id, c.version)
        e.cuentas.actualizar(
            c.copy(lineas = c.lineas.mapIndexed { i, l -> if (i == 0) l.copy(esInvitacion = true, precioUnitario = Cents.ZERO) else l }),
            c.version,
        )
        vm.abrir(c.id)
        assertTrue(vm.estado.value.puedeCobrarSinEntregado)
        val pruebas = vmEn(ModoFiscal.PRUEBAS).also { it.abrir(c.id) }
        assertEquals(listOf("Hay invitaciones: todavía no se pueden facturar"), pruebas.estado.value.avisosFactura)
        assertFalse(pruebas.estado.value.puedeCobrarSinEntregado)
    }

    @Test
    fun `abrir otra cuenta olvida la factura elegida`() = runTest {
        val id = lista()
        val pruebas = vmEn(ModoFiscal.PRUEBAS).also { it.abrir(id) }
        pruebas.elegirFactura(completa)
        pruebas.abrir("otra")
        assertNull(pruebas.estado.value.factura)
    }

    @Test
    fun `si no llega al total avisa y no cobra`() = runTest {
        val id = lista()
        vm.teclear("20")
        var cobrado = false
        vm.cobrar { cobrado = true }
        assertFalse(cobrado)
        assertEquals("Faltan 1,00 €: entregado 20,00 €, total 21,00 €", vm.mensaje.value)
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(id).estado)
        assertFalse(vm.estado.value.cobrando)
    }

    @Test
    fun `con líneas sin enviar no cobra`() = runTest {
        lista(enviar = false)
        vm.billete(50)
        var cobrado = false
        vm.cobrar { cobrado = true }
        assertFalse(cobrado)
        assertEquals("Quedan 3 líneas sin enviar: envíalas o anúlalas antes de cobrar", vm.mensaje.value)
    }

    @Test
    fun `avisa por encima de 3000 euros`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", cantidad = 167)
        vm.abrir(c.id)
        assertEquals(Cents.of(3006), vm.estado.value.total)
        assertTrue(vm.estado.value.superaLimite)
    }

    @Test
    fun `leerImporte entiende euros y céntimos`() {
        assertEquals(Cents.of(21), leerImporte("21"))
        assertEquals(Cents.of(21, 50), leerImporte("21,5"))
        assertEquals(Cents.of(21, 5), leerImporte("21,05"))
        assertEquals(Cents.of(21), leerImporte("21,"))
        assertNull(leerImporte(""))
        assertNull(leerImporte(",5"))
        assertNull(leerImporte("1,234"))
    }

    // --- Sin caja abierta ---

    /** Un escenario sin caja y con la misma cuenta de 21,00 € lista para cobrar. */
    private class SinCaja {
        val e = Escenario()
        val vm by lazy { CobroViewModel(e.cuentas, e.cobrar, e.cobrarConTarjetaManual) }

        suspend fun lista(): String {
            var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
            c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
            c = e.enviar(c.id, c.version)
            vm.abrir(c.id)
            vm.billete(5)
            return c.id
        }
    }

    @Test
    fun `cobrar sin caja pide abrirla y no cobra ni avisa de un fallo`() = runTest {
        val s = SinCaja()
        val id = s.lista()
        var cobrado = false
        s.vm.cobrar { cobrado = true }
        assertFalse(cobrado)
        assertTrue(s.vm.estado.value.pideCaja)
        assertNull(s.vm.mensaje.value)
        assertFalse(s.vm.estado.value.cobrando)
        assertTrue(s.e.ventas.ventas.isEmpty())
        assertEquals(EstadoCuenta.ABIERTA, s.e.cuenta(id).estado)
    }

    @Test
    fun `al abrir la caja el cobro se repite una sola vez y hay una sola venta`() = runTest {
        val s = SinCaja()
        s.lista()
        s.vm.cobrar { }
        s.e.abrirTurno(Cents.ZERO, null)
        val cobradas = mutableListOf<String>()
        s.vm.cobrarTrasAbrirCaja { cobradas += it }
        assertFalse(s.vm.estado.value.pideCaja)
        assertEquals(1, cobradas.size)
        assertEquals(1, s.e.ventas.ventas.size)
        assertEquals("T-000001", s.e.ventas.ventas.getValue(cobradas.single()).ticket)
    }

    @Test
    fun `si tras abrirla la caja sigue cerrada no vuelve a pedirla en bucle`() = runTest {
        val s = SinCaja()
        s.lista()
        s.vm.cobrar { }
        var cobrado = false
        s.vm.cobrarTrasAbrirCaja { cobrado = true }
        assertFalse(cobrado)
        assertFalse(s.vm.estado.value.pideCaja)
        assertEquals("La caja está cerrada: ábrela para cobrar", s.vm.mensaje.value)
        assertTrue(s.e.ventas.ventas.isEmpty())
    }

    @Test
    fun `con una caja de otra jornada deja su aviso para un diálogo y no ofrece abrir otra`() = runTest {
        val s = SinCaja()
        s.e.abrirCaja()
        s.lista()
        s.e.reloj.ts += 2 * 86_400_000L
        var cobrado = false
        s.vm.cobrar { cobrado = true }
        assertFalse(cobrado)
        assertFalse(s.vm.estado.value.pideCaja)
        // En un diálogo que se queda, no en el aviso breve.
        assertTrue(s.vm.cajaDeOtraJornada.value!!.startsWith("Hay una caja sin cerrar del día"))
        assertNull(s.vm.mensaje.value)
        assertTrue(s.e.ventas.ventas.isEmpty())
    }

    @Test
    fun `cancelar el diálogo de abrir la caja lo quita sin cobrar`() = runTest {
        val s = SinCaja()
        s.lista()
        s.vm.cobrar { }
        s.vm.descartarPeticionCaja()
        assertFalse(s.vm.estado.value.pideCaja)
        assertTrue(s.e.ventas.ventas.isEmpty())
    }

    // Un camarero con «Los camareros pueden cobrar» apagado (spec §7)

    private class CamareroSinPermiso {
        val quien = QuienCambiable(Ejemplos.CAMARERO_TABLET)
        val e = Escenario(quien = quien).also {
            it.almacenPin.pin = "4321"
            runBlocking { it.abrirCaja(); it.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0") }
        }
        val vm by lazy { CobroViewModel(e.cuentas, e.cobrar, e.cobrarConTarjetaManual) }

        suspend fun lista() {
            var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
            c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
            c = e.enviar(c.id, c.version)
            vm.abrir(c.id)
            vm.billete(5)
        }
    }

    @Test
    fun `al cobrar sin permiso pide el PIN del encargado y con él cobra`() = runTest {
        val s = CamareroSinPermiso()
        s.lista()
        var cobrado: String? = null
        s.vm.cobrar { cobrado = it }
        assertNull(cobrado)
        assertTrue(s.vm.pidePin.value)
        assertNull(s.vm.errorPin.value)
        assertNull(s.vm.mensaje.value)
        assertTrue(s.e.ventas.ventas.isEmpty())

        s.vm.cobrar(pin = "4321") { cobrado = it }
        assertNotNull(cobrado)
        assertFalse(s.vm.pidePin.value)
        assertEquals(SesionEncargado.ENCARGADO_ID, s.e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_AUTORIZADO }.datos["autorizadoPor"])
    }

    @Test
    fun `un PIN malo en el cobro deja el diálogo con el error`() = runTest {
        val s = CamareroSinPermiso()
        s.lista()
        s.vm.cobrar { }
        s.vm.cobrar(pin = "0000") { }
        assertTrue(s.vm.pidePin.value)
        assertEquals("PIN incorrecto", s.vm.errorPin.value)
        assertTrue(s.e.ventas.ventas.isEmpty())
        s.vm.descartarPin()
        assertFalse(s.vm.pidePin.value)
        assertNull(s.vm.errorPin.value)
    }

    @Test
    fun `con el interruptor encendido el camarero cobra sin PIN`() = runTest {
        val s = CamareroSinPermiso()
        s.e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "1")
        s.lista()
        var cobrado: String? = null
        s.vm.cobrar { cobrado = it }
        assertNotNull(cobrado)
        assertFalse(s.vm.pidePin.value)
    }

    @Test
    fun `abrir otro cobro descarta el diálogo del PIN que quedara abierto`() = runTest {
        val s = CamareroSinPermiso()
        s.lista()
        s.vm.cobrar { }
        s.vm.cobrar(pin = "0000") { }
        assertTrue(s.vm.pidePin.value)
        val otra = s.e.abrirBarra("Luis")
        s.vm.abrir(otra.id)
        assertFalse(s.vm.pidePin.value)
        assertNull(s.vm.errorPin.value)
    }

    // --- Tarjeta (manual) ---

    @Test
    fun `cobrar con tarjeta manual no usa lo entregado y deja una venta de tarjeta manual`() = runTest {
        val id = lista()
        var cobrado: String? = null
        assertTrue(vm.estado.value.puedeCobrarSinEntregado)
        vm.cobrarConTarjeta { cobrado = it }
        assertNotNull(cobrado)
        val venta = e.ventas.ventas.getValue(cobrado!!)
        assertEquals(MetodoPago.TARJETA_MANUAL, venta.pago.metodo)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(id).estado)
        assertTrue(e.trabajos.flujo.value.none { it.tipo == TipoTrabajo.CAJON })
    }

    @Test
    fun `la tarjeta manual sin caja pide abrirla y al abrirla se repite con tarjeta, no con efectivo`() = runTest {
        val s = SinCaja()
        s.lista()
        s.vm.cobrarConTarjeta { }
        assertTrue(s.vm.estado.value.pideCaja)
        s.e.abrirTurno(Cents.ZERO, null)
        var cobrado: String? = null
        s.vm.cobrarTrasAbrirCaja { cobrado = it }
        assertEquals(MetodoPago.TARJETA_MANUAL, s.e.ventas.ventas.getValue(cobrado!!).pago.metodo)
    }

    @Test
    fun `la tarjeta manual de un camarero sin permiso pide el PIN y con él cobra con tarjeta`() = runTest {
        val s = CamareroSinPermiso()
        s.lista()
        var cobrado: String? = null
        s.vm.cobrarConTarjeta { cobrado = it }
        assertNull(cobrado)
        assertTrue(s.vm.pidePin.value)
        s.vm.cobrarConPin("4321") { cobrado = it }
        assertFalse(s.vm.pidePin.value)
        assertEquals(MetodoPago.TARJETA_MANUAL, s.e.ventas.ventas.getValue(cobrado!!).pago.metodo)
    }

    // --- Número de operación (fase 6, entrega 1) ---

    private fun numeroDe(e: Escenario, ventaId: String) =
        e.numerosOperacion.guardadas.single { it.origen == OrigenCobroTarjeta.SALE && it.origenId == ventaId }.numero

    @Test
    fun `la tarjeta manual con número lo guarda con la venta y sin recibo deja la fila sin número`() = runTest {
        lista()
        var cobrado: String? = null
        vm.cobrarConTarjeta("482913") { cobrado = it }
        assertEquals("482913", numeroDe(e, cobrado!!))

        val otra = e.abrirBarra("Luis").let { e.anadir(it.id, it.version, Ejemplos.CANA.id, "fmt-cana") }.let { e.enviar(it.id, it.version) }
        vm.abrir(otra.id)
        vm.cobrarConTarjeta(null) { cobrado = it }
        assertNull(numeroDe(e, cobrado!!))
    }

    @Test
    fun `el número escrito sigue tras el PIN del encargado y tras abrir la caja`() = runTest {
        val s = CamareroSinPermiso()
        s.lista()
        var cobrado: String? = null
        s.vm.cobrarConTarjeta("111") { cobrado = it }
        assertTrue(s.vm.pidePin.value)
        s.vm.cobrarConPin("4321") { cobrado = it }
        assertEquals("111", numeroDe(s.e, cobrado!!))

        val sin = SinCaja()
        sin.lista()
        sin.vm.cobrarConTarjeta("222") { }
        assertTrue(sin.vm.estado.value.pideCaja)
        sin.e.abrirTurno(Cents.ZERO, null)
        sin.vm.cobrarTrasAbrirCaja { cobrado = it }
        assertEquals("222", numeroDe(sin.e, cobrado!!))
    }

    @Test
    fun `con la caja de otra jornada sin cerrar el cobro deja el aviso para el diálogo y no un mensaje breve`() = runTest {
        lista()
        e.reloj.ts += 86_400_000L
        vm.exacto()
        vm.cobrar { }
        assertTrue(vm.cajaDeOtraJornada.value!!.startsWith("Hay una caja sin cerrar del día"))
        assertNull(vm.mensaje.value)
        assertTrue(e.ventas.ventas.isEmpty())
        vm.descartarCajaDeOtraJornada()
        assertNull(vm.cajaDeOtraJornada.value)

        // Lo mismo con «Tarjeta (manual)».
        vm.cobrarConTarjeta { }
        assertTrue(vm.cajaDeOtraJornada.value!!.startsWith("Hay una caja sin cerrar del día"))
        assertNull(vm.mensaje.value)
    }
}
