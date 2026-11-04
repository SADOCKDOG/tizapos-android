package es.laterraza.tpv.ui.core.avisos

import android.util.Log
import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.impresion.AvisosImpresion
import es.laterraza.tpv.application.impresion.ConsultarSinImprimir
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.impresion.ReimprimirFallido
import es.laterraza.tpv.application.impresion.SaludImpresoras
import es.laterraza.tpv.application.impresion.VistaAvisos
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn

/** Los chips de impresoras de Sala y Cuenta (§7): uno para las dos pantallas. */
class AvisosImpresionViewModel(
    private val salud: SaludImpresoras,
    impresoras: PrinterRepository,
    ajustes: AjustesRepository,
    catalogo: CatalogRepository,
    trabajos: PrintJobRepository,
    sinImprimir: ConsultarSinImprimir,
    private val reintentar: suspend (String) -> Unit,
    private val reimprimirFallido: ReimprimirFallido,
    minutos: Flow<Long>,
    reloj: Clock,
) : VistaModeloBase() {

    val estado: StateFlow<VistaAvisos> = AvisosImpresion(salud, impresoras, ajustes, catalogo, trabajos, sinImprimir, reloj)
        .observar(minutos)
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
