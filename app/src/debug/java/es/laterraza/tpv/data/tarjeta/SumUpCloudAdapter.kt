package es.laterraza.tpv.data.tarjeta

import es.laterraza.tpv.application.tarjeta.CardPaymentPort
import es.laterraza.tpv.application.tarjeta.ChargeRequest
import es.laterraza.tpv.application.tarjeta.ChargeResult
import es.laterraza.tpv.application.tarjeta.ProviderRef
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * El lector de SumUp por su Cloud API, solo en la app de pruebas (sandbox). Las llamadas son las de
 * `tools/sumup_sandbox.py`.
 *
 * Nunca lanza: un error de red, un tiempo agotado o un 5xx dan [ChargeResult.Unknown], y cada llamada HTTP
 * tiene su propio límite ([timeoutPeticionMs]) para que [charge] siempre termine. SumUp no deja mandar una
 * referencia propia en el checkout (solo `affiliate.foreign_transaction_id`, que exige una clave de afiliado):
 * sin [ProviderRef], [queryStatus] no puede buscar el cobro y devuelve `Unknown` (spec §4.2).
 */
class SumUpCloudAdapter(
    private val cliente: HttpClient,
    private val base: String,
    private val apiKey: String,
    private val comercio: String,
    private val lector: String,
    private val intervaloMs: Long = 2_000,
    private val esperaMaxMs: Long = 90_000,
    private val timeoutPeticionMs: Long = 15_000,
) : CardPaymentPort {

    override val proveedor = ProveedorTarjeta.SUMUP

    private class Respuesta(val estado: Int, val cuerpo: JsonElement?) {
        val exitosa get() = estado in 200..299
    }

    override suspend fun charge(request: ChargeRequest, alReferencia: suspend (ProviderRef) -> Unit): ChargeResult {
        val cuerpo = buildJsonObject {
            put("description", request.descripcion)
            put("total_amount", buildJsonObject {
                put("currency", "EUR")
                put("minor_unit", 2)
                put("value", request.importe.value)
            })
        }
        val r = llamar(HttpMethod.Post, "/v0.1/merchants/$comercio/readers/$lector/checkout", cuerpo)
            ?: return ChargeResult.Unknown(null)
        if (!r.exitosa) {
            // 408 y 5xx: no sabemos si el lector recibió el importe. El resto es un rechazo claro.
            return if (r.estado == 408 || r.estado >= 500) ChargeResult.Unknown(null)
            else ChargeResult.Declined(null, "SumUp rechazó el cobro (HTTP ${r.estado})")
        }
        val id = r.cuerpo.texto("data", "client_transaction_id") ?: return ChargeResult.Unknown(null)
        val ref = ProviderRef(id)
        try {
            alReferencia(ref)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ChargeResult.Unknown(ref)
        }
        val limite = System.nanoTime() + esperaMaxMs * 1_000_000
        while (System.nanoTime() < limite) {
            delay(intervaloMs)
            val estado = queryStatus(request.referenciaCliente, ref)
            if (estado !is ChargeResult.Unknown) return estado
        }
        // Se acabó la espera sin resultado: se pide al lector que deje de esperar la tarjeta, por si acaso (lo que
        // conteste no cambia nada). El resultado sigue desconocido: se comprueba o se resuelve a mano.
        cancel(ref)
        return ChargeResult.Unknown(ref)
    }

    override suspend fun queryStatus(referenciaCliente: String, ref: ProviderRef?): ChargeResult {
        if (ref == null) return ChargeResult.Unknown(null)
        val r = llamar(HttpMethod.Get, "/v2.1/merchants/$comercio/transactions", null, "client_transaction_id" to ref.valor)
        if (r == null || !r.exitosa) return ChargeResult.Unknown(ref)
        return when (r.cuerpo.texto("status")) {
            "SUCCESSFUL" -> {
                val codigo = r.cuerpo.texto("transaction_code")
                if (codigo.isNullOrBlank()) ChargeResult.Unknown(ref) else ChargeResult.Approved(ref, codigo)
            }
            "FAILED" -> ChargeResult.Declined(ref, null)
            "CANCELLED" -> ChargeResult.Cancelled(ref)
            else -> ChargeResult.Unknown(ref)
        }
    }

    override suspend fun cancel(ref: ProviderRef?): Boolean =
        llamar(HttpMethod.Post, "/v0.1/merchants/$comercio/readers/$lector/terminate", null)?.exitosa == true

    /** null si la llamada falla o se agota; nunca lanza (salvo la cancelación de la corrutina). */
    private suspend fun llamar(
        metodo: HttpMethod,
        ruta: String,
        cuerpo: JsonObject?,
        consulta: Pair<String, String>? = null,
    ): Respuesta? = try {
        withTimeout(timeoutPeticionMs) {
            val resp = cliente.request(base + ruta) {
                method = metodo
                header(HttpHeaders.Authorization, "Bearer $apiKey")
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                if (consulta != null) parameter(consulta.first, consulta.second)
                if (cuerpo != null) {
                    contentType(ContentType.Application.Json)
                    setBody(cuerpo.toString())
                }
            }
            val texto = resp.bodyAsText()
            Respuesta(resp.status.value, runCatching { Json.parseToJsonElement(texto) }.getOrNull())
        }
    } catch (e: TimeoutCancellationException) {
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** Sin la clave ni el comercio. */
    override fun toString() = "SumUpCloudAdapter(lector=$lector)"

    private fun JsonElement?.texto(vararg ruta: String): String? {
        var actual: JsonElement? = this
        for (k in ruta) actual = (actual as? JsonObject)?.get(k)
        return (actual as? JsonPrimitive)?.contentOrNull
    }
}
