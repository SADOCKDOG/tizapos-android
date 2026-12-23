package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.personal.Dispositivo
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.money.Cents

/** Los tickets de hoy para el móvil: lista y detalle, solo para consultar (spec 2026-12-18). */
class RutasTicketsTest {

    private val e = Escenario().also { it.sesion.abrir(); runBlocking { it.abrirCaja() } }
    private val casos = casosLanDe(e)

    private val paco = runBlocking { e.personal.alta("Paco", "1234", "1234") }

    private fun prueba(bloque: suspend ApplicationTestBuilder.(token: String, sesion: String) -> Unit) = testApplication {
        application { moduloLan(casos) }
        e.dispositivos.insertar(Dispositivo("dev-1", "xiaomi", paco, Ejemplos.T0), sha256("token-1"))
        val s = client.post("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer token-1")
            contentType(ContentType.Application.Json)
            setBody("""{"empleadoId":"$paco","pin":"1234"}""")
        }
        bloque("token-1", JSON_LAN.decodeFromString(SesionDto.serializer(), s.bodyAsText()).token)
    }

    private fun io.ktor.client.request.HttpRequestBuilder.credenciales(token: String, sesion: String) {
        header(HttpHeaders.Authorization, "Bearer $token")
        header(CABECERA_SESION, sesion)
    }

    private suspend fun cobrarMesa(): String {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        c = e.enviar(c.id, c.version)
        return e.cobrar(c.id, c.version, Cents.of(10)).venta.id
    }

    @Test
    fun `sin sesión, 401`() = prueba { token, _ ->
        val r = client.get("/lan/v1/tickets") { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.Unauthorized, r.status)
    }

    @Test
    fun `la lista trae los tickets de hoy con su total y el detalle sus líneas y quién cobró`() = prueba { token, sesion ->
        val ventaId = cobrarMesa()
        val r = client.get("/lan/v1/tickets") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.OK, r.status)
        val hoy = JSON_LAN.decodeFromString(TicketsHoyDto.serializer(), r.bodyAsText())
        assertEquals(listOf(ventaId), hoy.tickets.map { it.ventaId })
        assertEquals("Mesa I1", hoy.tickets.single().donde)
        assertEquals("EFECTIVO", hoy.tickets.single().pago)
        assertEquals(300L, hoy.total)

        val d = JSON_LAN.decodeFromString(
            TicketDetalleDto.serializer(),
            client.get("/lan/v1/tickets/$ventaId") { credenciales(token, sesion) }.bodyAsText(),
        )
        assertEquals(hoy.tickets.single().ticket, d.ticket)
        assertEquals(listOf(LineaTicketDto(2, "Caña", "Caña", 300L, false)), d.lineas)
        assertEquals(300L, d.total)
        assertTrue(d.cobradoPor.isNotBlank())
    }

    @Test
    fun `un ticket que no es de hoy, 404`() = prueba { token, sesion ->
        val r = client.get("/lan/v1/tickets/no-existe") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.NotFound, r.status)
        assertEquals("no_encontrado", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
    }
}
