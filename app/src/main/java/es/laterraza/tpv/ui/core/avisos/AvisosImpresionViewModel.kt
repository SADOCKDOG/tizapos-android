package es.laterraza.tpv.ui.core.avisos

import android.util.Log
import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.impresion.ConsultarSinImprimir
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.impresion.ReimprimirFallido
import es.laterraza.tpv.application.impresion.Salud
import es.laterraza.tpv.application.impresion.SaludImpresoras
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn

/** Los chips de impresoras de Sala y Cuenta (§7): uno para las dos pantallas. */
@OptIn(ExperimentalCoroutinesApi::class)
class AvisosImpresionViewModel(
    private val salud: SaludImpresoras,
    impresoras: PrinterRepository,
    ajustes: AjustesRepository,
    private val catalogo: CatalogRepository,
    trabajos: PrintJobRepository,
    private val sinImprimir: ConsultarSinImprimir,
    private val reintentar: suspend (String) -> Unit,
    private val reimprimirFallido: ReimprimirFallido,
    minutos: Flow<Long>,
    reloj: Clock,
) : VistaModeloBase() {

    private class Entrada(
        val salud: Salud,
        val impresoras: List<Impresora>,
        val cajaId: String?,
        val pendientes: List<TrabajoImpresion>,
        val fallidos: List<TrabajoImpresion>,
    )

    /** Al cambiar de día se deja de contar lo de ayer. */
    private val fallidos = minutos.map { reloj.inicioDelDia(it) }.distinctUntilChanged()
        .flatMapLatest { trabajos.observarFallidosDesde(it) }

    val estado: StateFlow<VistaAvisos> = combine(
        salud.estado, impresoras.observar(), ajustes.observar(Ajuste.IMPRESORA_CAJA), trabajos.observarPendientes(), fallidos,
    ) { s, l, cajaId, p, f -> Entrada(s, l, cajaId, p, f) }
        .mapLatest { x ->
            val donde = sinImprimir.impresoraDe(x.pendientes + x.fallidos, x.salud.caidas)
            avisos(
                x.impresoras, x.cajaId, catalogo.puestos(), x.salud,
                x.pendientes.map { it to donde[it.id] }, x.fallidos.map { it to donde[it.id] },
            )
        }
        // Si la base falla, los chips se quedan como estaban y se vuelve a intentar.
        .retryWhen { causa, _ ->
            Log.w("AvisosImpresion", "No se ha podido calcular el estado de las impresoras; se reintenta", causa)
            delay(ESPERA_AVERIA_MS)
            true
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, VistaAvisos())

    fun reintentarAhora(id: String) {
        lanzar { reintentar(id) }
    }

    fun reimprimirFallidos(id: String) {
        lanzar {
            val n = reimprimirFallido.deImpresora(id, salud.caidas())
            avisar(
                when (n) {
                    0 -> "No hay nada que reimprimir"
                    1 -> "1 enviado otra vez"
                    else -> "$n enviados otra vez"
                },
            )
        }
    }
}
