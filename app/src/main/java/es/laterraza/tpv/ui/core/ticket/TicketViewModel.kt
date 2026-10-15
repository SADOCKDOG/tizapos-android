package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VistaTicket(
    val ventaId: String? = null,
    val venta: Venta? = null,
    val emisor: Emisor? = null,
    val cargada: Boolean = false,
)

/** La venta no cambia una vez emitida: se lee una vez, sin observarla, con el emisor de su momento. */
class TicketViewModel(private val ventas: SaleRepository, private val emisores: EmisorRepository) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaTicket())
    val estado: StateFlow<VistaTicket> = _estado.asStateFlow()

    fun abrir(ventaId: String) {
        if (_estado.value.ventaId == ventaId) return
        _estado.value = VistaTicket(ventaId)
        lanzar {
            val (venta, emisor) = try {
                val v = ventas.venta(ventaId)
                v to v?.emisorId?.let { emisores.emisor(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sin venta la pantalla enseña «No se encuentra este ticket» en vez del spinner sin fin.
                if (_estado.value.ventaId == ventaId) _estado.value = VistaTicket(ventaId, cargada = true)
                throw e
            }
            if (_estado.value.ventaId == ventaId) _estado.value = VistaTicket(ventaId, venta, emisor, cargada = true)
        }
    }
}
