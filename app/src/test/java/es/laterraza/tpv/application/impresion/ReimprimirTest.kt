package es.laterraza.tpv.application.impresion

import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.maquetaTicket
import es.laterraza.tpv.domain.impresion.lineas
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.EncadenamientoFiscal
import es.laterraza.tpv.domain.fiscal.IdentidadSif
import es.laterraza.tpv.domain.fiscal.InstantaneaFiscal
import es.laterraza.tpv.domain.fiscal.QrFiscal
import es.laterraza.tpv.domain.fiscal.TipoRemision
import es.laterraza.tpv.domain.fiscal.construirUrlVerificacion
import es.laterraza.tpv.domain.fiscal.registroAltaDe
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI
import java.time.ZoneId

class ReimprimirTest {

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }
    private val madrid = ZoneId.of("Europe/Madrid")
    private var cajaConfigurada = false

    private suspend fun cobrada(): Venta {
        if (!cajaConfigurada) {
            e.configurarCaja()
            cajaConfigurada = true
        }
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        return e.cobrar(c.id, c.version, Cents.of(5)).venta
    }

    private fun marcarTicket(estado: EstadoTrabajo) {
        e.trabajos.flujo.value = e.trabajos.flujo.value.map { if (it.tipo == TipoTrabajo.TICKET) it.copy(estado = estado) else it }
    }

    private fun ventaFiscal(venta: Venta, nombre: String, nif: String): Venta {
        val fiscal = venta.copy(
            serieId = "F",
            datosFactura = DatosFactura(
                TipoDocumentoFactura.COMPLETA_ART_6,
                DestinatarioFiscal(nombre, "Calle Sintética 1", IdentificacionDestinatario(nif = nif)),
            ),
        )
        val emisor = Ejemplos.EMISOR
        val snapshot = InstantaneaFiscal(
            venta = fiscal,
            emisor = emisor,
            sistema = IdentidadSif("Productor sintético", "X0000000T", "TPV", "01", "1.0", "test-1", true, false, false),
            cabeceraRemision = CabeceraRemision(DatosObligadoAeat(emisor.titular, emisor.nif), TipoRemision.VOLUNTARIA),
            encadenamiento = EncadenamientoFiscal(null),
            registroAlta = registroAltaDe(fiscal, emisor.nif, "", fiscal.ts),
            generadoTs = fiscal.ts,
        )
        val qr = construirUrlVerificacion(
            QrFiscal.desde(snapshot),
            URI("https://prewww2.aeat.es/wlpl/TIKE-CONT/ValidarQR"),
        ).toASCIIString()
        return fiscal.copy(qrPayload = qr)
    }

    private fun assertTicketFiscal(venta: Venta, nombre: String, otroNombre: String, emisor: Emisor) {
        val documento = maquetaTicket(
            venta, emisor, madrid, 48, copia = true,
            datosFactura = venta.datosFactura, qrPayload = venta.qrPayload,
        )
        assertTrue(documento.bloques.any { it is Bloque.CodigoQr && it.url == venta.qrPayload })
        val lineas = documento.lineas(48)
        assertTrue(lineas.any { it.contains(venta.ticket) })
        assertTrue(lineas.any { it.contains(nombre) })
        assertFalse(lineas.any { it.contains(otroNombre) })
    }

    @Test
    fun `dos facturas distintas se reimprimen intercaladas con su QR serie y destinatario originales`() = runTest {
        val originalA = ventaFiscal(cobrada(), "Cliente Alfa", "X1234567L")
        val originalB = ventaFiscal(cobrada(), "Cliente Beta", "Y7654321K")
        e.ventas.ventas[originalA.id] = originalA
        e.ventas.ventas[originalB.id] = originalB
        marcarTicket(EstadoTrabajo.IMPRESO)

        assertTrue(e.reimprimir(originalA.id))
        val copiaA1 = e.ventas.venta(originalA.id)!!
        assertTicketFiscal(copiaA1, "Cliente Alfa", "Cliente Beta", Ejemplos.EMISOR)
        assertTrue(e.trabajos.flujo.value.last { it.tipo == TipoTrabajo.TICKET && it.origenId == originalA.id }.esCopia)
        marcarTicket(EstadoTrabajo.IMPRESO)

        assertTrue(e.reimprimir(originalB.id))
        val copiaB = e.ventas.venta(originalB.id)!!
        assertTicketFiscal(copiaB, "Cliente Beta", "Cliente Alfa", Ejemplos.EMISOR)
        assertTrue(e.trabajos.flujo.value.last { it.tipo == TipoTrabajo.TICKET && it.origenId == originalB.id }.esCopia)
        marcarTicket(EstadoTrabajo.IMPRESO)

        assertTrue(e.reimprimir(originalA.id))
        val copiaA2 = e.ventas.venta(originalA.id)!!
        assertTicketFiscal(copiaA2, "Cliente Alfa", "Cliente Beta", Ejemplos.EMISOR)
        assertTrue(e.trabajos.flujo.value.last { it.tipo == TipoTrabajo.TICKET && it.origenId == originalA.id }.esCopia)
        assertEquals(originalA.qrPayload, copiaA2.qrPayload)
        assertEquals(originalB.qrPayload, copiaB.qrPayload)
        assertEquals(originalA.ticket, copiaA2.ticket)
        assertEquals(originalB.ticket, copiaB.ticket)
        assertTrue(originalA.ticket.startsWith("F-"))
        assertTrue(originalB.ticket.startsWith("F-"))
        assertNotEquals(originalA.qrPayload, originalB.qrPayload)
    }

    @Test
    fun `la reimpresion mantiene el mismo registro fiscal de la venta`() = runTest {
        val qr = "https://prewww2.aeat.es/wlpl/TIKE-CONT/ValidarQR?nif=X1234567L&numserie=T-000001&fecha=09-10-2025&importe=1.50"
        val venta = cobrada().copy(qrPayload = qr)
        e.ventas.ventas[venta.id] = venta
        marcarTicket(EstadoTrabajo.IMPRESO)

        assertTrue(e.reimprimir(venta.id))
        val reimpresa = e.ventas.venta(venta.id)
        assertEquals(qr, reimpresa?.qrPayload)
        assertEquals(venta.datosFactura, reimpresa?.datosFactura)
        assertEquals(venta.id, e.trabajos.flujo.value.last { it.tipo == TipoTrabajo.TICKET }.origenId)
    }

    @Test
    fun `si el ticket ya salió la reimpresión es COPIA`() = runTest {
        val venta = cobrada()
        marcarTicket(EstadoTrabajo.IMPRESO)
        assertTrue(e.reimprimir(venta.id))
        val tickets = e.trabajos.flujo.value.filter { it.tipo == TipoTrabajo.TICKET }
        assertEquals(listOf(false, true), tickets.map { it.esCopia })
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.CAJON })
    }

    @Test
    fun `si el ticket no llegó a salir se reencola el mismo`() = runTest {
        val venta = cobrada()
        marcarTicket(EstadoTrabajo.FALLIDO)
        assertFalse(e.reimprimir(venta.id))
        val ticket = e.trabajos.flujo.value.single { it.tipo == TipoTrabajo.TICKET }
        assertEquals(EstadoTrabajo.PENDIENTE, ticket.estado)
        assertEquals(0, ticket.intentos)
        assertFalse(ticket.esCopia)
        assertEquals("0", e.auditoria.eventos.single { it.tipo == TipoEvento.TICKET_REIMPRESO }.datos["copia"])
    }

    @Test
    fun `si la copia no llegó a salir se reencola la copia`() = runTest {
        val venta = cobrada()
        marcarTicket(EstadoTrabajo.IMPRESO)
        assertTrue(e.reimprimir(venta.id))
        e.trabajos.flujo.value = e.trabajos.flujo.value.map {
            if (it.tipo == TipoTrabajo.TICKET && it.esCopia) it.copy(estado = EstadoTrabajo.FALLIDO) else it
        }
        assertTrue(e.reimprimir(venta.id))
        val tickets = e.trabajos.flujo.value.filter { it.tipo == TipoTrabajo.TICKET }
        assertEquals(listOf(EstadoTrabajo.IMPRESO, EstadoTrabajo.PENDIENTE), tickets.map { it.estado })
        assertEquals(listOf(false, true), tickets.map { it.esCopia })
        assertEquals(listOf("1", "1"), e.auditoria.eventos.filter { it.tipo == TipoEvento.TICKET_REIMPRESO }.map { it.datos["copia"] })
    }

    @Test
    fun `deja el evento de reimpresión con el número`() = runTest {
        val venta = cobrada()
        marcarTicket(EstadoTrabajo.IMPRESO)
        e.reimprimir(venta.id)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.TICKET_REIMPRESO }
        assertEquals(TipoEntidad.VENTA, ev.tipoEntidad)
        assertEquals(venta.id, ev.entidadId)
        assertEquals("T-000001", ev.datos["ticket"])
        assertEquals("1", ev.datos["copia"])
    }

    @Test
    fun `no toca la serie ni las ventas`() = runTest {
        val venta = cobrada()
        marcarTicket(EstadoTrabajo.IMPRESO)
        e.reimprimir(venta.id)
        assertEquals(1, e.ventas.ventas.size)
        assertEquals(2L, e.ventas.siguienteNumero("T"))
    }

    @Test
    fun `sin impresora de caja no encola`() = runTest {
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.reimprimir("v1") }
        assertEquals(SIN_IMPRESORA_CAJA, fallo.message)
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `un ticket que no existe`() = runTest {
        e.configurarCaja()
        esperaError<ErrorCuenta.NoEncontrado> { e.reimprimir("no-existe") }
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `si el ticket original sigue pendiente no encola nada ni deja evento`() = runTest {
        val venta = cobrada()
        val antes = e.trabajos.flujo.value.size
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.reimprimir(venta.id) }
        assertEquals(TICKET_AUN_IMPRIMIENDO, fallo.message)
        assertEquals("El ticket aún se está imprimiendo", fallo.message)
        assertEquals(antes, e.trabajos.flujo.value.size)
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.TICKET })
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.TICKET_REIMPRESO })
    }
}
