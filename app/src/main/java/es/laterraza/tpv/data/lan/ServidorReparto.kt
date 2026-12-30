package es.laterraza.tpv.data.lan

import es.laterraza.tpv.domain.FICHERO_APK
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.LocalFileContent
import io.ktor.server.netty.Netty
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

const val PUERTO_REPARTO = 8080
const val VENTANA_REPARTO_MS = 300_000L

interface Reparto {
    /** Lanza si no puede abrir, por ejemplo con el puerto ocupado. */
    fun abrir()
    fun cerrar()
}

/**
 * El único servidor sin cifrar: solo da el APK y solo mientras la pantalla está abierta.
 * El riesgo está aceptado en el ADR 0002 (spec de la entrega 5, §2).
 * Es independiente del servidor TLS de la caja: otro puerto, otro motor.
 */
class ServidorReparto(private val fuente: FuenteApk, private val puerto: Int = PUERTO_REPARTO) : Reparto {
    private var servidor: EmbeddedServer<*, *>? = null

    @Synchronized
    override fun abrir() {
        if (servidor != null) return
        val nuevo = embeddedServer(Netty, port = puerto, host = "0.0.0.0") {
            routing {
                get("/$FICHERO_APK") {
                    val f = fuente.archivo()
                    call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=$FICHERO_APK")
                    // Con Netty, un Content-Length puesto a mano se pierde y la respuesta sale por trozos: LocalFileContent lo calcula.
                    call.respond(LocalFileContent(f, ContentType("application", "vnd.android.package-archive")))
                }
            }
        }
        try {
            nuevo.start(wait = false)
            servidor = nuevo
        } catch (e: Throwable) {
            runCatching { nuevo.stop(0, 1_000) }
            throw e
        }
    }

    @Synchronized
    override fun cerrar() {
        try {
            servidor?.stop(gracePeriodMillis = 200, timeoutMillis = 1_000)
        } finally {
            servidor = null
        }
    }
}
