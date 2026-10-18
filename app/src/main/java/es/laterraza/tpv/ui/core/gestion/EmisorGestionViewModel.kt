package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.emisor.cabeceraTicket
import es.laterraza.tpv.domain.emisor.erroresEmisor
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.domain.impresion.COLUMNAS_PANTALLA
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class VistaEmisorGestion(
    val vigente: Emisor? = null,
    val borrador: BorradorEmisor = BorradorEmisor(),
    val errores: List<ErrorCampo> = emptyList(),
    val cargada: Boolean = false,
) {
    /** El encabezado tal como saldría con lo escrito; con titular o NIF sin rellenar, el aviso. */
    val vistaPrevia: List<String>
        get() {
            val valido = erroresEmisor(borrador).none { it.campo == "titular" || it.campo == "nif" }
            return cabeceraTicket(if (valido) borrador.aEmisor("", 0L, "") else null, COLUMNAS_PANTALLA)
        }
}

/** Lo que se ha escrito y aún no se ha guardado; null es «lo que hay guardado». */
private data class EdicionEmisor(val borrador: BorradorEmisor? = null, val errores: List<ErrorCampo> = emptyList())

class EmisorGestionViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(EdicionEmisor())

    val estado: StateFlow<VistaEmisorGestion> = combine(casos.consultarEmisor(), local) { vigente, l ->
        VistaEmisorGestion(vigente, l.borrador ?: vigente?.borrador() ?: BorradorEmisor(), l.errores, cargada = true)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaEmisorGestion())

    fun cambiar(b: BorradorEmisor) {
        local.value = local.value.copy(borrador = b)
    }

    fun guardar() {
        val b = estado.value.borrador
        lanzar {
            try {
                if (casos.guardarEmisor(b)) {
                    // Sin edición pendiente, la ficha enseña lo guardado: el NIF ya normalizado.
                    local.value = EdicionEmisor()
                    avisar("Datos del bar guardados")
                } else {
                    // Lo escrito equivale a lo guardado: se enseña lo guardado, con el NIF normalizado.
                    local.value = EdicionEmisor()
                    avisar("No hay cambios que guardar")
                }
            } catch (e: ErrorCuenta.DatosNoValidos) {
                local.value = local.value.copy(errores = e.errores)
            }
        }
    }
}
