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

/** Cómo consta en la AEAT un registro que ya tiene (al consultarlo o al rechazar un duplicado). */
enum class EstadoEnAeat { CORRECTO, ACEPTADO_CON_ERRORES, ANULADO }

/** Estado local de la transmisión, separado del resultado fiscal devuelto por AEAT. */
enum class EstadoTransporteFiscal {
    PENDIENTE,
    EN_CURSO,
    RESPUESTA_RECIBIDA,
    ERROR_REINTENTABLE,
    TIMEOUT_INDETERMINADO,
    ERROR_FINAL,
}

/** Por qué no hay respuesta de la AEAT. [clave] es lo que se guarda y se apunta: nunca lleva datos de la factura. */
sealed interface ErrorEnvioFiscal {
    val clave: String

    /** Falta el certificado o no se acepta. La AEAT no ha atendido nada. */
    data object Configuracion : ErrorEnvioFiscal {
        override val clave = "CONFIGURACION"
    }

    /** La AEAT rechaza la petición entera; [codigo] es el suyo, si lo dice. Repetirla igual no sirve. */
    data class SoapClient(val codigo: Int? = null) : ErrorEnvioFiscal {
        override val clave get() = "SOAP_CLIENT" + codigo?.let { ":$it" }.orEmpty()
    }

    /** Avería de la AEAT: se reenvía lo mismo más tarde. */
    data class SoapServer(val codigo: Int? = null) : ErrorEnvioFiscal {
        override val clave get() = "SOAP_SERVER" + codigo?.let { ":$it" }.orEmpty()
    }

    /** Se envió, o se empezó a enviar, y no llegó respuesta: la AEAT puede tenerlo o no. */
    data object Timeout : ErrorEnvioFiscal {
        override val clave = "TIMEOUT"
    }

    /** No se llegó a conectar: la AEAT no ha recibido nada. */
    data object Red : ErrorEnvioFiscal {
        override val clave = "RED"
    }

    /** Contestó algo que no se entiende o que no casa con lo enviado: como [Timeout], no se sabe qué tiene. */
    data object RespuestaInvalida : ErrorEnvioFiscal {
        override val clave = "RESPUESTA_INVALIDA"
    }
}
