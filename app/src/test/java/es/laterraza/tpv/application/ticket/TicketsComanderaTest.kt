package es.laterraza.tpv.application.ticket

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Lo que la caja da a los móviles de los tickets: los de hoy, de todos, y el detalle de uno de hoy. */
class TicketsComanderaTest {

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }
    private val tickets = TicketsComandera(ConsultarTickets(e.ventas, e.cuentas, e.catalogo, e.reloj), e.ventas, e.empleados)

    private suspend fun cobrarMesa(): Venta {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        c = e.enviar(c.id, c.version)
        return e.cobrar(c.id, c.version, Cents.of(10)).venta
    }

    @Test
    fun `hoy da los tickets del día y el detalle dice dónde, qué llevaba y quién cobró`() = runTest {
        val venta = cobrarMesa()
        val hoy = tickets.hoy()
        assertEquals(listOf(venta.ticket), hoy.tickets.map { it.ticket })

        val d = tickets.detalle(venta.id)
        assertEquals("Mesa I1", d.donde)
        assertEquals(venta.ticket, d.venta.ticket)
        assertEquals(listOf(2 to "Caña"), d.venta.lineas.map { it.cantidad to it.nombre })
        assertEquals(MetodoPago.EFECTIVO, d.venta.pago.metodo)
        assertEquals(e.empleados.empleado(venta.empleadoId)?.nombre ?: venta.empleadoId, d.cobradoPor)
    }

    @Test
    fun `el detalle de un ticket que no es de hoy o que no existe se rechaza`() = runTest {
        val venta = cobrarMesa()
        esperaError<ErrorCuenta.NoEncontrado> { tickets.detalle("no-existe") }
        e.reloj.ts += 86_400_000L
        assertEquals(emptyList<String>(), tickets.hoy().tickets.map { it.ticket })
        esperaError<ErrorCuenta.NoEncontrado> { tickets.detalle(venta.id) }
    }
}
