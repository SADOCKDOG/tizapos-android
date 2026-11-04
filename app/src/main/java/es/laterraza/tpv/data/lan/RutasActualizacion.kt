package es.laterraza.tpv.data.lan

import es.laterraza.tpv.domain.lan.PROTOCOLO_LAN
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import java.util.concurrent.Semaphore

const val DESCARGAS_MAXIMAS = 2

/** Las rutas de la actualización (spec de la entrega 5, §4). Crea el semáforo: llamar una sola vez por módulo. */
fun Route.rutasActualizacion(casos: CasosLan) {
    val descargas = Semaphore(DESCARGAS_MAXIMAS)
    get("/version") {
        val f = casos.apk
        call.respond(VersionAppDto(f.versionCode, f.versionName, PROTOCOLO_LAN, f.archivo().length(), f.sha256()))
    }
    // Solo el token del dispositivo: con versión incompatible no se llega a entrar con el PIN (spec §4.3).
    get("/app.apk") {
        call.dispositivo(casos)
        if (!descargas.tryAcquire()) {
            call.respond(HttpStatusCode.ServiceUnavailable, ErrorDto("ocupada", "La caja está ocupada: inténtalo en un momento"))
            return@get
        }
        try {
            val f = casos.apk.archivo()
            call.response.header(HttpHeaders.ContentLength, f.length().toString())
            call.respondOutputStream(ContentType("application", "vnd.android.package-archive")) {
                f.inputStream().use { it.copyTo(this) }
            }
        } finally {
            descargas.release()
        }
    }
}
