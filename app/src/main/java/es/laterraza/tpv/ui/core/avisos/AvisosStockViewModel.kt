package es.laterraza.tpv.ui.core.avisos

import android.util.Log
import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.inventario.AvisoStock
import es.laterraza.tpv.application.inventario.ProductoConExistencias
import es.laterraza.tpv.application.inventario.TipoAvisoStock
import es.laterraza.tpv.application.inventario.avisosDeStock
import es.laterraza.tpv.application.pantalla.CartaVigente
import es.laterraza.tpv.application.pantalla.PuertoCuenta
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn

/** Espera antes de volver a calcular los avisos tras un fallo de la base. */
private const val ESPERA_REINTENTO_MS = 5_000L

/** Lo que enseña la insignia «Avisos (N)»: los avisos ya ordenados y si quien está en la tablet puede marcar agotados. */
data class VistaAvisosStock(val avisos: List<AvisoStock> = emptyList(), val puedeMarcar: Boolean = false) {
    /** N de «Avisos (N)»: productos con aviso, no platos. */
    val numero: Int get() = avisos.size

    /** En el color de aviso cuando algo se ha acabado. */
    val destacada: Boolean get() = avisos.any { it.tipo == TipoAvisoStock.SIN_EXISTENCIAS }
}

/**
 * Los avisos de stock de la Sala (spec fase 5 entrega 4, §3): se recalculan con cada cambio de existencias,
 * escandallos, carta o agotados, y nunca marcan ni quitan un agotado por su cuenta. [puerto] es el mismo
 * `PuertoCuentaLocal` de la cuenta: marca y quita a nombre de quien está en la tablet y con su permiso.
 */
class AvisosStockViewModel(
    stock: Flow<List<ProductoConExistencias>>,
    escandallos: Flow<Map<String, List<LineaEscandallo>>>,
    carta: Flow<CartaVigente>,
    private val puerto: PuertoCuenta,
) : VistaModeloBase() {

    val estado: StateFlow<VistaAvisosStock> = combine(stock, escandallos, carta) { productos, porFormato, vigente ->
        // `completa` es la carta activa (platos, familias y formatos de alta) sin filtrar por franja. Lo de fuera de
        // carta que hoy no se ofrece no cuenta: nadie lo puede pedir, así que no hay nada que marcar.
        val deHoy = vigente.completa.copy(
            productos = vigente.completa.productos.filter { !it.fueraDeCarta || it.id in vigente.ofrecidos },
        )
        VistaAvisosStock(
            avisos = avisosDeStock(productos, porFormato, deHoy, vigente.agotados),
            puedeMarcar = vigente.puedeMarcarAgotado,
        )
    }
        // Si la base falla, la insignia se queda como estaba y se vuelve a intentar.
        .retryWhen { causa, _ ->
            Log.w("AvisosStock", "No se han podido calcular los avisos de stock; se reintenta", causa)
            delay(ESPERA_REINTENTO_MS)
            true
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, VistaAvisosStock())

    fun marcar(p: Producto) {
        lanzar { puerto.marcarAgotado(p) }
    }

    fun quitar(p: Producto) {
        lanzar { puerto.quitarAgotado(p) }
    }
}
