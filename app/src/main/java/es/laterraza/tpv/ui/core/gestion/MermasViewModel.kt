package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.textoCantidad
import es.laterraza.tpv.domain.inventario.valorMovimiento
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Una fila del informe: por motivo, sin cantidad; por producto, con ella y la marca «sin coste». */
data class FilaInformeMermas(val texto: String, val cantidad: String?, val valor: String, val sinCoste: Boolean = false)

/** Un recuento confirmado en la lista de «Recuentos». */
data class FilaRecuentoPasado(val id: String, val fecha: String, val quien: String, val ajustados: Int, val valor: Cents)

/** El detalle de un recuento pasado: lo contado, el teórico y la diferencia de cada producto contado. */
data class DetalleRecuentoPasado(val fecha: String, val filas: List<FilaDiferencia>)

data class VistaMermas(
    /** Las jornadas del informe; null hasta abrir «Mermas». */
    val desde: LocalDate? = null,
    val hasta: LocalDate? = null,
    val total: Cents = Cents.ZERO,
    val porMotivo: List<FilaInformeMermas> = emptyList(),
    val porProducto: List<FilaInformeMermas> = emptyList(),
    /** Los confirmados, del más reciente al más antiguo; vacía hasta abrir «Recuentos». */
    val recuentos: List<FilaRecuentoPasado> = emptyList(),
    val detalle: DetalleRecuentoPasado? = null,
)

private val FECHA_HORA_RECUENTO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/**
 * Gestión › Stock › Mermas (el informe, spec §5) y › Recuentos (los confirmados y su detalle, spec §4.4). Solo leen.
 * Crear el ViewModel no consulta nada: el informe se pide al abrir «Mermas» ([abrirMermas]) y la lista al abrir
 * «Recuentos» ([abrirRecuentos]).
 */
class MermasViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaMermas())
    val estado: StateFlow<VistaMermas> = _estado.asStateFlow()

    /** La última consulta del informe: una elección nueva la sustituye. */
    private var carga: Job? = null

    // --- Informe ---

    /** Al abrir «Mermas»: la primera vez, el mes en curso; después, las mismas fechas otra vez. */
    fun abrirMermas() {
        val desde = _estado.value.desde
        val hasta = _estado.value.hasta
        if (desde != null && hasta != null) {
            elegirRango(desde, hasta)
            return
        }
        consultar {
            val hoy = casos.jornada.hoy()
            hoy.withDayOfMonth(1) to hoy.withDayOfMonth(hoy.lengthOfMonth())
        }
    }

    /** Las dos fechas en cualquier orden. */
    fun elegirRango(una: LocalDate, otra: LocalDate) = consultar { minOf(una, otra) to maxOf(una, otra) }

    private fun consultar(fechas: suspend () -> Pair<LocalDate, LocalDate>) {
        carga?.cancel()
        carga = lanzar {
            val (desde, hasta) = fechas()
            val informe = casos.informeDeMermas(desde, hasta)
            val unidades = casos.stock.todos().associate { it.id to it.unidad }
            _estado.update {
                it.copy(
                    desde = desde,
                    hasta = hasta,
                    total = informe.total,
                    porMotivo = informe.porMotivo.map { m -> FilaInformeMermas(m.texto, null, m.valor.format()) },
                    porProducto = informe.porProducto.map { p ->
                        FilaInformeMermas(
                            p.texto,
                            p.cantidad?.let { c -> textoCantidad(c, unidades[p.clave] ?: UnidadStock.UD) },
                            p.valor.format(),
                            sinCoste = p.clave in informe.sinCoste,
                        )
                    },
                )
            }
        }
    }

    // --- Recuentos ---

    /** Al abrir «Recuentos»: los confirmados, con quién, los ajustados y el valor de la diferencia. */
    fun abrirRecuentos() = lanzar {
        val nombres = casos.empleados.todos().associate { it.id to it.nombre }
        val filas = casos.consultarRecuentos.confirmados().map { r ->
            val lineas = casos.consultarRecuentos.detalle(r.id).filter { it.contado != null && it.teorico != null }
            val diferencias = lineas.map { it.contado!! - it.teorico!! }
            val valor = lineas.sumOf { l ->
                val d = l.contado!! - l.teorico!!
                val v = valorMovimiento(d, l.costeUnitario).value
                if (d.value < 0) -v else v
            }
            val quien = r.cerradoPor ?: r.empezadoPor
            FilaRecuentoPasado(
                r.id, fecha(r.cerradoTs ?: r.empezadoTs), nombres[quien] ?: quien, diferencias.count { it.value != 0L }, Cents(valor),
            )
        }
        _estado.update { it.copy(recuentos = filas) }
    }

    /** Al tocar un recuento: su detalle, solo de los productos contados. */
    fun verRecuento(id: String) {
        val fila = _estado.value.recuentos.firstOrNull { it.id == id } ?: return
        lanzar {
            val productos = casos.stock.todos().associateBy { it.id }
            val filas = casos.consultarRecuentos.detalle(id).filter { it.contado != null && it.teorico != null }.map { l ->
                val p = productos[l.productoId]
                val d = l.contado!! - l.teorico!!
                val v = valorMovimiento(d, l.costeUnitario)
                filaDiferencia(
                    l.productoId, p?.nombre ?: l.productoId, p?.unidad ?: UnidadStock.UD, l.contado, l.teorico,
                    if (d.value < 0) Cents(-v.value) else v,
                )
            }
            _estado.update { it.copy(detalle = DetalleRecuentoPasado(fila.fecha, filas)) }
        }
    }

    fun cerrarDetalle() = _estado.update { it.copy(detalle = null) }

    /** Al salir de la pantalla: se cierra el detalle; las fechas del informe se recuerdan. */
    fun cerrar() {
        carga?.cancel()
        carga = null
        _estado.update { it.copy(detalle = null) }
    }

    private fun fecha(ts: Long): String = Instant.ofEpochMilli(ts).atZone(casos.zona).format(FECHA_HORA_RECUENTO)
}
