package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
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
import org.junit.Assert.assertFalse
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

    private fun trabajo(id: String, estado: EstadoTrabajo, intentos: Int) = TrabajoImpresion(
        id = id, tipo = TipoTrabajo.TICKET, origenId = "o-$id", puestoId = null, estado = estado, intentos = intentos,
        ultimoError = ERROR_TECNICO, siguienteIntentoTs = Ejemplos.T0, creadoTs = Ejemplos.T0, creadoPor = Ejemplos.ACTOR.empleadoId,
    )

    @Test
    fun `impresoras responde con nombre, texto, pendientes y fallidos, sin la IP ni el último error`() = prueba { sesion ->
        e.configurarCaja()
        e.trabajos.insertar(listOf(trabajo("pj-1", EstadoTrabajo.PENDIENTE, 1), trabajo("pj-2", EstadoTrabajo.FALLIDO, 3)))
        val r = client.get("/lan/v1/impresoras") { credenciales(sesion) }
        assertEquals(HttpStatusCode.OK, r.status)
        val texto = r.bodyAsText()
        val i = JSON_LAN.decodeFromString(ImpresorasDto.serializer(), texto).impresoras.single()
        assertEquals(ImpresoraLanDto("Caja", "1 sin imprimir", "MAL", pendientes = 1, fallidos = 1), i)
        assertFalse(texto, texto.contains("192.168.1.50"))
        assertFalse(texto, texto.contains(ERROR_TECNICO))
    }

    @Test
    fun `impresoras lleva la avería como estado fijo, sin la IP ni el último error`() = prueba { sesion ->
        e.configurarCaja()
        e.salud.caer("imp-caja")
        e.salud.anotar("imp-caja", EstadoImpresora.SIN_PAPEL)
        e.trabajos.insertar(listOf(trabajo("pj-1", EstadoTrabajo.FALLIDO, 3)))
        val texto = client.get("/lan/v1/impresoras") { credenciales(sesion) }.bodyAsText()
        val i = JSON_LAN.decodeFromString(ImpresorasDto.serializer(), texto).impresoras.single()
        assertEquals(ImpresoraLanDto("Caja", "Sin respuesta", "MAL", pendientes = 0, fallidos = 1, averia = "Sin papel"), i)
        assertFalse(texto, texto.contains("192.168.1.50"))
        assertFalse(texto, texto.contains(ERROR_TECNICO))
    }

    @Test
    fun `impresoras sin sesión responde 401`() = prueba { _ ->
        assertEquals(HttpStatusCode.Unauthorized, client.get("/lan/v1/impresoras") { header(HttpHeaders.Authorization, "Bearer token-1") }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/lan/v1/impresoras").status)
    }

    @Test
    fun `una impresora que cae hace llegar impresoras`() = prueba { sesion ->
        e.configurarCaja()
        conCanal(sesion) { canal ->
            e.salud.caer("imp-caja")
            assertEquals(EventoLan(EventoLan.IMPRESORAS), canal.siguienteEvento())
        }
    }

    private companion object {
        const val ERROR_TECNICO = "Connection refused"
        const val ESPERA_MS = 5_000L
        const val LATIDO_CORTO_MS = 400L
    }
}
