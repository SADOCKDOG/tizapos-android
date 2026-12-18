package es.laterraza.tpv.ui.comandera

import es.laterraza.tpv.data.lan.LineaTicketDto
import es.laterraza.tpv.data.lan.TicketDetalleDto
import es.laterraza.tpv.data.lan.TicketResumenDto
import es.laterraza.tpv.data.lan.TicketsHoyDto
import es.laterraza.tpv.data.lan.cliente.CAJA_SIN_ESTA_FUNCION
import es.laterraza.tpv.data.lan.cliente.ErrorComandera
import es.laterraza.tpv.data.lan.cliente.TipoErrorComandera
import es.laterraza.tpv.ui.core.ReglaMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** Los tickets de hoy en el móvil: lista, detalle y el aviso con una caja antigua. */
class TicketsMovilTest {

    @get:Rule val main = ReglaMain()

    private val hoy = TicketsHoyDto(listOf(TicketResumenDto("v1", "T-000007", 0L, "Mesa I1", "EFECTIVO", 300L)), 300L)
    private val detalle = TicketDetalleDto("v1", "T-000007", 0L, "Mesa I1", "EFECTIVO", 300L, "Juan", listOf(LineaTicketDto(2, "Caña", "Caña", 300L, false)))

    private class Fuente(var hoy: TicketsHoyDto, val detalle: TicketDetalleDto, var fallo: ErrorComandera? = null) : FuenteTickets {
        val pedidos = mutableListOf<String>()
        override suspend fun hoy(): TicketsHoyDto = fallo?.let { throw it } ?: hoy
        override suspend fun detalle(ventaId: String): TicketDetalleDto { pedidos += ventaId; return detalle }
    }

    @Test
    fun `carga los de hoy, abre uno y al cerrarlo vuelve a la lista`() {
        val f = Fuente(hoy, detalle)
        val vm = TicketsMovilViewModel(f)
        vm.cargar()
        assertEquals(hoy, vm.estado.value.hoy)
        vm.abrir("v1")
        assertEquals(listOf("v1"), f.pedidos)
        assertEquals(detalle, vm.estado.value.detalle)
        vm.cerrarDetalle()
        assertNull(vm.estado.value.detalle)
        assertEquals(hoy, vm.estado.value.hoy)
    }

    @Test
    fun `con una caja antigua lo dice en la pantalla`() {
        val vm = TicketsMovilViewModel(Fuente(hoy, detalle, ErrorComandera(TipoErrorComandera.RECHAZO, CAJA_SIN_ESTA_FUNCION)))
        vm.cargar()
        assertEquals(CAJA_SIN_ESTA_FUNCION, vm.estado.value.error)
        assertNull(vm.estado.value.hoy)
    }
}
