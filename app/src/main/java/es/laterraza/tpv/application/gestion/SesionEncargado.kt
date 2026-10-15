package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.domain.cuenta.Actor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * La sesión del encargado tras escribir el PIN (especificación, §4). Se
 * cierra a los 5 minutos sin tocar nada o al salir de Gestión. Con ella
 * abierta firma el encargado; sin ella, el camarero genérico.
 *
 * Una por aplicación: el módulo de Hilt la da como singleton.
 */
class SesionEncargado(private val reloj: Clock, private val base: Actor) {

    // Un cerrojo protege el último toque: `tocar` (leer y escribir) no puede pisar a
    // `cerrar` ni a `abrir` desde otro hilo y resucitar una sesión recién cerrada.
    private val cerrojo = Any()
    private var ultimoToque: Long? = null

    private val _estaActiva = MutableStateFlow(false)

    /**
     * Si hay sesión, para quien deba reaccionar al instante al abrirla o cerrarla. La
     * caducidad por tiempo no emite sola: se anota al preguntar con [activa].
     */
    val estaActiva: StateFlow<Boolean> = _estaActiva.asStateFlow()

    fun abrir() {
        synchronized(cerrojo) {
            ultimoToque = reloj.ahora()
            _estaActiva.value = true
        }
    }

    fun tocar() {
        synchronized(cerrojo) {
            if (vigente()) ultimoToque = reloj.ahora()
        }
    }

    fun cerrar() {
        synchronized(cerrojo) {
            ultimoToque = null
            _estaActiva.value = false
        }
    }

    fun activa(): Boolean = synchronized(cerrojo) { vigente() }

    /** Con el cerrojo tomado. Una sesión caducada se da por cerrada. */
    private fun vigente(): Boolean {
        val toque = ultimoToque
        if (toque != null && reloj.ahora() - toque < DURACION_MS) return true
        ultimoToque = null
        _estaActiva.value = false
        return false
    }

    fun actor(): Actor = base.copy(empleadoId = if (activa()) ENCARGADO_ID else CAMARERO_ID)

    companion object {
        const val DURACION_MS = 5 * 60_000L
        const val ENCARGADO_ID = "emp-encargado"
        const val CAMARERO_ID = "emp-camarero"
    }
}
