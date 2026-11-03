package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.personal.Dispositivo
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El canal `/eventos`: quién entra, qué llega y cuándo se cierra (spec de la entrega 4, §3.2). */
class RutasEventosTest {

    private val e = Escenario().also {
        it.sesion.abrir()
        it.almacenPin.pin = "0000"
    }
    private val casos = casosLanDe(e)
    private val paco = runBlocking { e.personal.alta("Paco", "1234", "1234") }

    private fun prueba(latidoMs: Long = LATIDO_MS, bloque: suspend ApplicationTestBuilder.(sesion: String) -> Unit) = testApplication {
        application { moduloLan(casos, latidoMs) }
        e.dispositivos.insertar(Dispositivo("dev-1", "xiaomi", paco, Ejemplos.T0), sha256("token-1"))
        val s = client.post("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer token-1")
            contentType(ContentType.Application.Json)
            setBody("""{"empleadoId":"$paco","pin":"1234"}""")
        }
        bloque(JSON_LAN.decodeFromString(SesionDto.serializer(), s.bodyAsText()).token)
    }

    private fun HttpRequestBuilder.credenciales(sesion: String) {
        header(HttpHeaders.Authorization, "Bearer token-1")
        header(CABECERA_SESION, sesion)
    }

    /** La siguiente línea `data:` del canal, sin latidos ni separadores; null si se ha cerrado. */
    private suspend fun ByteReadChannel.siguienteDato(): String? = withTimeout(ESPERA_MS) {
        var linea = readUTF8Line()
        while (linea != null && !linea.startsWith("data: ")) linea = readUTF8Line()
        linea
    }

    private suspend fun ByteReadChannel.siguienteEvento(): EventoLan? =
        siguienteDato()?.let { JSON_LAN.decodeFromString(EventoLan.serializer(), it.removePrefix("data: ")) }

    private suspend fun ApplicationTestBuilder.conCanal(sesion: String, bloque: suspend (ByteReadChannel) -> Unit) {
        client.prepareGet("/lan/v1/eventos") { credenciales(sesion) }.execute { r ->
            assertEquals(HttpStatusCode.OK, r.status)
            assertEquals(ContentType.Text.EventStream.toString(), r.headers[HttpHeaders.ContentType]?.substringBefore(';'))
            val canal = r.bodyAsChannel()
            assertEquals(": latido", withTimeout(ESPERA_MS) { canal.readUTF8Line() })
            esperarFotos(e)
            bloque(canal)
        }
    }

    @Test
    fun `sin sesión o sin token responde 401`() = prueba { _ ->
        assertEquals(HttpStatusCode.Unauthorized, client.get("/lan/v1/eventos") { header(HttpHeaders.Authorization, "Bearer token-1") }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/lan/v1/eventos").status)
    }

    @Test
    fun `abrir una mesa hace llegar sala`() = prueba { sesion ->
        conCanal(sesion) { canal ->
            e.abrirMesa(Ejemplos.I1.id, 2)
            assertEquals(EventoLan(EventoLan.SALA), canal.siguienteEvento())
        }
    }

    @Test
    fun `cambiar una línea hace llegar cuenta con su id`() = prueba { sesion ->
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        conCanal(sesion) { canal ->
            e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", 1)
            val llegados = setOf(canal.siguienteEvento(), canal.siguienteEvento())
            assertEquals(setOf(EventoLan(EventoLan.CUENTA, c.id), EventoLan(EventoLan.SALA)), llegados)
        }
    }

    @Test
    fun `marcar un agotado hace llegar carta`() = prueba { sesion ->
        conCanal(sesion) { canal ->
            val r = client.post("/lan/v1/productos/${Ejemplos.CANA.id}/agotado") { credenciales(sesion) }
            assertEquals(HttpStatusCode.OK, r.status)
            assertEquals(EventoLan(EventoLan.CARTA), canal.siguienteEvento())
        }
    }

    @Test
    fun `un segundo canal del mismo dispositivo cierra el primero`() = prueba { sesion ->
        conCanal(sesion) { primero ->
            conCanal(sesion) { segundo ->
                assertNull(primero.siguienteEvento())
                e.abrirMesa(Ejemplos.I1.id, 2)
                assertEquals(EventoLan(EventoLan.SALA), segundo.siguienteEvento())
            }
        }
    }

    @Test
    fun `una sesión que caduca recibe sesion y se cierra`() = prueba(latidoMs = LATIDO_CORTO_MS) { sesion ->
        conCanal(sesion) { canal ->
            e.sesionesLan.sesiones.clear()
            assertEquals(EventoLan(EventoLan.SESION), canal.siguienteEvento())
            assertNull(canal.siguienteEvento())
        }
    }

    @Test
    fun `un dispositivo revocado recibe sesion y se cierra`() = prueba(latidoMs = LATIDO_CORTO_MS) { sesion ->
        conCanal(sesion) { canal ->
            e.dispositivos.hashes.clear()
            assertEquals(EventoLan(EventoLan.SESION), canal.siguienteEvento())
            assertNull(canal.siguienteEvento())
        }
    }

    @Test
    fun `lo que manda el canal no lleva datos del negocio`() = prueba { sesion ->
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        conCanal(sesion) { canal ->
            e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", 1)
            val dato = canal.siguienteDato().orEmpty()
            assertTrue(dato, Regex("""data: \{"tipo":"\w+"(,"id":"[^"]+")?}""").matches(dato))
        }
    }

    private companion object {
        const val ESPERA_MS = 5_000L
        const val LATIDO_CORTO_MS = 400L
    }
}
