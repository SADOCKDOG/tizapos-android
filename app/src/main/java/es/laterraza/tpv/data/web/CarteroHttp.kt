package es.laterraza.tpv.data.web

import es.laterraza.tpv.application.web.AlmacenConfigWeb
import es.laterraza.tpv.application.web.Cartero
import es.laterraza.tpv.application.web.DireccionesWeb
import es.laterraza.tpv.application.web.ResultadoEnvio
import es.laterraza.tpv.application.web.claveLimpia
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.request.header
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.ByteArrayContent
import io.ktor.utils.io.readRemaining
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/** Para el envío entero, desde buscar la dirección hasta leer la respuesta. */
internal const val PLAZO_ENVIO_MS = 10_000L

/** Las respuestas del receptor no llegan a 50 bytes. */
private const val RESPUESTA_MAXIMA = 4_096L

/** El mayor que admite la web tiene 18 cifras, y hay que poder mandar uno más. */
private const val NUMERO_MAXIMO = 999_999_999_999_999_998L

/** `hex(HMAC-SHA256(clave, numero + "\n" + cuerpo))`, como la comprueba `web/carta/recibir.php`. */
internal fun firmaCarta(clave: String, numero: Long, cuerpo: ByteArray): String {
    val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(clave.toByteArray(Charsets.US_ASCII), "HmacSHA256")) }
    mac.update("$numero\n".toByteArray(Charsets.US_ASCII))
    return mac.doFinal(cuerpo).joinToString("") { "%02x".format(it) }
}

/**
 * El cliente para la web. Tiene sus propios hilos: una web que no contesta no se los quita al cobro, a la impresión ni a los
 * móviles. Se fía de las autoridades del sistema y mira el nombre del servidor; [tls] es solo para las pruebas.
 */
internal fun clienteWeb(tls: (HttpsURLConnection) -> Unit = {}): HttpClient = HttpClient(Android) {
    engine {
        connectTimeout = PLAZO_ENVIO_MS.toInt()
        socketTimeout = PLAZO_ENVIO_MS.toInt()
        dispatcher = Dispatchers.IO.limitedParallelism(2)
        sslManager = tls
    }
    followRedirects = false
    expectSuccess = false
}

/** Lleva la carta firmada por HTTPS. La clave no viaja ni sale en ningún mensaje: de un fallo solo se cuenta de qué tipo es. */
class CarteroHttp(
    private val almacen: AlmacenConfigWeb,
    private val direcciones: DireccionesWeb,
    private val cliente: HttpClient,
    private val plazoMs: Long = PLAZO_ENVIO_MS,
) : Cartero {

    override suspend fun enviar(numero: Long, cuerpo: String): ResultadoEnvio {
        // Se vuelve a mirar: puede ser la que se guardó cuando este no era un bar de ejemplo, o al revés.
        val direccion = almacen.observar().first().direccion?.let { direcciones(it) } ?: return ResultadoEnvio.DireccionNoPermitida
        val clave = almacen.clave()?.let(::claveLimpia) ?: return ResultadoEnvio.ClaveMala
        val bytes = cuerpo.toByteArray(Charsets.UTF_8)
        var entendido: ResultadoEnvio? = null
        return try {
            withTimeout(plazoMs) {
                cliente.preparePost(direccion + "recibir.php") {
                    header("X-Carta-Numero", numero.toString())
                    header("X-Carta-Firma", firmaCarta(clave, numero, bytes))
                    header(HttpHeaders.UserAgent, "TizaPOS")
                    // Una conexión por envío: con una reutilizada y ya muerta, el sistema podría repetirlo solo.
                    header(HttpHeaders.Connection, "close")
                    setBody(ByteArrayContent(bytes, ContentType.Application.Json))
                }.execute { r -> entender(r.status.value, r.bodyAsChannel().readRemaining(RESPUESTA_MAXIMA).readByteArray()).also { entendido = it } }
            }
        } catch (e: TimeoutCancellationException) {
            // Con la respuesta ya leída, lo que se ha atascado es colgar.
            entendido ?: ResultadoEnvio.SinConexion
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            entendido?.let { return it }
            val causas = generateSequence<Throwable>(e) { it.cause }.take(10)
            val certificado = causas.any { it is CertificateException || it is CertPathValidatorException || it is SSLPeerUnverifiedException }
            if (certificado) ResultadoEnvio.ConexionNoSegura else ResultadoEnvio.SinConexion
        }
    }

    /** Un código solo vale con el cuerpo que le pone el receptor: cualquier servidor contesta un 200. */
    private fun entender(estado: Int, cuerpo: ByteArray): ResultadoEnvio {
        val json = runCatching { Json.parseToJsonElement(cuerpo.toString(Charsets.UTF_8)) }.getOrNull() as? JsonObject
        val ok = (json?.get("ok") as? JsonPrimitive)?.booleanOrNull
        val ultimo = (json?.get("ultimo") as? JsonPrimitive)?.longOrNull
        return when {
            estado == 200 && ok == true -> ResultadoEnvio.Ok
            // Sin cuerpo también: hay implementaciones de HttpURLConnection que pierden el de un 401.
            estado == 401 && (ok == false || cuerpo.isEmpty()) -> ResultadoEnvio.ClaveMala
            estado == 409 && ultimo != null && ultimo in 1..NUMERO_MAXIMO -> ResultadoEnvio.Atrasado(ultimo)
            // El 413 puede ponerlo el servidor antes de llegar al receptor, y quiere decir lo mismo.
            estado == 413 || (estado == 422 && ok == false) -> ResultadoEnvio.CartaRechazada
            estado >= 500 || estado == 408 || estado == 429 -> ResultadoEnvio.WebAveriada
            else -> ResultadoEnvio.NoEsLaWeb
        }
    }
}
