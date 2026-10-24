package es.laterraza.tpv.application.lan

import kotlinx.coroutines.flow.StateFlow

/** Lo que el QR necesita del servidor: dónde está y qué certificado presenta. */
data class DireccionServidor(val host: String, val puerto: Int, val huella: String)

sealed interface EstadoServidor {
    data object Parado : EstadoServidor
    data class Escuchando(val puerto: Int, val huella: String) : EstadoServidor
    data class Fallo(val motivo: String) : EstadoServidor
}

interface InfoServidor {
    val estado: StateFlow<EstadoServidor>

    /** null si el servidor no escucha o la tablet no tiene IP en la red local. */
    fun direccion(): DireccionServidor?
}
