package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VistaTicket(val ventaId: String? = null, val venta: Venta? = null, val cargada: Boolean = false)

/** La venta no cambia una vez emitida: se lee una vez, sin observarla. */
class TicketViewModel(private val ventas: SaleRepository) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaTicket())
    val estado: StateFlow<VistaTicket> = _estado.asStateFlow()

    fun abrir(ventaId: String) {
        if (_estado.value.ventaId == ventaId) return
        _estado.value = VistaTicket(ventaId)
        lanzar {
            val venta = try {
                ventas.venta(ventaId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sin venta la pantalla enseña «No se encuentra este ticket» en vez del spinner sin fin.
                if (_estado.value.ventaId == ventaId) _estado.value = VistaTicket(ventaId, null, cargada = true)
                throw e
            }
            if (_estado.value.ventaId == ventaId) _estado.value = VistaTicket(ventaId, venta, cargada = true)
        }
    }
}
