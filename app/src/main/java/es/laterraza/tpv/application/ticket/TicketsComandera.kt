package es.laterraza.tpv.application.ticket

import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.venta.Venta
import javax.inject.Inject

/** El detalle de un ticket para el móvil: la venta tal como se cobró, dónde y quién la cobró. */
data class DetalleTicket(val venta: Venta, val donde: String, val cobradoPor: String)

/**
 * Los tickets que la caja enseña a los móviles (spec 2026-12-18): los de hoy, de todos los camareros, solo para
 * consultar. Reutiliza la lista de la pantalla Tickets de la tablet; el detalle solo de un ticket de hoy.
 */
class TicketsComandera @Inject constructor(
    private val consultar: ConsultarTickets,
    private val ventas: SaleRepository,
    private val empleados: EmpleadosRepository,
) {
    suspend fun hoy(): TicketsDelDia = consultar.delDia()

    suspend fun detalle(ventaId: String): DetalleTicket {
        val resumen = hoy().tickets.firstOrNull { it.ventaId == ventaId } ?: throw ErrorCuenta.NoEncontrado("ese ticket de hoy")
        val venta = ventas.venta(ventaId) ?: throw ErrorCuenta.NoEncontrado("ese ticket de hoy")
        return DetalleTicket(venta, resumen.donde, empleados.empleado(venta.empleadoId)?.nombre ?: venta.empleadoId)
    }
}
