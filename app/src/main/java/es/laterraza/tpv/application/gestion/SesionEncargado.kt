package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.domain.cuenta.Actor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * La sesión del encargado tras escribir el PIN (especificación, §4). Se
 * cierra tras unos minutos sin tocar nada (5 de partida; el encargado lo
 * cambia en Permisos) o al salir de Gestión. Con ella abierta firma el
 * encargado; sin ella, el camarero genérico.
 *
 * Una por aplicación: el módulo de Hilt la da como singleton.
 */
class SesionEncargado(private val reloj: Clock, private val base: Actor) {

    // Un cerrojo protege el último toque: `tocar` (leer y escribir) no puede pisar a
    // `cerrar` ni a `abrir` desde otro hilo y resucitar una sesión recién cerrada.
    private val cerrojo = Any()
    private var ultimoToque: Long? = null

    private val _estaActiva = MutableStateFlow(false)

    @Volatile private var duracionMs = MINUTOS_POR_DEFECTO * 60_000L

    /** Los minutos sin uso que aguanta la sesión, también la que ya está abierta. */
    fun fijarMinutos(minutos: Int) {
        require(minutos in MINUTOS_POSIBLES) { "Minutos de cierre no válidos: $minutos" }
        duracionMs = minutos * 60_000L
    }

    fun minutos(): Int = (duracionMs / 60_000L).toInt()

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
        if (toque != null && reloj.ahora() - toque < duracionMs) return true
        ultimoToque = null
        _estaActiva.value = false
        return false
    }

    fun actor(): Actor = base.copy(empleadoId = if (activa()) ENCARGADO_ID else CAMARERO_ID)

    companion object {
        val MINUTOS_POSIBLES = listOf(2, 5, 10, 15, 30)
        const val MINUTOS_POR_DEFECTO = 5

        /** El ajuste guardado como minutos; sin valor o con uno fuera de la lista, los de partida. */
        fun minutosDe(valor: String?): Int = valor?.toIntOrNull()?.takeIf { it in MINUTOS_POSIBLES } ?: MINUTOS_POR_DEFECTO

        const val ENCARGADO_ID = es.laterraza.tpv.domain.personal.ENCARGADO_ID
        const val CAMARERO_ID = es.laterraza.tpv.domain.personal.CAMARERO_GENERICO_ID
    }
}
