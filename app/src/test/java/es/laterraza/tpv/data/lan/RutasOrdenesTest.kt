package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.domain.Ejemplos

import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Las órdenes del móvil sobre la cuenta: marchar, precuenta, servir, anular, invitar y agotados (entrega 3). */
class RutasOrdenesTest {

    private val e = Escenario().also {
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

    private suspend fun ApplicationTestBuilder.mesaEnviada(token: String, sesion: String): CuentaDto {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val v1 = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", 1)
        e.enviar(c.id, v1.version)
        return JSON_LAN.decodeFromString(CuentaDto.serializer(), client.get("/lan/v1/cuentas/${c.id}") { credenciales(token, sesion) }.bodyAsText())
    }

    @Test
    fun `marchar devuelve la cuenta y repetir con la versión vieja da cuenta_cambiada`() = prueba { token, sesion ->
        val c = mesaEnviada(token, sesion)
        val cuerpo = """{"version":${c.version},"paseId":"${Ejemplos.SEGUNDOS.id}"}"""
        val r = client.post("/lan/v1/cuentas/${c.id}/marchar") { json(cuerpo, token, sesion) }
        assertEquals(HttpStatusCode.OK, r.status)
        val otra = client.post("/lan/v1/cuentas/${c.id}/marchar") { json(cuerpo, token, sesion) }
        assertEquals(HttpStatusCode.Conflict, otra.status)
        assertTrue(otra.bodyAsText().contains("cuenta_cambiada"))
    }

    @Test
    fun `anular algo enviado sin PIN da pin_necesario, con PIN malo pin y con el bueno la cuenta`() = prueba { token, sesion ->
        val c = mesaEnviada(token, sesion)
        val l = c.lineas.first().id
        fun cuerpo(pin: String?) =
            """{"version":${c.version},"motivoId":"${Ejemplos.MOTIVOS.first().id}"${pin?.let { ",\"pin\":\"$it\"" } ?: ""}}"""
        val sin = client.post("/lan/v1/cuentas/${c.id}/lineas/$l/anular") { json(cuerpo(null), token, sesion) }
        assertEquals(HttpStatusCode.Forbidden, sin.status)
        assertTrue(sin.bodyAsText().contains("pin_necesario"))
        val malo = client.post("/lan/v1/cuentas/${c.id}/lineas/$l/anular") { json(cuerpo("9999"), token, sesion) }
        assertEquals(HttpStatusCode.Forbidden, malo.status)
        assertTrue(malo.bodyAsText().contains("\"pin\""))
        val bueno = client.post("/lan/v1/cuentas/${c.id}/lineas/$l/anular") { json(cuerpo("0000"), token, sesion) }
        assertEquals(HttpStatusCode.OK, bueno.status)
        assertTrue(e.auditoria.eventos.none { ev -> ev.datos.values.any { it.contains("0000") || it.contains("9999") } })
    }

    @Test
    fun `una ficha con rol de encargado que no es la del encargado entra en el móvil como camarero`() = prueba { token, _ ->
        e.empleados.insertar(Empleado("emp-otro", "Otro", RolEmpleado.ENCARGADO), e.codificadorPin.codificar("1111"))
        val s = client.post("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"empleadoId":"emp-otro","pin":"1111"}""")
        }
        val dto = JSON_LAN.decodeFromString(SesionDto.serializer(), s.bodyAsText())
        assertEquals("CAMARERO", dto.rol)
        assertFalse(casos.esEncargado("emp-otro"))
        assertTrue(casos.esEncargado(SesionEncargado.ENCARGADO_ID))
        // Invitar le pide el PIN del encargado, como a cualquier camarero.
        val c = mesaEnviada(token, dto.token)
        val r = client.post("/lan/v1/cuentas/${c.id}/lineas/${c.lineas.first().id}/invitar") {
            json("""{"version":${c.version},"motivo":"Cumpleaños"}""", token, dto.token)
        }
        assertTrue(r.status != HttpStatusCode.OK)
    }

    @Test
    fun `el encargado con sesión en el móvil invita sin PIN`() = prueba { token, _ ->
        val s = client.post("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"empleadoId":"${SesionEncargado.ENCARGADO_ID}","pin":"0000"}""")
        }
        val dto = JSON_LAN.decodeFromString(SesionDto.serializer(), s.bodyAsText())
        assertEquals("ENCARGADO", dto.rol)
        val c = mesaEnviada(token, dto.token)
        val r = client.post("/lan/v1/cuentas/${c.id}/lineas/${c.lineas.first().id}/invitar") {
            json("""{"version":${c.version},"motivo":"Cumpleaños"}""", token, dto.token)
        }
        assertEquals(HttpStatusCode.OK, r.status)
    }

    @Test
    fun `un camarero no marca agotados`() = prueba { token, sesion ->
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        val r = client.post("/lan/v1/productos/${Ejemplos.CANA.id}/agotado") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.Forbidden, r.status)
        assertTrue(r.bodyAsText().contains("sin_permiso"))
    }

    @Test
    fun `con el ajuste activo el camarero marca y quita agotados, y un plato que no existe da 404`() = prueba { token, sesion ->
        val r = client.post("/lan/v1/productos/${Ejemplos.CANA.id}/agotado") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.OK, r.status)
        val q = client.delete("/lan/v1/productos/${Ejemplos.CANA.id}/agotado") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.OK, q.status)
        val nada = client.post("/lan/v1/productos/no-existe/agotado") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.NotFound, nada.status)
    }

    @Test
    fun `precuenta deja trabajo de impresión y la barra se abre a nombre del camarero`() = prueba { token, sesion ->
        val c = mesaEnviada(token, sesion)
        val r = client.post("/lan/v1/cuentas/${c.id}/precuenta") { json("""{"version":${c.version}}""", token, sesion) }
        assertEquals(HttpStatusCode.OK, r.status)
        assertTrue(e.trabajos.flujo.value.any { it.tipo == TipoTrabajo.PRECUENTA })
        val b = client.post("/lan/v1/barra/abrir") { json("""{"nombre":"Luis"}""", token, sesion) }
        assertEquals(HttpStatusCode.OK, b.status)
        assertEquals(paco, JSON_LAN.decodeFromString(CuentaDto.serializer(), b.bodyAsText()).empleadoId)
    }

    @Test
    fun `abrir la barra dos veces con el mismo id devuelve la misma cuenta`() = prueba { token, sesion ->
        val cuerpo = """{"nombre":"Luis","id":"barra-1"}"""
        val a = client.post("/lan/v1/barra/abrir") { json(cuerpo, token, sesion) }
        val b = client.post("/lan/v1/barra/abrir") { json(cuerpo, token, sesion) }
        assertEquals(HttpStatusCode.OK, b.status)
        assertEquals(
            JSON_LAN.decodeFromString(CuentaDto.serializer(), a.bodyAsText()).id,
            JSON_LAN.decodeFromString(CuentaDto.serializer(), b.bodyAsText()).id,
        )
        assertEquals(1, e.cuentas.cuentas.value.size)
    }

    @Test
    fun `una nota de más de 140 da datos`() = prueba { token, sesion ->
        val c = mesaEnviada(token, sesion)
        val r = client.post("/lan/v1/cuentas/${c.id}/anular") {
            json(
                """{"version":${c.version},"motivoId":"${Ejemplos.MOTIVOS.first().id}","nota":"${"x".repeat(141)}","pin":"0000"}""",
                token, sesion,
            )
        }
        assertEquals(HttpStatusCode.BadRequest, r.status)
        assertTrue(r.bodyAsText().contains("datos"))
    }

    @Test
    fun `un motivo de invitar de más de 140 da datos y uno de 140 pasa`() = prueba { token, sesion ->
        val c = mesaEnviada(token, sesion)
        val ruta = "/lan/v1/cuentas/${c.id}/lineas/${c.lineas.first().id}/invitar"
        val largo = client.post(ruta) {
            json("""{"version":${c.version},"motivo":"${"x".repeat(141)}","pin":"0000"}""", token, sesion)
        }
        assertEquals(HttpStatusCode.BadRequest, largo.status)
        assertTrue(largo.bodyAsText().contains("datos"))
        assertTrue(largo.bodyAsText().contains("Como mucho 140 letras"))
        val justo = client.post(ruta) {
            json("""{"version":${c.version},"motivo":"${"x".repeat(140)}","pin":"0000"}""", token, sesion)
        }
        assertEquals(HttpStatusCode.OK, justo.status)
    }

    @Test
    fun `servir deja la línea servida`() = prueba { token, sesion ->
        val enviada = mesaEnviada(token, sesion)
        val c = e.marchar(enviada.id, enviada.version, Ejemplos.SEGUNDOS.id)
        val l = c.lineas.first().id
        val r = client.post("/lan/v1/cuentas/${c.id}/lineas/$l/servir") { json("""{"version":${c.version}}""", token, sesion) }
        assertEquals(HttpStatusCode.OK, r.status)
        val dto = JSON_LAN.decodeFromString(CuentaDto.serializer(), r.bodyAsText())
        assertEquals(EstadoLinea.SERVIDA.name, dto.lineas.first { it.id == l }.estado)
    }

    @Test
    fun `cinco PIN malos dan bloqueado con la espera`() = prueba { token, sesion ->
        val c = mesaEnviada(token, sesion)
        val l = c.lineas.first().id
        val cuerpo = """{"version":${c.version},"motivoId":"${Ejemplos.MOTIVOS.first().id}","pin":"9999"}"""
        var ultima = client.post("/lan/v1/cuentas/${c.id}/lineas/$l/anular") { json(cuerpo, token, sesion) }
        repeat(6) {
            if (ultima.status.value != 423) ultima = client.post("/lan/v1/cuentas/${c.id}/lineas/$l/anular") { json(cuerpo, token, sesion) }
        }
        assertEquals(423, ultima.status.value)
        val err = JSON_LAN.decodeFromString(ErrorDto.serializer(), ultima.bodyAsText())
        assertEquals("bloqueado", err.error)
        assertTrue((err.esperaMs ?: 0L) > 0L)
    }
}
