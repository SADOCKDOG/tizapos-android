package es.laterraza.tpv.application.fiscal

import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.EstadoEnAeat
import es.laterraza.tpv.domain.fiscal.EstadoGlobalAeat
import es.laterraza.tpv.domain.fiscal.EstadoRegistroAeat
import es.laterraza.tpv.domain.fiscal.InstantaneaFiscal
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.flow.Flow

data class RegistroFiscalPendiente(val id: String, val xml: String, val cadenaOrden: Long)

data class LoteFiscal(
    val id: String,
    /** Fencing token: invalida a los trabajadores de reservas anteriores del mismo lote. */
    val leaseToken: String,
    val cabecera: CabeceraRemision,
    val registros: List<RegistroFiscalPendiente>,
    val requestXml: String?,
)

data class EstadoEnvioFiscal(
    val pendientes: Int,
    val proximoIntentoTs: Long?,
    val ultimaPeticionId: String?,
    val ultimoCsv: String?,
)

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
    suspend fun proximoEnvioTs(): Long?
    fun observarEstado(): Flow<EstadoEnvioFiscal>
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
