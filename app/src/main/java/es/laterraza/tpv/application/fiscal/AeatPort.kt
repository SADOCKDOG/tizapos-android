package es.laterraza.tpv.application.fiscal

import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.EstadoEnAeat

/** Lo que se sabe tras llamar a la AEAT: su respuesta, o por qué no la hay. */
sealed interface ResultadoEnvio<out T> {
    data class Recibida<T>(val respuesta: T) : ResultadoEnvio<T>
    data class Fallo(val error: ErrorEnvioFiscal) : ResultadoEnvio<Nothing>
}

/** La factura tal como la identifica la AEAT: emisor, serie y número, y fecha `dd-MM-yyyy`. */
data class FacturaEnAeat(val idEmisor: String, val numSerie: String, val fechaExpedicion: String)

/** Lo que la AEAT tiene guardado de una factura; [estado] es null si no la tiene. */
data class RespuestaConsulta(val estado: EstadoEnAeat?, val huella: String?)

/**
 * El servicio VERI*FACTU de la AEAT. Nunca lanza por un fallo de red o de la respuesta (salvo la cancelación de la
 * corrutina): lo devuelve como [ResultadoEnvio.Fallo].
 */
interface AeatPort {
    /** Envía la petición ya guardada de [lote], byte a byte, y empareja cada línea de la respuesta con su registro. */
    suspend fun registrar(lote: LoteFiscal): ResultadoEnvio<RespuestaRemision>

    /** Pregunta por una factura ya enviada, para salir de dudas tras un envío sin respuesta. */
    suspend fun consultar(obligado: DatosObligadoAeat, factura: FacturaEnAeat): ResultadoEnvio<RespuestaConsulta>
}
