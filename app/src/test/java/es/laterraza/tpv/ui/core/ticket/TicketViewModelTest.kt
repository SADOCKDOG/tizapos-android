package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.application.nuevoCliente
import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.fiscal.ModoFiscal
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.COLUMNAS_PANTALLA
import es.laterraza.tpv.domain.impresion.EstadoImpresion
import es.laterraza.tpv.domain.impresion.lineas
import es.laterraza.tpv.domain.impresion.maquetaTicket
import java.time.ZoneOffset
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.impresion.Reimprimir
import es.laterraza.tpv.application.tarjeta.ChargeResult
import es.laterraza.tpv.application.tarjeta.FakeCardPayment
import es.laterraza.tpv.application.tarjeta.RespuestaFake
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TicketViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }
    private val vm by lazy { TicketViewModel(e.ventas, e.emisores, e.trabajos, e.reimprimir, e.numerosOperacion, e.intentos) }

    @Test
    fun `carga la venta cobrada`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta

        vm.abrir(venta.id)
        assertTrue(vm.estado.value.cargada)
        assertEquals(venta, vm.estado.value.venta)
    }

    @Test
    fun `el QR guardado solo se enseña en PRUEBAS`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta
        e.ventas.ventas[venta.id] = venta.copy(qrPayload = "https://qr.test/")
        fun qrEn(modo: ModoFiscal) = TicketViewModel(
            e.ventas, e.emisores, e.trabajos, e.reimprimir, e.numerosOperacion, e.intentos, { modo },
        ).also { it.abrir(venta.id) }.estado.value.qrPayload

        assertNull(qrEn(ModoFiscal.ENSAYO))
        assertEquals("https://qr.test/", qrEn(ModoFiscal.PRUEBAS))
    }

    @Test
    fun `un ticket a cuenta enseña el nombre guardado en su trabajo, aunque la ficha cambie`() = runTest {
        val paco = e.nuevoCliente("Paco")
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrarACuenta(c.id, c.version, paco.id).venta
        e.sesion.abrir()
        e.renombrarCliente(paco.id, "Francisco", null)

        vm.abrir(venta.id)
        assertEquals("Paco", vm.estado.value.venta!!.clienteNombre)
        assertEquals(paco.id, vm.estado.value.venta!!.clienteId)
    }

    @Test
    fun `si leer la venta falla la pantalla deja de cargar y avisa`() = runTest {
        val roto = TicketViewModel(object : SaleRepository by e.ventas {
            override suspend fun venta(id: String): Venta? = throw IllegalStateException("base rota")
        }, e.emisores, e.trabajos, e.reimprimir, e.numerosOperacion, e.intentos)
        roto.abrir("v1")
        assertTrue(roto.estado.value.cargada)
        assertNull(roto.estado.value.venta)
        assertEquals(MENSAJE_FALLO_INESPERADO, roto.mensaje.value)
    }

    @Test
    fun `una venta que no existe se queda en nada`() = runTest {
        vm.abrir("no-existe")
        assertTrue(vm.estado.value.cargada)
        assertNull(vm.estado.value.venta)
    }

    @Test
    fun `el ticket trae el emisor de su venta aunque luego cambien los datos del bar`() = runTest {
        e.emisores.insertar(Ejemplos.EMISOR)
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta
        e.emisores.insertar(Ejemplos.EMISOR.copy(id = "emisor-2", titular = "Otro Titular", ts = Ejemplos.T0 + 1))

        vm.abrir(venta.id)
        assertEquals(Ejemplos.EMISOR, vm.estado.value.emisor)
    }

    @Test
    fun `una venta con tarjeta manual y número lleva Op en el ticket de la pantalla`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrarConTarjetaManual(c.id, c.version, "482913")

        vm.abrir(venta.id)
        val v = vm.estado.value
        assertEquals("482913", v.numeroOperacion)
        val lineas = maquetaTicket(v.venta!!, v.emisor, ZoneOffset.UTC, COLUMNAS_PANTALLA, numeroOperacion = v.numeroOperacion)
            .lineas(COLUMNAS_PANTALLA)
        assertTrue(lineas.any { it.contains("Op. 482913") })
    }

    @Test
    fun `una venta con tarjeta manual sin recibo no lleva número`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrarConTarjetaManual(c.id, c.version, null)

        vm.abrir(venta.id)
        assertTrue(vm.estado.value.cargada)
        assertNull(vm.estado.value.numeroOperacion)
    }

    @Test
    fun `una venta con tarjeta integrada lleva el código del datáfono, y resuelta a mano el número del recibo`() = runTest {
        val fake = FakeCardPayment()
        val tarjeta = e.cobrosTarjeta(fake, backgroundScope)
        suspend fun barra(nombre: String) = e.abrirBarra(nombre)
            .let { e.anadir(it.id, it.version, Ejemplos.CANA.id, "fmt-cana") }
            .let { e.enviar(it.id, it.version) }

        fake.cobrarAprobado(codigo = "TX123")
        barra("Ana").let { tarjeta.empezar(it.id, it.version) }
        runCurrent()
        val auto = e.ventas.ventas.values.single()
        vm.abrir(auto.id)
        assertEquals("TX123", vm.estado.value.numeroOperacion)
        val lineas = maquetaTicket(vm.estado.value.venta!!, null, ZoneOffset.UTC, COLUMNAS_PANTALLA, numeroOperacion = vm.estado.value.numeroOperacion)
            .lineas(COLUMNAS_PANTALLA)
        assertTrue(lineas.any { it.contains("Pagado con tarjeta · Op. TX123") })

        fake.programarCharge(RespuestaFake.Resultado(ChargeResult.Unknown(null)))
        val intentoId = barra("Luis").let { tarjeta.empezar(it.id, it.version) }
        runCurrent()
        e.resolverCobroTarjeta(intentoId, cobrado = true, numeroOperacion = "482913")
        val aMano = e.ventas.ventas.values.single { it.id != auto.id }
        vm.abrir(aMano.id)
        assertEquals("482913", vm.estado.value.numeroOperacion)
    }

    @Test
    fun `una venta sin emisor se abre sin emisor`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta

        vm.abrir(venta.id)
        assertTrue(vm.estado.value.cargada)
        assertNull(vm.estado.value.emisor)
    }

    private suspend fun cobrada(): Venta {
        e.configurarCaja()
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        return e.cobrar(c.id, c.version, Cents.of(5)).venta
    }

    private fun marcarTicket(estado: EstadoTrabajo) {
        e.trabajos.flujo.value = e.trabajos.flujo.value.map { if (it.tipo == TipoTrabajo.TICKET) it.copy(estado = estado) else it }
    }

    @Test
    fun `la impresión refleja el ticket de la cola`() = runTest {
        val venta = cobrada()
        vm.abrir(venta.id)
        assertEquals(EstadoImpresion.IMPRIMIENDO, vm.impresion.value)
        marcarTicket(EstadoTrabajo.IMPRESO)
        assertEquals(EstadoImpresion.IMPRESO, vm.impresion.value)
    }

    @Test
    fun `reimprimir avisa de la copia si el original salió`() = runTest {
        val venta = cobrada()
        vm.abrir(venta.id)
        marcarTicket(EstadoTrabajo.IMPRESO)
        vm.reimprimir()
        assertEquals("Copia enviada a la impresora", vm.mensaje.value)
    }

    @Test
    fun `reimprimir avisa del ticket si el original no salió`() = runTest {
        val venta = cobrada()
        vm.abrir(venta.id)
        marcarTicket(EstadoTrabajo.FALLIDO)
        vm.reimprimir()
        assertEquals("Ticket enviado a la impresora", vm.mensaje.value)
    }

    @Test
    fun `dos toques seguidos en reimprimir encolan un solo ticket`() = runTest {
        val venta = cobrada()
        marcarTicket(EstadoTrabajo.IMPRESO)
        val puerta = CompletableDeferred<Unit>()
        val lenta = object : Transaccion {
            override suspend fun <T> ejecutar(bloque: suspend () -> T): T {
                puerta.await()
                return bloque()
            }
        }
        val caso = Reimprimir(lenta, e.ventas, e.impresoras, e.ajustes, e.trabajos, e.auditoria, e.reloj, e.ids, e.quien, e.exigirPermiso)
        val lento = TicketViewModel(e.ventas, e.emisores, e.trabajos, caso, e.numerosOperacion, e.intentos)
        lento.abrir(venta.id)
        lento.reimprimir()
        assertTrue(lento.reimprimiendo.value)
        lento.reimprimir()
        puerta.complete(Unit)
        assertEquals(2, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.TICKET })
        assertTrue(!lento.reimprimiendo.value)
    }
}
