package es.laterraza.tpv.application.fiscal

import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.EstadoEnAeat
import es.laterraza.tpv.domain.fiscal.EstadoGlobalAeat
import es.laterraza.tpv.domain.fiscal.EstadoRegistroAeat
import es.laterraza.tpv.domain.fiscal.InstantaneaFiscal
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.flow.Flow

/** Lleva datos fiscales: no se escribe en ningún log. */
data class RegistroFiscalPendiente(
    val id: String,
    val xml: String,
    val cadenaOrden: Long,
    val factura: FacturaEnAeat,
    val huella: String,
)

data class LoteFiscal(
    val id: String,
    /** Fencing token: invalida a los trabajadores de reservas anteriores del mismo lote. */
    val leaseToken: String,
    val cabecera: CabeceraRemision,
    val registros: List<RegistroFiscalPendiente>,
    val requestXml: String?,
    /** Cuántas veces ha fallado ya el envío. */
    val intentos: Int = 0,
)

data class EstadoEnvioFiscal(
    val pendientes: Int,
    val proximoIntentoTs: Long?,
    val ultimaPeticionId: String?,
    val ultimoCsv: String?,
    /** Por qué está detenida la cola, si lo está: no se envía nada hasta reanudarla. */
    val detenidaPor: String? = null,
    /** Por qué falló el último intento de lo que sigue pendiente (clave de [ErrorEnvioFiscal]). */
    val ultimoError: String? = null,
)

/** Una factura que la AEAT ha rechazado, o aceptado con errores, y que alguien tiene que mirar. */
data class FacturaConAviso(val numSerie: String, val aceptada: Boolean, val codigos: List<String>)

data class ResultadoRegistroAeat(
    val recordId: String,
    val estado: EstadoRegistroAeat,
    val codigosError: List<String>,
    val mensajesMinimizados: List<String>,
    /** Rechazado por repetido: cómo consta en la AEAT el registro que ya tenía. */
    val duplicado: EstadoEnAeat? = null,
)

data class RespuestaRemision(
    val idPeticion: String?,
    val csv: String?,
    val tiempoEsperaEnvio: Int?,
    val resultadoGlobal: EstadoGlobalAeat,
    val registros: List<ResultadoRegistroAeat>,
)

interface FiscalDeliveryRepository {
    suspend fun reservarLote(ahora: Long, limite: Int): LoteFiscal?
    suspend fun guardarPeticion(idPeticionLocal: String, leaseToken: String, requestXml: String)
    suspend fun guardarRespuesta(idPeticionLocal: String, leaseToken: String, respuesta: RespuestaRemision, recibidaTs: Long)
    suspend fun reprogramar(
        idPeticionLocal: String,
        leaseToken: String,
        registroIds: List<String>,
        proximoIntentoTs: Long,
        error: ErrorEnvioFiscal,
    )
    /** La AEAT no admite la petición: la cola se queda parada en este lote hasta [reanudar]. */
    suspend fun detener(idPeticionLocal: String, leaseToken: String, error: ErrorEnvioFiscal)

    /** Vuelve a intentar desde [ahora] el lote en el que se paró la cola. Sin ninguno, no hace nada. */
    suspend fun reanudar(ahora: Long)

    /** Cuándo toca enviar; null si no hay nada pendiente o la cola está detenida. */
    suspend fun proximoEnvioTs(): Long?
    fun observarEstado(): Flow<EstadoEnvioFiscal>

    /** Las últimas facturas que piden atención, la más reciente primero. */
    fun observarAvisos(): Flow<List<FacturaConAviso>>
}

data class EmisionFiscalPreparada(
    val instantanea: InstantaneaFiscal,
    val xmlPayload: String,
    val qrPayload: String,
)

/** API explícita fiscal; el método legacy `SaleRepository.registrar` sigue siendo ensayo. */
interface FiscalSaleRepository {
    suspend fun registrarFiscal(venta: Venta, preparada: EmisionFiscalPreparada)
}
