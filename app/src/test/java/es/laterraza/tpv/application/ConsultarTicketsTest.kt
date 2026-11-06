package es.laterraza.tpv.application

import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.application.ticket.ConsultarTickets
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsultarTicketsTest {

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }
    private val consultar = ConsultarTickets(e.ventas, e.cuentas, e.catalogo, e.reloj)

    private val dia = 86_400_000L
    private val hoy = e.reloj.inicioDelDia(Ejemplos.T0)

    private suspend fun cobrarMesa(): Venta {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        c = e.enviar(c.id, c.version)
        return e.cobrar(c.id, c.version, Cents.of(10)).venta
    }

    private suspend fun cobrarBarra(nombre: String): Venta {
        var c = e.abrirBarra(nombre)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        return e.cobrar(c.id, c.version, Cents.of(5)).venta
    }

    @Test
    fun `renombrar la mesa no cambia los tickets ya cobrados`() = runTest {
        cobrarMesa()
        val renombrada = FakeCatalogo(mesas = listOf(Ejemplos.I1.copy(nombre = "I9")))
        val tickets = ConsultarTickets(e.ventas, e.cuentas, renombrada, e.reloj).delDia().tickets
        assertEquals(listOf("Mesa I1"), tickets.map { it.donde })
    }

    @Test
    fun `hoy lista lo cobrado del más reciente al más antiguo, con dónde y cómo se pagó, sin el nombre de barra`() = runTest {
        val mesa = cobrarMesa()
        e.reloj.ts += 60_000
        val barra = cobrarBarra("Juan")

        val d = consultar.delDia()

        assertTrue(d.esHoy)
        assertEquals(hoy, d.desde)
        assertEquals(hoy + dia, d.hasta)
        assertEquals(listOf(barra.id, mesa.id), d.tickets.map { it.ventaId })
        assertEquals(listOf("Barra", "Mesa I1"), d.tickets.map { it.donde })
        assertEquals(barra.ticket, d.tickets.first().ticket)
        assertEquals(MetodoPago.EFECTIVO, d.tickets.first().metodo)
        assertEquals(mesa.total + barra.total, d.total)
    }

    @Test
    fun `cada día lleva solo sus ventas y se puede ir hacia atrás y volver`() = runTest {
        val ayer = cobrarMesa()
        e.reloj.ts += dia
        // La caja de ayer se cierra y se abre la de hoy: sin eso, hoy no se cobra.
        e.almacenPin.pin = "1234"
        e.cerrarTurno("1234", Recuento.deTotal(e.prepararCierre().arqueo.esperado), null, null)
        e.abrirCaja()
        val deHoy = cobrarBarra("Ana")

        val hoyD = consultar.delDia()
        assertEquals(listOf(deHoy.id), hoyD.tickets.map { it.ventaId })

        val ayerD = consultar.anterior(hoyD.desde)
        assertFalse(ayerD.esHoy)
        assertEquals(hoyD.desde - dia, ayerD.desde)
        assertEquals(listOf(ayer.id), ayerD.tickets.map { it.ventaId })

        assertEquals(hoyD, consultar.siguiente(ayerD.hasta))
    }

    @Test
    fun `desde hoy no se pasa a mañana`() = runTest {
        val hoyD = consultar.delDia()
        assertEquals(hoyD, consultar.siguiente(hoyD.hasta))
    }

    @Test
    fun `un día sin ventas sale vacío y a cero`() = runTest {
        val d = consultar.anterior(consultar.delDia().desde)
        assertTrue(d.tickets.isEmpty())
        assertEquals(Cents.ZERO, d.total)
    }
}
