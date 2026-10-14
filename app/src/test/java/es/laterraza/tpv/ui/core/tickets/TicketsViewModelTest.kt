package es.laterraza.tpv.ui.core.tickets

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.ticket.ConsultarTickets
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.ReglaMain
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TicketsViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario()
    private val dia = 86_400_000L

    // FakeReloj cuenta los días en UTC: la vista usa la misma zona para que cuadren.
    private val vm by lazy { TicketsViewModel(ConsultarTickets(e.ventas, e.cuentas, e.catalogo, e.reloj), ZoneOffset.UTC) }

    private suspend fun cobrarMesa(): Venta {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        return e.cobrar(c.id, c.version, Cents.of(5)).venta
    }

    @Test
    fun `al entrar enseña los tickets de hoy con hora, mesa, pago y total`() = runTest {
        val venta = cobrarMesa()

        vm.entrar()
        vm.recargar()

        val v = vm.estado.value
        assertTrue(v.cargada)
        assertTrue(v.esHoy)
        // T0 es el jueves 9 de octubre de 2025, a las 08:53 UTC.
        assertEquals("Jueves 09/10/2025", v.dia)
        val fila = v.filas.single()
        assertEquals(FilaTicket(venta.id, "08:53", venta.ticket, "Mesa I1", "Efectivo", venta.total.format()), fila)
        assertEquals(venta.total.format(), v.total)
    }

    @Test
    fun `las flechas cambian de día, no pasan de hoy, y al volver a entrar se vuelve a hoy`() = runTest {
        cobrarMesa()
        e.reloj.ts += dia
        vm.entrar()
        vm.recargar()
        assertTrue(vm.estado.value.filas.isEmpty())

        vm.anterior()
        assertFalse(vm.estado.value.esHoy)
        assertEquals(1, vm.estado.value.filas.size)

        // Volver de un ticket recarga el mismo día, no hoy.
        vm.recargar()
        assertFalse(vm.estado.value.esHoy)

        vm.siguiente()
        assertTrue(vm.estado.value.esHoy)
        vm.siguiente()
        assertTrue(vm.estado.value.esHoy)

        vm.anterior()
        vm.entrar()
        vm.recargar()
        assertTrue(vm.estado.value.esHoy)
    }

    @Test
    fun `si la base falla deja de cargar y avisa`() = runTest {
        val rota = object : SaleRepository by e.ventas {
            override suspend fun ventasEntre(desde: Long, hasta: Long): List<Venta> = throw IllegalStateException("base rota")
        }
        val roto = TicketsViewModel(ConsultarTickets(rota, e.cuentas, e.catalogo, e.reloj), ZoneOffset.UTC)

        roto.recargar()

        assertTrue(roto.estado.value.cargada)
        assertEquals(MENSAJE_FALLO_INESPERADO, roto.mensaje.value)
    }
}
