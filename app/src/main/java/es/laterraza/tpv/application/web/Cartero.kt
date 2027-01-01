package es.laterraza.tpv.application.web

/** Lleva una carta ya escrita a la web configurada, firmada. */
interface Cartero {
    /** No lanza, salvo la cancelación. */
    suspend fun enviar(numero: Long, cuerpo: String): ResultadoEnvio
}

sealed interface ResultadoEnvio {
    data object Ok : ResultadoEnvio

    /** La web no acepta la firma, o aquí no hay ninguna que valga. */
    data object ClaveMala : ResultadoEnvio

    /** Hay clave, pero ahora no se ha podido leer: no se ha mandado nada y más tarde puede ir bien. */
    data object ClaveNoLeida : ResultadoEnvio

    /** La web ya tiene el número [ultimo], igual o mayor. */
    data class Atrasado(val ultimo: Long) : ResultadoEnvio

    /** La web no admite el tamaño o la forma de esta carta: repetirla no sirve. */
    data object CartaRechazada : ResultadoEnvio

    /** Contesta algo que no es el receptor de la carta. */
    data object NoEsLaWeb : ResultadoEnvio

    /** El servidor de la web falla o está ocupado. */
    data object WebAveriada : ResultadoEnvio

    /** El certificado de la web no vale: mal instalado, otra red por medio o la fecha de la tablet. */
    data object ConexionNoSegura : ResultadoEnvio

    /** No hay dirección o ya no se puede usar: no se ha mandado nada. */
    data object DireccionNoPermitida : ResultadoEnvio

    data object SinConexion : ResultadoEnvio
}
