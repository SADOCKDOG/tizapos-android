package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class VistaCalendario(
    val calendario: Calendario? = null,
    val carta: CartaGestion? = null,
    val elegida: String? = null,
    val ficha: Franja? = null,
    /** La ficha tal como se abrió, para saber si hay cambios que descartar. */
    val original: Franja? = null,
    val descartar: Boolean = false,
    val errores: List<ErrorCampo> = emptyList(),
) {
    val franja: Franja? get() = elegida?.let { calendario?.franja(it) }
}

class CalendarioViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(VistaCalendario())

    val estado: StateFlow<VistaCalendario> =
        combine(casos.calendario.observar(), casos.gestionCarta.observar(), local) { cal, carta, l ->
            l.copy(calendario = cal, carta = carta, elegida = l.elegida ?: cal.normales.firstOrNull()?.id)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCalendario())

    fun elegir(franjaId: String) { local.value = local.value.copy(elegida = franjaId) }

    fun editar(franjaId: String) {
        val f = estado.value.calendario?.franja(franjaId)
        local.value = local.value.copy(elegida = franjaId, ficha = f, original = f, descartar = false, errores = emptyList())
    }

    fun nueva() {
        val f = Franja("", "", Franja.TODOS_LOS_DIAS, 13 * 60, 16 * 60, conCocina = true)
        local.value = local.value.copy(ficha = f, original = f, descartar = false, errores = emptyList())
    }

    fun cambiarFicha(f: Franja) { local.value = local.value.copy(ficha = f, errores = emptyList()) }

    fun cerrarFicha() { local.value = local.value.copy(ficha = null, original = null, descartar = false, errores = emptyList()) }

    fun pedirCerrarFicha() {
        val v = local.value
        if (v.ficha != null && v.ficha != v.original) local.value = v.copy(descartar = true) else cerrarFicha()
    }

    fun seguirEditando() { local.value = local.value.copy(descartar = false) }

    fun descartarFicha() = cerrarFicha()

    fun guardarFicha() = lanzar {
        val f = local.value.ficha ?: return@lanzar
        try {
            val guardada = casos.guardarFranja(f)
            local.value = local.value.copy(ficha = null, original = null, descartar = false, errores = emptyList(), elegida = guardada.id)
            avisar("Franja guardada")
        } catch (e: ErrorCuenta.DatosNoValidos) {
            local.value = local.value.copy(errores = e.errores)
        } catch (e: ErrorCuenta.FranjasSePisan) {
            local.value = local.value.copy(errores = emptyList()) // el choque sale por el mensaje; no quedan errores viejos
            throw e
        }
    }

    /** Solo las diferencias: la franja se lee de nuevo al guardar, así dos toques rápidos no se pisan. */
    private fun fijar(anadir: Set<String>, quitar: Set<String>) = lanzar {
        val f = estado.value.franja ?: return@lanzar
        casos.cambiarNoDisponibles(f.id, anadir, quitar)
    }

    fun cambiarNoDisponible(productoId: String, noDisponible: Boolean) =
        if (noDisponible) fijar(setOf(productoId), emptySet()) else fijar(emptySet(), setOf(productoId))

    private fun platosActivos(familiaId: String): Set<String> =
        estado.value.carta?.platos.orEmpty().filter { it.activo && it.producto.familiaId == familiaId }.map { it.producto.id }.toSet()

    fun cambiarFamilia(familiaId: String, noDisponible: Boolean) {
        val platos = platosActivos(familiaId)
        if (noDisponible) fijar(platos, emptySet()) else fijar(emptySet(), platos)
    }

    fun copiarDe(origenId: String) {
        val origen = estado.value.calendario?.franja(origenId)?.noDisponibles ?: return
        val actual = estado.value.franja?.noDisponibles ?: return
        val activos = estado.value.carta?.platos.orEmpty().filter { it.activo }.map { it.producto.id }.toSet()
        fijar((origen - actual).filter { it in activos }.toSet(), actual - origen)
    }
}
