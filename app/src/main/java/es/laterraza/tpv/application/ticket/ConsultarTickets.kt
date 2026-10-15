package es.laterraza.tpv.application.ticket

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import javax.inject.Inject

/** Una fila de la lista de tickets: lo justo para reconocer el cobro. */
data class ResumenTicket(
    val ventaId: String,
    val ticket: String,
    val ts: Long,
    /** «Mesa I3» o «Barra»: el nombre de barra se olvida al cobrar (dato personal). */
    val donde: String,
    val metodo: MetodoPago,
    val total: Cents,
)

/** Los tickets de un día del bar, `desde <= ts < hasta`, del más reciente al más antiguo. */
data class TicketsDelDia(val desde: Long, val hasta: Long, val esHoy: Boolean, val tickets: List<ResumenTicket>) {
    val total: Cents get() = tickets.fold(Cents.ZERO) { suma, t -> suma + t.total }
}

/**
 * Lo cobrado en un día, solo para consultar. No es el cierre de caja (fase 4):
 * no suma por turno ni por forma de pago y no cambia nada.
 */
class ConsultarTickets @Inject constructor(
    private val ventas: SaleRepository,
    private val cuentas: OrderRepository,
    private val catalogo: CatalogRepository,
    private val reloj: Clock,
) {
    /** El día del bar que contiene [ts]; sin argumento, hoy. */
    suspend fun delDia(ts: Long = reloj.ahora()): TicketsDelDia {
        val hoy = reloj.inicioDelDia(reloj.ahora())
        // Nunca un día futuro: «siguiente» desde hoy se queda en hoy.
        val desde = minOf(reloj.inicioDelDia(ts), hoy)
        // 26 h pasan del día siguiente aunque el día tenga 25 (cambio de hora).
        val hasta = reloj.inicioDelDia(desde + 26 * HORA)
        val mesas = mutableMapOf<String, String?>()
        val tickets = ventas.ventasEntre(desde, hasta).map { v ->
            val cuenta = cuentas.cuenta(v.cuentaId)
            val donde = when {
                cuenta == null -> "—"
                cuenta.mesaId != null ->
                    "Mesa " + (cuenta.mesaNombre ?: mesas.getOrPut(cuenta.mesaId) { catalogo.mesa(cuenta.mesaId)?.nombre } ?: "")
                else -> "Barra"
            }
            ResumenTicket(v.id, v.ticket, v.ts, donde, v.pago.metodo, v.total)
        }
        return TicketsDelDia(desde, hasta, esHoy = desde == hoy, tickets)
    }

    /** El día anterior al que empieza en [desde]. */
    suspend fun anterior(desde: Long): TicketsDelDia = delDia(desde - 1)

    /** El día siguiente al que acaba en [hasta]; si sería mañana, hoy. */
    suspend fun siguiente(hasta: Long): TicketsDelDia = delDia(hasta)

    private companion object {
        const val HORA = 3_600_000L
    }
}
