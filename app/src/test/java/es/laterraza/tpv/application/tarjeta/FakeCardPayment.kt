package es.laterraza.tpv.application.tarjeta

import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred

/** Lo que hace [FakeCardPayment] en una llamada. Se programa en una cola, una entrada por llamada. */
sealed interface RespuestaFake {
    /** Devuelve este resultado. */
    data class Resultado(val resultado: ChargeResult) : RespuestaFake

    /** Lanza una [IOException] (error de red). */
    data class Error(val mensaje: String = "sin red") : RespuestaFake

    /** Suspende hasta que se libere [puerta] y entonces actúa como [despues]. */
    data class Espera(val puerta: CompletableDeferred<Unit>, val despues: RespuestaFake) : RespuestaFake
}

/** Una llamada registrada al datáfono falso. */
sealed interface LlamadaFake {
    data class Charge(val request: ChargeRequest) : LlamadaFake
    data class QueryStatus(val referenciaCliente: String, val ref: ProviderRef?) : LlamadaFake
    data class Cancel(val ref: ProviderRef?) : LlamadaFake
}

/**
 * Datáfono falso, solo para pruebas: cada llamada a [charge] y [queryStatus] saca la siguiente respuesta de su cola
 * (sin respuesta programada lanza [IllegalStateException]). [cancelarDevuelve] es lo que contesta [cancel].
 * Registra las llamadas en [llamadas].
 */
class FakeCardPayment(override val proveedor: ProveedorTarjeta = ProveedorTarjeta.FAKE) : CardPaymentPort {
    private val colaCharge = ArrayDeque<RespuestaFake>()
    private val colaQuery = ArrayDeque<RespuestaFake>()

    val llamadas = mutableListOf<LlamadaFake>()
    var cancelarDevuelve: Boolean = true

    /** La referencia que [charge] entrega a `alReferencia` antes del resultado; null = no la entrega. */
    var referenciaAlCobrar: ProviderRef? = ProviderRef("prov-fake")

    fun programarCharge(vararg respuestas: RespuestaFake) = respuestas.forEach { colaCharge.addLast(it) }
    fun programarQuery(vararg respuestas: RespuestaFake) = respuestas.forEach { colaQuery.addLast(it) }

    fun cobrarAprobado(ref: String = "prov-fake", codigo: String = "TX-FAKE") =
        programarCharge(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef(ref), codigo)))

    val cobros: List<LlamadaFake.Charge> get() = llamadas.filterIsInstance<LlamadaFake.Charge>()
    val consultas: List<LlamadaFake.QueryStatus> get() = llamadas.filterIsInstance<LlamadaFake.QueryStatus>()
    val cancelaciones: List<LlamadaFake.Cancel> get() = llamadas.filterIsInstance<LlamadaFake.Cancel>()

    override suspend fun charge(request: ChargeRequest, alReferencia: suspend (ProviderRef) -> Unit): ChargeResult {
        llamadas += LlamadaFake.Charge(request)
        val respuesta = colaCharge.removeFirstOrNull() ?: error("FakeCardPayment: sin respuesta programada para charge")
        referenciaAlCobrar?.let { alReferencia(it) }
        return ejecutar(respuesta)
    }

    override suspend fun queryStatus(referenciaCliente: String, ref: ProviderRef?): ChargeResult {
        llamadas += LlamadaFake.QueryStatus(referenciaCliente, ref)
        val respuesta = colaQuery.removeFirstOrNull() ?: error("FakeCardPayment: sin respuesta programada para queryStatus")
        return ejecutar(respuesta)
    }

    override suspend fun cancel(ref: ProviderRef?): Boolean {
        llamadas += LlamadaFake.Cancel(ref)
        return cancelarDevuelve
    }

    private suspend fun ejecutar(respuesta: RespuestaFake): ChargeResult = when (respuesta) {
        is RespuestaFake.Resultado -> respuesta.resultado
        is RespuestaFake.Error -> throw IOException(respuesta.mensaje)
        is RespuestaFake.Espera -> {
            respuesta.puerta.await()
            ejecutar(respuesta.despues)
        }
    }
}
