package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/** Lo que enseña Gestión › Ventas por camarero: las jornadas elegidas (null mientras carga) y una fila por camarero. */
data class VistaVentasCamarero(
    val desde: LocalDate? = null,
    val hasta: LocalDate? = null,
    val filas: List<LineaResumen> = emptyList(),
) {
    val tickets: Int get() = filas.sumOf { it.tickets }
    val total: Cents get() = filas.fold(Cents.ZERO) { a, f -> a + f.importe }
}

/**
 * Un día o un rango de jornadas de negocio; al abrir la pestaña por primera vez, la de hoy. Solo se ve dentro de
 * Gestión, es decir, el encargado. Crearlo no consulta nada: se crea al arrancar la app.
 */
class VentasCamareroViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaVentasCamarero())
    val estado: StateFlow<VistaVentasCamarero> = _estado.asStateFlow()

    /** La última consulta en marcha: una elección nueva la sustituye, para que no gane una anterior que tarde más. */
    private var carga: Job? = null

    /** La jornada en curso. */
    fun hoy() = consultar { val d = casos.ventasPorCamarero.hoy(); d to d }

    fun elegirDia(dia: LocalDate) = elegirRango(dia, dia)

    /** Las dos fechas en cualquier orden. */
    fun elegirRango(una: LocalDate, otra: LocalDate) = consultar { minOf(una, otra) to maxOf(una, otra) }

    fun diaAnterior() {
        val desde = _estado.value.desde ?: return
        elegirDia(desde.minusDays(1))
    }

    fun diaSiguiente() {
        val hasta = _estado.value.hasta ?: return
        elegirDia(hasta.plusDays(1))
    }

    /** Al abrir la pestaña: la primera vez, hoy; después, las mismas fechas otra vez, por lo cobrado mientras tanto. */
    fun abrir() {
        val desde = _estado.value.desde
        val hasta = _estado.value.hasta
        if (desde == null || hasta == null) hoy() else elegirRango(desde, hasta)
    }

    private fun consultar(fechas: suspend () -> Pair<LocalDate, LocalDate>) {
        carga?.cancel()
        carga = lanzar {
            val (desde, hasta) = fechas()
            _estado.value = VistaVentasCamarero(desde, hasta, casos.ventasPorCamarero(desde, hasta))
        }
    }
}
