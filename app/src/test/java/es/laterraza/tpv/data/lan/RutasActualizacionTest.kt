package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.lan.PROTOCOLO_LAN
import es.laterraza.tpv.domain.personal.Dispositivo
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** Las rutas con las que el móvil consulta la versión y baja el APK de la caja (spec de la entrega 5, §4). */
class RutasActualizacionTest {

    private val e = Escenario().also {
        it.sesion.abrir()
        it.almacenPin.pin = "0000"
    }
    private val paco = runBlocking { e.personal.alta("Paco", "1234", "1234") }

    private fun prueba(apk: FuenteApk, bloque: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { moduloLan(casosLanDe(e, apk)) }
        e.dispositivos.insertar(Dispositivo("dev-1", "xiaomi", paco, Ejemplos.T0), sha256("token-1"))
        bloque()
    }

    @Test
    fun `version no pide token y lleva tamaño y sha256`() {
        val apk = FuenteApkDePrueba()
        prueba(apk) {
            val r = client.get("/lan/v1/version")
            assertEquals(HttpStatusCode.OK, r.status)
            val v = JSON_LAN.decodeFromString(VersionAppDto.serializer(), r.bodyAsText())
            assertEquals(2, v.versionCode)
            assertEquals("0.2.0", v.versionName)
            assertEquals(PROTOCOLO_LAN, v.protocolo)
            assertEquals(1024L, v.tamano)
            assertEquals(runBlocking { apk.sha256() }, v.sha256)
        }
    }

    @Test
    fun `app_apk con móvil emparejado da el archivo`() {
        val apk = FuenteApkDePrueba()
        prueba(apk) {
            val r = client.get("/lan/v1/app.apk") { header(HttpHeaders.Authorization, "Bearer token-1") }
            assertEquals(HttpStatusCode.OK, r.status)
            assertEquals("1024", r.headers[HttpHeaders.ContentLength])
            assertArrayEquals(apk.archivo().readBytes(), r.bodyAsBytes())
        }
    }

    @Test
    fun `app_apk sin token da 401`() = prueba(FuenteApkDePrueba()) {
        assertEquals(HttpStatusCode.Unauthorized, client.get("/lan/v1/app.apk").status)
    }

    @Test
    fun `app_apk de un móvil revocado da 401 revocado`() = prueba(FuenteApkDePrueba()) {
        e.dispositivos.hashes.clear()
        val r = client.get("/lan/v1/app.apk") { header(HttpHeaders.Authorization, "Bearer token-1") }
        assertEquals(HttpStatusCode.Unauthorized, r.status)
        assertEquals("revocado", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
    }

    private val auth: io.ktor.client.request.HttpRequestBuilder.() -> Unit = { header(HttpHeaders.Authorization, "Bearer token-1") }

    /** Un APK cuyo `archivo()` espera a que se abra la puerta: la descarga sigue de verdad en marcha. */
    private class FuenteApkBloqueable(private val base: FuenteApk, val puerta: CompletableDeferred<Unit>) : FuenteApk by base {
        val entradas = AtomicInteger()
        override fun archivo(): File {
            entradas.incrementAndGet()
            runBlocking { puerta.await() }
            return base.archivo()
        }
    }

    @Test
    fun `la tercera descarga a la vez da 503`() {
        val apk = FuenteApkBloqueable(FuenteApkDePrueba(), CompletableDeferred())
        prueba(apk) {
            coroutineScope {
                val dos = List(DESCARGAS_MAXIMAS) { async { client.get("/lan/v1/app.apk", auth) } }
                withTimeout(5_000) { while (apk.entradas.get() < DESCARGAS_MAXIMAS) delay(10) }
                val tercera = client.get("/lan/v1/app.apk", auth)
                assertEquals(HttpStatusCode.ServiceUnavailable, tercera.status)
                assertEquals("ocupada", JSON_LAN.decodeFromString(ErrorDto.serializer(), tercera.bodyAsText()).error)
                apk.puerta.complete(Unit)
                dos.forEach { assertEquals(HttpStatusCode.OK, it.await().status) }
            }
        }
    }

    @Test
    fun `terminada una descarga queda sitio para otra`() = prueba(FuenteApkDePrueba()) {
        repeat(DESCARGAS_MAXIMAS + 1) { assertEquals(HttpStatusCode.OK, client.get("/lan/v1/app.apk", auth).status) }
    }

    @Test
    fun `una descarga que falla suelta su sitio`() {
        val roto = object : FuenteApk by FuenteApkDePrueba() {
            override fun archivo(): File = throw java.io.IOException("sin archivo")
        }
        prueba(roto) {
            // Más fallos que sitios: si no se soltara, a partir del tercero llegaría 503 en vez de 500.
            repeat(DESCARGAS_MAXIMAS + 2) { assertEquals(HttpStatusCode.InternalServerError, client.get("/lan/v1/app.apk", auth).status) }
        }
    }
}
