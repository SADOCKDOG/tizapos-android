package es.laterraza.tpv.data.tarjeta

import es.laterraza.tpv.data.lan.AlmacenClaveCertificado
import es.laterraza.tpv.data.lan.CertificadoCore
import es.laterraza.tpv.data.lan.CertificadoLan
import es.laterraza.tpv.domain.money.Cents
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationCall
import io.ktor.server.request.header
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** El cobro que espera la tarjeta en el datáfono simulado. */
data class CobroSimulado(val transaccion: String, val importe: Cents)

/** Lo que se pulsa en el datáfono simulado. [CORTAR]: la tarjeta se cobra, pero la respuesta no llega. */
enum class RespuestaSimulada { APROBAR, DENEGAR, CANCELAR, CORTAR }

/**
 * Un datáfono de mentira que habla la InStore Payment REST API por HTTPS en `127.0.0.1`, con certificado y clave
 * propios: el adaptador que se prueba contra él es el de verdad. Solo contesta por la aplicación `dummy`, que no mueve
 * dinero. Recuerda sus transacciones en [carpeta], como un terminal al que se le va la red: se pueden consultar después.
 */
class SimuladorComercia(private val carpeta: File, private val esperaTarjetaMs: Long = 120_000) {

    /** Otra en cada arranque: no es un secreto, pero así la clave se comprueba de verdad. */
    val clave: String = UUID.randomUUID().toString()

    @Volatile
    private var certificado: CertificadoCore? = null
    val huella: String get() = checkNotNull(certificado) { "El simulador no está en marcha" }.huella

    private val _pendiente = MutableStateFlow<CobroSimulado?>(null)
    val pendiente: StateFlow<CobroSimulado?> = _pendiente.asStateFlow()

    private class Espera(val cobro: CobroSimulado) {
        val respuesta = CompletableDeferred<RespuestaSimulada>()
    }

    private val candado = Any()
    private var espera: Espera? = null
    private var servidor: EmbeddedServer<*, *>? = null
    private var puerto = 0
    private val creadas: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Serializable
    private data class Hecha(val importe: Long, val result: Int, val status: Int, val numero: String? = null)

    private val fichero get() = File(carpeta, "simulador-comercia.json")
    private val formato = MapSerializer(String.serializer(), Hecha.serializer())

    /** Arranca, si no lo estaba, y devuelve su puerto. */
    @Synchronized
    fun arrancar(): Int {
        if (servidor != null) return puerto
        carpeta.mkdirs()
        val cert = CertificadoLan(File(carpeta, "simulador-comercia.p12"), object : AlmacenClaveCertificado {
            override fun leer(): CharArray? = null
            override fun guardar(clave: CharArray) = Unit
        }).obtener()
        val nuevo = embeddedServer(
            Netty,
            environment = applicationEnvironment(),
            configure = {
                sslConnector(
                    keyStore = cert.almacen,
                    keyAlias = CertificadoCore.ALIAS,
                    keyStorePassword = { cert.clave.clone() },
                    privateKeyPassword = { cert.clave.clone() },
                ) {
                    host = "127.0.0.1"
                    port = 0
                }
            },
        ) {
            routing { route("/v1/{op}") { handle { atender(call) } } }
        }
        try {
            nuevo.start(wait = false)
            puerto = runBlocking { nuevo.engine.resolvedConnectors().first().port }
        } catch (e: Throwable) {
            runCatching { nuevo.stop(0, 1_000) }
            throw e
        }
        certificado = cert
        servidor = nuevo
        return puerto
    }

    /** Lo pulsado en la ventana del simulador; sin cobro esperando no hace nada. */
    fun responder(r: RespuestaSimulada) {
        synchronized(candado) { espera }?.respuesta?.complete(r)
    }

    @Synchronized
    fun parar() {
        servidor?.stop(gracePeriodMillis = 0, timeoutMillis = 1_000)
        servidor = null
        soltar(null)
    }

    private fun soltar(solo: Espera?) = synchronized(candado) {
        if (solo == null || espera === solo) {
            espera = null
            _pendiente.value = null
        }
    }

    private suspend fun atender(call: RoutingCall) {
        if (call.request.header("x-apikey") != clave) return call.error(-4)
        val texto = call.receiveText()
        val cuerpo = runCatching { Json.parseToJsonElement(texto) as? JsonObject }.getOrNull()
        when (call.parameters["op"]) {
            "getVersion" -> call.json(buildJsonObject { put("api-version", "1.9.4 (simulado)") })
            "getDeviceConfig" -> call.json(buildJsonObject { putJsonObject("deviceConfig") { put("model", "Datáfono simulado") } })
            "createTransaction" -> {
                val id = UUID.randomUUID().toString()
                creadas += id
                call.json(buildJsonObject { put("transactionId", id) })
            }
            "payment" -> cobrar(call, cuerpo)
            "getTransaction" -> {
                val id = cuerpo.texto("transactionId") ?: return call.error(-1)
                val hecha = leer()[id] ?: return call.respondText("", status = HttpStatusCode.NotFound)
                call.json(transaccion(id, hecha))
            }
            "cancelTransaction" -> {
                val cancelada = synchronized(candado) { espera }?.respuesta?.complete(RespuestaSimulada.CANCELAR) == true
                call.json(buildJsonObject { put("result", if (cancelada) 1 else 2) })
            }
            else -> call.respondText("", status = HttpStatusCode.NotFound)
        }
    }

    private suspend fun cobrar(call: RoutingCall, cuerpo: JsonObject?) {
        val id = cuerpo.texto("transactionId") ?: return call.error(-1)
        val importe = (cuerpo?.get("amount") as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 } ?: return call.error(-8)
        if (cuerpo.texto("paymentApp") != "dummy") return call.error(-8)
        val nueva = Espera(CobroSimulado(id, Cents(importe)))
        synchronized(candado) {
            when {
                espera != null -> -12
                !creadas.remove(id) -> -6
                else -> {
                    espera = nueva
                    _pendiente.value = nueva.cobro
                    null
                }
            }
        }?.let { return call.error(it) }
        val hecha: Hecha
        val pulsado: RespuestaSimulada?
        try {
            pulsado = withTimeoutOrNull(esperaTarjetaMs) { nueva.respuesta.await() }
            hecha = when (pulsado) {
                RespuestaSimulada.APROBAR, RespuestaSimulada.CORTAR -> Hecha(importe, 100, -1001, numeroNuevo())
                RespuestaSimulada.DENEGAR -> Hecha(importe, 101, -1010)
                RespuestaSimulada.CANCELAR -> Hecha(importe, 101, -1020)
                null -> Hecha(importe, 101, -1021)
            }
            guardar(id, hecha)
        } finally {
            soltar(nueva)
        }
        if (pulsado == RespuestaSimulada.CORTAR) call.cortar() else call.json(transaccion(id, hecha))
    }

    private fun transaccion(id: String, h: Hecha) = buildJsonObject {
        put("transactionId", id)
        put("transactionType", "SALE")
        put("amount", h.importe)
        put("currencyCode", "EUR")
        put("paymentApp", "dummy")
        put("result", h.result)
        put("status", h.status)
        h.numero?.let { put("transactionNumber", it) }
    }

    private fun numeroNuevo() = "SIM-%04d".format(leer().values.count { it.numero != null } + 1)

    private fun leer(): Map<String, Hecha> = synchronized(candado) {
        runCatching { Json.decodeFromString(formato, fichero.readText()) }.getOrDefault(emptyMap())
    }

    private fun guardar(id: String, h: Hecha) = synchronized(candado) {
        val nuevo = File(carpeta, fichero.name + ".nuevo")
        nuevo.writeText(Json.encodeToString(formato, leer() + (id to h)))
        check(nuevo.renameTo(fichero) || (fichero.delete() && nuevo.renameTo(fichero))) { "No se pudo guardar el cobro simulado" }
    }

    private suspend fun ApplicationCall.json(o: JsonObject, estado: HttpStatusCode = HttpStatusCode.OK) =
        respondText(o.toString(), ContentType.Application.Json, estado)

    private suspend fun ApplicationCall.error(codigo: Int) =
        json(buildJsonObject { put("errCode", codigo) }, HttpStatusCode.BadRequest)

    /** Cierra la conexión sin contestar, como un corte de la Wi-Fi. */
    private fun RoutingCall.cortar() {
        (pipelineCall.engineCall as NettyApplicationCall).context.close()
    }
}

private fun JsonObject?.texto(clave: String): String? = (this?.get(clave) as? JsonPrimitive)?.contentOrNull
