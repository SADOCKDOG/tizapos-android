package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.domain.cuenta.Actor

/**
 * La sesión del encargado tras escribir el PIN (especificación, §4). Se
 * cierra a los 5 minutos sin tocar nada o al salir de Gestión. Con ella
 * abierta firma el encargado; sin ella, el camarero genérico.
 *
 * Una por aplicación: el módulo de Hilt la da como singleton.
 */
class SesionEncargado(private val reloj: Clock, private val base: Actor) {

    @Volatile private var ultimoToque: Long? = null

    fun abrir() { ultimoToque = reloj.ahora() }

    fun tocar() { if (activa()) ultimoToque = reloj.ahora() }

    fun cerrar() { ultimoToque = null }

    fun activa(): Boolean = ultimoToque?.let { reloj.ahora() - it < DURACION_MS } ?: false

    fun actor(): Actor = base.copy(empleadoId = if (activa()) ENCARGADO_ID else CAMARERO_ID)

    companion object {
        const val DURACION_MS = 5 * 60_000L
        const val ENCARGADO_ID = "emp-encargado"
        const val CAMARERO_ID = "emp-camarero"
    }
}
