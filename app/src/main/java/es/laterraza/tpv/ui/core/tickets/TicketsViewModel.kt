package es.laterraza.tpv.ui.core.tickets

import es.laterraza.tpv.application.caja.ReimprimirCierre
import es.laterraza.tpv.application.caja.TurnosRepository
import es.laterraza.tpv.application.impresion.ConsultarSinImprimir
import es.laterraza.tpv.application.impresion.Reimprimir
import es.laterraza.tpv.application.impresion.ReimprimirFallido
import es.laterraza.tpv.application.ticket.ConsultarTickets
import es.laterraza.tpv.application.ticket.TicketsDelDia
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.caja.numeroZ
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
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
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

data class FilaTicket(val ventaId: String, val hora: String, val ticket: String, val donde: String, val pago: String, val total: String)

/** Una fila de Tickets › Cierres: un Z. */
data class FilaCierre(val turnoId: String, val z: String, val jornada: String, val total: String, val descuadre: String)

enum class Filtro { DIA, SIN_IMPRIMIR, CIERRES }

/** Un papel que no salió hoy. El cajón no se reimprime: [reimprimible] es false. */
data class FilaSinImprimir(val trabajoId: String, val hora: String, val que: String, val error: String, val reimprimible: Boolean)

data class VistaTickets(
    val cargada: Boolean = false,
    /** «Miércoles 14/10/2026». */
    val dia: String = "",
    val esHoy: Boolean = true,
    val filas: List<FilaTicket> = emptyList(),
    val total: String = "",
    val filtro: Filtro = Filtro.DIA,
    val sinImprimir: List<FilaSinImprimir> = emptyList(),
    val cierres: List<FilaCierre> = emptyList(),
    /** El resumen del Z que se está viendo, o null. */
    val detalle: DetalleCierre? = null,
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
    private val sinImprimir: ConsultarSinImprimir,
    private val reimprimirFallido: ReimprimirFallido,
    private val turnos: TurnosRepository,
    private val reimprimirCierreCaso: ReimprimirCierre,
) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaTickets())
    val estado: StateFlow<VistaTickets> = _estado.asStateFlow()

    /** El día que se está viendo; null es hoy. */
    private var actual: TicketsDelDia? = null
    private var carga: Job? = null

    private val formatoDia = DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy", Locale.forLanguageTag("es-ES"))
    private val formatoHora = DateTimeFormatter.ofPattern("HH:mm")

    /** Desde la Sala: lo siguiente que se cargue es hoy, en «Tickets del día». */
    fun entrar() {
        actual = null
        _estado.value = _estado.value.copy(filtro = Filtro.DIA, detalle = null)
    }

    /** Vuelve a leer el día que se está viendo (hoy si no hay ninguno): al volver de un ticket puede haber más. */
    fun recargar() {
        if (_estado.value.filtro == Filtro.SIN_IMPRIMIR) cargarSinImprimir()
        if (_estado.value.filtro == Filtro.CIERRES) cargarCierres()
        cargar { actual?.let { consultar.delDia(it.desde) } ?: consultar.delDia() }
    }

    fun ver(f: Filtro) {
        _estado.value = _estado.value.copy(filtro = f)
        if (f == Filtro.SIN_IMPRIMIR) cargarSinImprimir()
        if (f == Filtro.CIERRES) cargarCierres()
    }

    /** El Z guardado de un turno; null si no hay o no se puede leer. */
    private suspend fun resumenDe(turnoId: String): ResumenCaja? {
        val json = turnos.resumenGuardado(turnoId) ?: return null
        return try {
            Json.decodeFromString(ResumenCaja.serializer(), json)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun cargarCierres() {
        lanzar {
            val filas = turnos.observarCerrados().first().mapNotNull { t ->
                val cierre = t.cerrado ?: return@mapNotNull null
                FilaCierre(
                    t.id, numeroZ(cierre.numeroZ), textoJornada(t.jornada),
                    resumenDe(t.id)?.total?.format() ?: "—", descuadreDe(cierre.descuadre),
                )
            }
            _estado.value = _estado.value.copy(cierres = filas)
        }
    }

    /** Tocar una fila: el resumen tal como se guardó al cerrar, sin recalcular. */
    fun verCierre(turnoId: String) {
        lanzar {
            val turno = turnos.turno(turnoId)?.takeIf { it.cerrado != null } ?: throw ErrorCuenta.NoEncontrado("el cierre")
            val resumen = resumenDe(turnoId)
            if (resumen == null) {
                avisar("No se puede leer el resumen de este cierre")
            } else {
                _estado.value = _estado.value.copy(detalle = detalleDeCierre(turno, resumen, zona))
            }
        }
    }

    fun cerrarDetalle() {
        _estado.value = _estado.value.copy(detalle = null)
    }

    /** Como reimprimir un ticket: el aviso dice si sale como copia, y los errores (sin impresora de caja) van al mensaje. */
    fun reimprimirCierre(turnoId: String) {
        if (!_reimprimiendo.compareAndSet(false, true)) return
        lanzar {
            val copia = try {
                reimprimirCierreCaso(turnoId)
            } finally {
                _reimprimiendo.value = false
            }
            avisar(if (copia) "Copia del cierre enviada a la impresora" else "Cierre enviado a la impresora")
        }
    }

    fun reimprimirTrabajo(id: String) {
        lanzar {
            reimprimirFallido(id)
            avisar("Enviado a la impresora")
            cargarSinImprimir()
        }
    }

    private fun cargarSinImprimir() {
        lanzar {
            val filas = sinImprimir.describir(sinImprimir.delDia()).map { s ->
                FilaSinImprimir(
                    s.trabajo.id,
                    Instant.ofEpochMilli(s.trabajo.creadoTs).atZone(zona).format(formatoHora),
                    s.que,
                    s.trabajo.ultimoError ?: "",
                    s.trabajo.tipo != TipoTrabajo.CAJON,
                )
            }
            _estado.value = _estado.value.copy(sinImprimir = filas)
        }
    }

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
                _estado.value = vista(d).copy(filtro = _estado.value.filtro, sinImprimir = _estado.value.sinImprimir)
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
