package es.laterraza.tpv.data.lan

import io.ktor.http.ContentType
import io.ktor.server.application.Application
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
import io.ktor.server.netty.Netty
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

/** El puerto del servidor de comanderas (spec §6.3). */
const val PUERTO_LAN = 8443

/** Comprobación mínima de que el servidor responde. La tarea 6 la sustituye por `moduloLan`. */
fun Application.moduloPing() {
    routing {
        get("/lan/v1/ping") { call.respondText("{\"ok\":true}", ContentType.Application.Json) }
    }
}

/** El servidor HTTPS del Core en la red local. Solo HTTPS: nada viaja en claro por el Wi-Fi. */
class ServidorLan(private val certificados: CertificadoLan) {

    private var servidor: EmbeddedServer<*, *>? = null

    @Synchronized
    fun arrancar(puerto: Int = PUERTO_LAN, modulo: Application.() -> Unit) {
        check(servidor == null) { "El servidor ya está en marcha" }
        val cert = certificados.obtener()
        val nuevo = embeddedServer(
            Netty,
            environment = applicationEnvironment(),
            configure = {
                // Ktor pone a cero la contraseña que recibe: se le da una copia para no perder la del certificado.
                sslConnector(
                    keyStore = cert.almacen,
                    keyAlias = CertificadoCore.ALIAS,
                    keyStorePassword = { cert.clave.clone() },
                    privateKeyPassword = { cert.clave.clone() },
                ) {
                    host = "0.0.0.0"
                    port = puerto
                }
            },
            module = modulo,
        )
        servidor = nuevo
        try {
            nuevo.start(wait = false)
        } catch (e: Throwable) {
            // Puerto ocupado o fallo de TLS: se libera lo que se hubiera creado y se puede volver a intentar.
            runCatching { nuevo.stop(gracePeriodMillis = 0, timeoutMillis = 1_000) }
            servidor = null
            throw e
        }
    }

    @Synchronized
    fun detener() {
        servidor?.stop(gracePeriodMillis = 200, timeoutMillis = 1_000)
        servidor = null
    }
}
