package es.laterraza.tpv.ui.core.tickets

import es.laterraza.tpv.application.impresion.Reimprimir
import es.laterraza.tpv.application.ticket.ConsultarTickets
import es.laterraza.tpv.application.ticket.TicketsDelDia
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FilaTicket(val ventaId: String, val hora: String, val ticket: String, val donde: String, val pago: String, val total: String)

data class VistaTickets(
    val cargada: Boolean = false,
    /** «Miércoles 14/10/2026». */
    val dia: String = "",
    val esHoy: Boolean = true,
    val filas: List<FilaTicket> = emptyList(),
    val total: String = "",
)

fun textoPago(m: MetodoPago): String = when (m) {
    MetodoPago.EFECTIVO -> "Efectivo"
    MetodoPago.TARJETA -> "Tarjeta"
    MetodoPago.TARJETA_MANUAL -> "Tarjeta (manual)"
    MetodoPago.A_CUENTA -> "A cuenta"
}

/** Los tickets de un día, para consultar. Al entrar desde la Sala se vuelve a hoy. */
class TicketsViewModel(
    private val consultar: ConsultarTickets,
    private val zona: ZoneId,
    private val reimprimirCaso: Reimprimir,
) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaTickets())
    val estado: StateFlow<VistaTickets> = _estado.asStateFlow()

    /** El día que se está viendo; null es hoy. */
    private var actual: TicketsDelDia? = null
    private var carga: Job? = null

    private val formatoDia = DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy", Locale.forLanguageTag("es-ES"))
    private val formatoHora = DateTimeFormatter.ofPattern("HH:mm")

    /** Desde la Sala: lo siguiente que se cargue es hoy. */
    fun entrar() {
        actual = null
    }

    /** Vuelve a leer el día que se está viendo (hoy si no hay ninguno): al volver de un ticket puede haber más. */
    fun recargar() = cargar { actual?.let { consultar.delDia(it.desde) } ?: consultar.delDia() }

    fun anterior() {
        val d = actual ?: return
        cargar { consultar.anterior(d.desde) }
    }

    fun siguiente() {
        val d = actual ?: return
        if (!d.esHoy) cargar { consultar.siguiente(d.hasta) }
    }

    private val _reimprimiendo = MutableStateFlow(false)

    /** Hay una reimpresión en curso: los botones se deshabilitan hasta que existe el trabajo. */
    val reimprimiendo: StateFlow<Boolean> = _reimprimiendo.asStateFlow()

    fun reimprimir(ventaId: String) {
        if (!_reimprimiendo.compareAndSet(false, true)) return
        lanzar {
            val copia = try {
                reimprimirCaso(ventaId)
            } finally {
                _reimprimiendo.value = false
            }
            avisar(if (copia) "Copia enviada a la impresora" else "Ticket enviado a la impresora")
        }
    }

    private fun cargar(leer: suspend () -> TicketsDelDia) {
        // Si se pulsa ‹ varias veces seguidas, gana la última.
        carga?.cancel()
        carga = lanzar {
            try {
                val d = leer()
                actual = d
                _estado.value = vista(d)
            } finally {
                // Si la base falla, la pantalla deja el spinner y `lanzar` avisa.
                if (!_estado.value.cargada) _estado.value = _estado.value.copy(cargada = true)
            }
        }
    }

    private fun vista(d: TicketsDelDia): VistaTickets {
        val dia = Instant.ofEpochMilli(d.desde).atZone(zona).format(formatoDia).replaceFirstChar { it.uppercase() }
        return VistaTickets(
            cargada = true,
            dia = dia,
            esHoy = d.esHoy,
            filas = d.tickets.map { t ->
                FilaTicket(
                    t.ventaId,
                    Instant.ofEpochMilli(t.ts).atZone(zona).format(formatoHora),
                    t.ticket, t.donde, textoPago(t.metodo), t.total.format(),
                )
            },
            total = d.total.format(),
        )
    }
}
