package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.personal.Dispositivo
import io.ktor.client.request.HttpRequestBuilder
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

/** Las órdenes del móvil firman con su camarero: no necesitan a nadie identificado en la tablet. */
class RutasSinSesionTabletTest {

    /** Quien está en la tablet; null es «nadie», y entonces un caso que lo pregunte falla. */
    private var enTablet: Actor? = Ejemplos.ACTOR

    private val e = Escenario(quien = QuienOpera { enTablet ?: throw ErrorCuenta.SinPermiso("operar") }).also {
        it.sesion.abrir()
        it.almacenPin.pin = "0000"
        runBlocking { it.configurarCaja() }
    }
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
        val sesion = JSON_LAN.decodeFromString(SesionDto.serializer(), s.bodyAsText()).token
        // Desde aquí no hay nadie en la tablet.
        enTablet = null
        bloque("token-1", sesion)
    }

    private fun HttpRequestBuilder.credenciales(token: String, sesion: String) {
        header(HttpHeaders.Authorization, "Bearer $token")
        header(CABECERA_SESION, sesion)
    }

    private fun HttpRequestBuilder.json(cuerpo: String, token: String, sesion: String) {
        credenciales(token, sesion)
        contentType(ContentType.Application.Json)
        setBody(cuerpo)
    }

    private suspend fun ApplicationTestBuilder.cuenta(id: String, token: String, sesion: String): CuentaDto =
        JSON_LAN.decodeFromString(CuentaDto.serializer(), client.get("/lan/v1/cuentas/$id") { credenciales(token, sesion) }.bodyAsText())

    private suspend fun ApplicationTestBuilder.enviar(id: String, lineas: List<Pair<String, String>>, token: String, sesion: String) {
        val cuerpo = lineas.mapIndexed { i, (producto, formato) ->
            """{"id":"b-$id-$i","productoId":"$producto","formatoId":"$formato","cantidad":1}"""
        }.joinToString(",", """{"lineas":[""", "]}")
        val r = client.post("/lan/v1/cuentas/$id/enviar") { json(cuerpo, token, sesion) }
        assertEquals(r.bodyAsText(), HttpStatusCode.OK, r.status)
    }

    @Test
    fun `sin nadie en la tablet el móvil abre, envía, marcha, sirve, anula, invita y pide la precuenta`() = prueba { token, sesion ->
        val abierta = client.post("/lan/v1/mesas/${Ejemplos.I1.id}/abrir") { json("""{"comensales":2}""", token, sesion) }
        assertEquals(abierta.bodyAsText(), HttpStatusCode.OK, abierta.status)
        val id = JSON_LAN.decodeFromString(CuentaDto.serializer(), abierta.bodyAsText()).id
        val cana = Ejemplos.CANA.id to "fmt-cana"
        enviar(id, listOf(Ejemplos.SECRETO.id to "fmt-secreto-racion", cana, cana), token, sesion)

        var c = cuenta(id, token, sesion)
        val marchar = client.post("/lan/v1/cuentas/$id/marchar") { json("""{"version":${c.version},"paseId":"${Ejemplos.SEGUNDOS.id}"}""", token, sesion) }
        assertEquals(marchar.bodyAsText(), HttpStatusCode.OK, marchar.status)

        c = cuenta(id, token, sesion)
        val servir = client.post("/lan/v1/cuentas/$id/lineas/${c.lineas[0].id}/servir") { json("""{"version":${c.version}}""", token, sesion) }
        assertEquals(servir.bodyAsText(), HttpStatusCode.OK, servir.status)

        c = cuenta(id, token, sesion)
        val anular = client.post("/lan/v1/cuentas/$id/lineas/${c.lineas[1].id}/anular") {
            json("""{"version":${c.version},"motivoId":"${Ejemplos.MOTIVOS.first().id}","pin":"0000"}""", token, sesion)
        }
        assertEquals(anular.bodyAsText(), HttpStatusCode.OK, anular.status)

        c = cuenta(id, token, sesion)
        val invitar = client.post("/lan/v1/cuentas/$id/lineas/${c.lineas[2].id}/invitar") {
            json("""{"version":${c.version},"motivo":"Cumpleaños","pin":"0000"}""", token, sesion)
        }
        assertEquals(invitar.bodyAsText(), HttpStatusCode.OK, invitar.status)

        c = cuenta(id, token, sesion)
        val precuenta = client.post("/lan/v1/cuentas/$id/precuenta") { json("""{"version":${c.version}}""", token, sesion) }
        assertEquals(precuenta.bodyAsText(), HttpStatusCode.OK, precuenta.status)

        assertEquals(paco, cuenta(id, token, sesion).empleadoId)
        val firmados = e.auditoria.eventos.filter { it.tipo == TipoEvento.LINEA_ANULADA || it.tipo == TipoEvento.INVITACION }
        assertEquals(listOf(paco, paco), firmados.map { it.empleadoId })
        assertEquals(listOf(paco), e.trabajos.flujo.value.filter { it.tipo == TipoTrabajo.PRECUENTA }.map { it.creadoPor })
    }

    @Test
    fun `sin nadie en la tablet el móvil abre una barra y la anula`() = prueba { token, sesion ->
        val b = client.post("/lan/v1/barra/abrir") { json("""{"nombre":"Luis"}""", token, sesion) }
        assertEquals(b.bodyAsText(), HttpStatusCode.OK, b.status)
        val barra = JSON_LAN.decodeFromString(CuentaDto.serializer(), b.bodyAsText())
        assertEquals(paco, barra.empleadoId)
        enviar(barra.id, listOf(Ejemplos.CANA.id to "fmt-cana"), token, sesion)
        val c = cuenta(barra.id, token, sesion)
        val anular = client.post("/lan/v1/cuentas/${barra.id}/anular") {
            json("""{"version":${c.version},"motivoId":"${Ejemplos.MOTIVOS.first().id}","pin":"0000"}""", token, sesion)
        }
        assertEquals(anular.bodyAsText(), HttpStatusCode.OK, anular.status)
        assertEquals(paco, e.auditoria.eventos.single { it.tipo == TipoEvento.CUENTA_ANULADA }.empleadoId)
    }

    @Test
    fun `sin nadie en la tablet un caso de la tablet no se hace`() = prueba { _, _ ->
        val err = runCatching { e.abrirMesa(Ejemplos.I1.id, 2) }.exceptionOrNull()
        assertTrue(err is ErrorCuenta.SinPermiso)
    }
}
