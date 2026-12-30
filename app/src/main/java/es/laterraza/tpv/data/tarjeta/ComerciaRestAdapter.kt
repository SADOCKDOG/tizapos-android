package es.laterraza.tpv.data.tarjeta

import es.laterraza.tpv.application.tarjeta.COBRO_NO_ENVIADO
import es.laterraza.tpv.application.tarjeta.CardPaymentPort
import es.laterraza.tpv.application.tarjeta.ChargeRequest
import es.laterraza.tpv.application.tarjeta.ChargeResult
import es.laterraza.tpv.application.tarjeta.ProviderRef
import es.laterraza.tpv.application.tarjeta.PruebaConexion
import es.laterraza.tpv.data.lan.ConfianzaFijada
import es.laterraza.tpv.data.lan.huellaSha256
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** El puerto del servicio de cobro en el datáfono. */
const val PUERTO_COMERCIA = 3000

/** La espera de un cobro: la especificación pide 2 minutos como mínimo. */
const val ESPERA_COBRO_MS = 150_000L

/**
 * El cliente para un datáfono: solo habla con quien tenga el certificado de [huella] (el del terminal es propio y
 * ninguna autoridad lo avala). No sigue redirecciones: la clave no sale hacia otra dirección.
 */
fun clienteComercia(huella: String): HttpClient {
    val contexto = ConfianzaFijada(huella).contexto()
    return HttpClient(Android) {
        engine {
            connectTimeout = 5_000
            socketTimeout = (ESPERA_COBRO_MS + 10_000).toInt()
            sslManager = { conexion ->
                conexion.sslSocketFactory = contexto.socketFactory
                conexion.hostnameVerifier = HostnameVerifier { _, _ -> true }
            }
        }
        followRedirects = false
        expectSuccess = false
    }
}

/**
 * La huella del certificado de lo que contesta en [host]:[puerto], para que el encargado la confirme la primera vez.
 * Solo saluda: no manda la clave ni nada más. null si no contesta o no habla TLS.
 */
suspend fun leerHuella(host: String, puerto: Int): String? = withContext(Dispatchers.IO) {
    var vista: String? = null
    val curioso = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = throw CertificateException()
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            vista = chain.firstOrNull()?.let { huellaSha256(it) }
            // Ya se ha visto: se corta aquí, sin llegar a abrir una conexión con alguien sin confirmar.
            throw CertificateException("Solo se mira la huella")
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    try {
        val contexto = SSLContext.getInstance("TLS").apply { init(null, arrayOf(curioso), SecureRandom()) }
        (contexto.socketFactory.createSocket() as SSLSocket).use {
            it.connect(InetSocketAddress(host, puerto), 5_000)
            it.soTimeout = 5_000
            it.startHandshake()
        }
    } catch (e: Exception) {
        // Lo normal: el saludo se corta a propósito.
    }
    vista
}

/**
 * Un datáfono de Comercia por su InStore Payment REST API 1.9.4, directo por la red del bar. [base] es
 * `https://<dirección>:3000`; [paymentApp], `comercia` o `dummy` (pantallas de prueba del terminal, sin dinero).
 *
 * Nunca lanza. Ante la duda, [ChargeResult.Unknown]: solo se da por no cobrado lo que el terminal dice que no cobró o
 * lo que no llegó a mandarse. La respuesta trae datos de la tarjeta en `additionalData`: no se leen, no se guardan y el
 * cuerpo no sale de aquí. Se manda el importe y nada más: ni camarero, ni cliente, ni mesa.
 */
class ComerciaRestAdapter(
    private val cliente: HttpClient,
    private val base: String,
    private val apiKey: String,
    private val paymentApp: String,
    private val esperaCobroMs: Long = ESPERA_COBRO_MS,
    private val timeoutPeticionMs: Long = 15_000,
) : CardPaymentPort {

    override val proveedor = ProveedorTarjeta.COMERCIA

    /** El último cobro mandado al terminal: `cancelTransaction` no dice cuál y no debe parar el de otra cuenta. */
    private val enTerminal = AtomicReference<String?>(null)

    private sealed interface Respuesta {
        class Llega(val estado: Int, val cuerpo: JsonObject?) : Respuesta {
            val correcta get() = estado in 200..299
            /** Solo de un 2xx o 4xx: un 5xx no aclara nada. */
            val errCode get() = if (estado < 500) cuerpo.entero("errCode") else null
            val claveMala get() = errCode == ERR_CLAVE || (errCode == null && (estado == 401 || estado == 403))
        }
        /** Otro aparato: el saludo TLS falló y no se mandó nada. */
        data object CertificadoDistinto : Respuesta
        data object NoHablaTls : Respuesta
        data object Nada : Respuesta
    }

    override suspend fun charge(request: ChargeRequest, alReferencia: suspend (ProviderRef) -> Unit): ChargeResult {
        // Hasta `payment` el terminal no pide la tarjeta: cualquier fallo antes es un «no cobrado» seguro.
        val creada = llamar(HttpMethod.Get, "createTransaction", null)
        val id = (creada as? Respuesta.Llega)?.takeIf { it.correcta }?.cuerpo.texto("transactionId")?.takeIf { it.isNotBlank() }
            ?: return ChargeResult.Declined(null, COBRO_NO_ENVIADO + motivoSinEmpezar(creada))
        val ref = ProviderRef(id)
        try {
            alReferencia(ref)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ChargeResult.Declined(ref, COBRO_NO_ENVIADO + "no se ha podido guardar en la tablet. Inténtalo de nuevo")
        }
        val cuerpo = buildJsonObject {
            put("transactionId", id)
            put("paymentApp", paymentApp)
            put("amount", request.importe.value)
            put("currencyCode", "EUR")
            putJsonObject("otherData") { put("printReceipt", IMPRIME_LOS_DOS_RECIBOS) }
        }
        val anterior = enTerminal.getAndSet(id)
        return when (val r = llamar(HttpMethod.Post, "payment", cuerpo, esperaCobroMs)) {
            is Respuesta.Llega -> {
                val err = r.errCode
                when {
                    err in SIN_EMPEZAR -> {
                        // En el terminal sigue el de antes: se puede cancelar.
                        enTerminal.compareAndSet(id, anterior)
                        ChargeResult.Declined(ref, COBRO_NO_ENVIADO + motivoError(err))
                    }
                    err != null -> ChargeResult.Unknown(ref)
                    else -> traducir(r, ref, alCobrar = true).let {
                        if (it is ChargeResult.Approved && it.importe != request.importe) ChargeResult.Unknown(ref) else it
                    }
                }
            }
            Respuesta.CertificadoDistinto -> ChargeResult.Declined(ref, COBRO_NO_ENVIADO + motivoSinEmpezar(r))
            Respuesta.NoHablaTls -> ChargeResult.Unknown(ref)
            Respuesta.Nada -> {
                // Se pide que deje de esperar la tarjeta, por si acaso: lo que conteste no cambia nada.
                cancel(ref)
                ChargeResult.Unknown(ref)
            }
        }
    }

    override suspend fun queryStatus(referenciaCliente: String, ref: ProviderRef?): ChargeResult {
        if (ref == null) return ChargeResult.Unknown(null)
        val r = llamar(HttpMethod.Post, "getTransaction", buildJsonObject { put("transactionId", ref.valor) })
        if (r !is Respuesta.Llega || r.errCode != null) return ChargeResult.Unknown(ref)
        return traducir(r, ref, alCobrar = false)
    }

    /** El resultado de una transacción. [alCobrar]: la contesta `payment`, no una consulta posterior. */
    private fun traducir(r: Respuesta.Llega, ref: ProviderRef, alCobrar: Boolean): ChargeResult {
        val c = r.cuerpo
        val desconocido = ChargeResult.Unknown(ref)
        if (!r.correcta || c == null) return desconocido
        // De otra transacción, de otra moneda o de las pantallas de prueba: no dice nada de este cobro.
        c.texto("transactionId")?.let { if (it != ref.valor) return desconocido }
        c.texto("paymentApp")?.let { if (it != paymentApp) return desconocido }
        c.texto("currencyCode")?.let { if (it != "EUR") return desconocido }
        val status = c.entero("status")
        return when (c.entero("result")) {
            ACEPTADA -> {
                // Tarjeta leída (−1003) o un estado de denegación no es un cobro, aunque diga «aceptada».
                if (status !in COBRADA || c.texto("transactionId") != ref.valor) return desconocido
                if (c.texto("transactionType").let { it != null && it != "SALE" }) return desconocido
                val numero = c.texto("transactionNumber")?.takeIf { it.isNotBlank() } ?: return desconocido
                val importe = c.centimos("amount") ?: return desconocido
                ChargeResult.Approved(ref, numero, importe)
            }
            NO_ACEPTADA -> when (status) {
                in CANCELADA -> ChargeResult.Cancelled(ref)
                in DENEGADA -> ChargeResult.Declined(ref, motivoStatus(status))
                // Al cobrar, no llegó a empezar. Al consultar, habla de la consulta y no del cobro.
                in NO_PUDO_EMPEZAR -> if (alCobrar) ChargeResult.Declined(ref, COBRO_NO_ENVIADO + motivoStatus(status)) else desconocido
                else -> desconocido
            }
            else -> desconocido
        }
    }

    override suspend fun cancel(ref: ProviderRef?): Boolean {
        val actual = enTerminal.get()
        if (ref != null && actual != null && actual != ref.valor) return false
        val r = llamar(HttpMethod.Post, "cancelTransaction", buildJsonObject { put("paymentApp", paymentApp) })
        return r is Respuesta.Llega && r.correcta && r.cuerpo.entero("result") == CANCELADA_BIEN
    }

    suspend fun version(): PruebaConexion = when (val r = llamar(HttpMethod.Get, "getVersion", null)) {
        is Respuesta.Llega -> {
            val v = r.cuerpo.texto("api-version")?.takeIf { it.isNotBlank() }
            when {
                r.claveMala -> PruebaConexion.ClaveMala
                r.correcta && v != null -> PruebaConexion.Ok(v)
                else -> PruebaConexion.NoEsUnDatafono
            }
        }
        Respuesta.CertificadoDistinto -> PruebaConexion.CertificadoDistinto
        Respuesta.NoHablaTls -> PruebaConexion.NoEsUnDatafono
        Respuesta.Nada -> PruebaConexion.SinRespuesta
    }

    /** El modelo del terminal; null si no lo dice. El número de serie no se lee. */
    suspend fun modelo(): String? {
        val r = llamar(HttpMethod.Post, "getDeviceConfig", JsonObject(emptyMap())) as? Respuesta.Llega ?: return null
        if (!r.correcta) return null
        return (r.cuerpo?.get("deviceConfig") as? JsonObject).texto("model")?.takeIf { it.isNotBlank() }
    }

    /** Nunca lanza (salvo la cancelación de la corrutina). */
    private suspend fun llamar(metodo: HttpMethod, op: String, cuerpo: JsonObject?, esperaMs: Long = timeoutPeticionMs): Respuesta = try {
        withTimeout(esperaMs) {
            val resp = cliente.request("$base/v1/$op") {
                method = metodo
                header("x-apikey", apiKey)
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                // Una conexión por llamada: con una reutilizada y ya muerta, el sistema podría repetir el cobro solo.
                header(HttpHeaders.Connection, "close")
                if (cuerpo != null) {
                    contentType(ContentType.Application.Json)
                    setBody(cuerpo.toString())
                }
            }
            val texto = resp.bodyAsText()
            Respuesta.Llega(resp.status.value, runCatching { Json.parseToJsonElement(texto) }.getOrNull() as? JsonObject)
        }
    } catch (e: TimeoutCancellationException) {
        Respuesta.Nada
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val causas = generateSequence<Throwable>(e) { it.cause }.take(10).toList()
        when {
            causas.any { it is CertificateException } -> Respuesta.CertificadoDistinto
            causas.any { it is SSLException } -> Respuesta.NoHablaTls
            else -> Respuesta.Nada
        }
    }

    private fun motivoSinEmpezar(r: Respuesta): String = when {
        r is Respuesta.Llega && r.claveMala -> motivoError(ERR_CLAVE)
        r is Respuesta.Llega && r.errCode != null -> motivoError(r.errCode)
        r is Respuesta.CertificadoDistinto ->
            "el datáfono no es el que se configuró. Revísalo en Gestión › Tarjeta"
        r is Respuesta.Nada -> "el datáfono no responde. Revísalo en Gestión › Tarjeta"
        else -> "el datáfono no ha podido empezarlo"
    }

    private fun motivoError(codigo: Int?): String = when (codigo) {
        ERR_CLAVE -> "el datáfono no acepta la clave. Revísala en Gestión › Tarjeta"
        -12 -> "el datáfono está ocupado con otro cobro"
        -3, -9 -> "el datáfono no encuentra el terminal de cobro"
        -10 -> "la aplicación de cobro del datáfono no contesta"
        else -> "el datáfono no ha aceptado la petición (error $codigo)"
    }

    private fun motivoStatus(status: Int?): String = when (status) {
        -1010, -1011 -> "El banco ha denegado la tarjeta"
        -1030 -> "No se ha podido leer la tarjeta"
        -1032, -1033, -1035 -> "el datáfono no está dado de alta del todo: avisa a Comercia (error $status)"
        -1037 -> "el datáfono no tiene la aplicación de cobro"
        -1039 -> "el datáfono está ocupado con otro cobro"
        else -> "el datáfono no ha hecho el cobro (error $status)"
    }

    /** Sin la clave. */
    override fun toString() = "ComerciaRestAdapter(app=$paymentApp)"

    private companion object {
        const val IMPRIME_LOS_DOS_RECIBOS = 0
        const val ACEPTADA = 100
        const val NO_ACEPTADA = 101
        const val CANCELADA_BIEN = 1
        const val ERR_CLAVE = -4
        /** `errCode` de `payment` que dicen que no llegó a empezar. */
        val SIN_EMPEZAR = setOf<Int?>(-1, -2, -3, ERR_CLAVE, -6, -7, -8, -12)
        val COBRADA = setOf<Int?>(-1001, -1002)
        val CANCELADA = setOf<Int?>(-1020, -1021)
        val DENEGADA = setOf<Int?>(-1010, -1011, -1030)
        val NO_PUDO_EMPEZAR = setOf<Int?>(-1031, -1032, -1033, -1034, -1035, -1037, -1039)
    }
}

private fun JsonElement?.primitivo(clave: String): JsonPrimitive? = (this as? JsonObject)?.get(clave) as? JsonPrimitive

private fun JsonElement?.texto(clave: String): String? = primitivo(clave)?.contentOrNull

private fun JsonElement?.entero(clave: String): Int? = texto(clave)?.toBigDecimalOrNull()?.let { runCatching { it.intValueExact() }.getOrNull() }

private fun JsonElement?.centimos(clave: String): Cents? =
    texto(clave)?.toBigDecimalOrNull()?.let { runCatching { Cents(it.longValueExact()) }.getOrNull() }
