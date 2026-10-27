package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.personal.CasosPersonal
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** Alta (id null) o cambio de PIN de un empleado ya dado de alta (el nombre no se toca). */
data class FichaEmpleado(
    val id: String?,
    val nombre: String,
    val pin: String = "",
    val repetido: String = "",
    val errores: List<ErrorCampo> = emptyList(),
)

data class VistaPersonal(
    val empleados: List<Empleado> = emptyList(),
    val ficha: FichaEmpleado? = null,
    val cargada: Boolean = false,
)

class PersonalGestionViewModel(private val casos: CasosPersonal) : VistaModeloBase() {

    private val ficha = MutableStateFlow<FichaEmpleado?>(null)

    val estado: StateFlow<VistaPersonal> = combine(casos.consultar(), ficha) { l, f -> VistaPersonal(l, f, cargada = true) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, VistaPersonal())

    fun nuevo() = ficha.update { FichaEmpleado(null, "") }

    fun cambiarPin(e: Empleado) = ficha.update { FichaEmpleado(e.id, e.nombre) }

    fun cambiar(f: FichaEmpleado) = ficha.update { f }

    fun cerrarFicha() = ficha.update { null }

    private var guardando = false

    fun guardar() {
        val f = ficha.value ?: return
        if (guardando) return
        guardando = true
        lanzar {
            try {
                if (f.id == null) {
                    casos.alta(f.nombre, f.pin, f.repetido)
                    avisar("Empleado añadido")
                } else {
                    casos.cambiarPin(f.id, f.pin, f.repetido)
                    avisar("PIN de ${f.nombre} cambiado")
                }
                cerrarFicha()
            } catch (e: ErrorCuenta.DatosNoValidos) {
                ficha.update { it?.copy(errores = e.errores) }
            } finally {
                guardando = false
            }
        }
    }

    fun darDeBaja(e: Empleado) = lanzar {
        casos.baja(e.id)
        avisar("${e.nombre} dado de baja")
    }

    fun recuperar(e: Empleado) = lanzar {
        casos.recuperar(e.id)
        avisar("${e.nombre} recuperado")
    }
}
