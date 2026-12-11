package es.laterraza.tpv.domain.fiscal

/** Resultado global comunicado por AEAT; no representa el estado del transporte. */
enum class EstadoGlobalAeat {
    CORRECTO,
    PARCIALMENTE_CORRECTO,
    INCORRECTO,
}

/** Resultado individual de una línea del envío. */
enum class EstadoRegistroAeat {
    CORRECTO,
    ACEPTADO_CON_ERRORES,
    INCORRECTO,
}

/** Estado local de la transmisión, separado del resultado fiscal devuelto por AEAT. */
enum class EstadoTransporteFiscal {
    PENDIENTE,
    EN_CURSO,
    RESPUESTA_RECIBIDA,
    ERROR_REINTENTABLE,
    TIMEOUT_INDETERMINADO,
    ERROR_FINAL,
}

sealed interface ErrorEnvioFiscal {
    data object Configuracion : ErrorEnvioFiscal
    data object SoapClient : ErrorEnvioFiscal
    data object SoapServer : ErrorEnvioFiscal
    data object Timeout : ErrorEnvioFiscal
    data object Red : ErrorEnvioFiscal
    data object RespuestaInvalida : ErrorEnvioFiscal
}
