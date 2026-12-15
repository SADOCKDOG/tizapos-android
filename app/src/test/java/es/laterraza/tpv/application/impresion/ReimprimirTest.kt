package es.laterraza.tpv.application.impresion

import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReimprimirTest {

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }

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
