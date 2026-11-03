package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.application.pantalla.CartaActual
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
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

class RutasComandaTest {

    private val e = Escenario().also { it.sesion.abrir() }
    private val casos = CasosLan(
        PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj),
        ConsultarEmparejamiento(e.emparejamientos, e.reloj),
        AutenticarDispositivo(e.dispositivos, e.reloj),
        AbrirSesionEmpleado(e.empleados, e.codificadorPin, e.autorizar, e.sesionesLan, e.secretos, e.auditoria, e.reloj, e.ids),
        ValidarSesion(e.sesionesLan, e.empleados, e.reloj),
        CerrarSesionEmpleado(e.sesionesLan),
        ConsultarEmpleados(e.empleados),
        e.empleados,
        CasosComanda(e.catalogo, e.cuentas, e.abrirMesa, e.enviarDesdeComandera, CartaActual(e.catalogo, e.calendario, e.agotados, e.reloj, e.zona), e.abrirBarra, e.marchar, e.precuenta, e.servir, e.anularLinea, e.invitar, e.anularCuenta, e.marcarAgotado, e.quitarAgotado),
    )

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

    private fun io.ktor.client.request.HttpRequestBuilder.credenciales(token: String, sesion: String) {
        header(HttpHeaders.Authorization, "Bearer $token")
        header(CABECERA_SESION, sesion)
    }

    @Test
    fun `sin sesión, 401`() = prueba { token, _ ->
        val r = client.get("/lan/v1/sala") { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.Unauthorized, r.status)
        assertEquals("sesion", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
    }

    @Test
    fun `la sala trae zonas, mesas y cuentas abiertas`() = prueba { token, sesion ->
        e.abrirMesa(Ejemplos.I1.id, 2)
        val r = client.get("/lan/v1/sala") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.OK, r.status)
        val sala = JSON_LAN.decodeFromString(SalaDto.serializer(), r.bodyAsText())
        assertTrue(sala.mesas.any { it.id == Ejemplos.I1.id })
        assertEquals(listOf(Ejemplos.I1.id), sala.abiertas.map { it.mesaId })
    }

    @Test
    fun `la sala trae los motivos de anulación con todos sus campos`() = prueba { token, sesion ->
        val r = client.get("/lan/v1/sala") { credenciales(token, sesion) }
        val sala = JSON_LAN.decodeFromString(SalaDto.serializer(), r.bodyAsText())
        assertEquals(Ejemplos.MOTIVOS.map { it.aDto() }, sala.motivos)
        assertTrue(sala.motivos.isNotEmpty())
    }

    @Test
    fun `la carta lleva ETag y responde 304 si no ha cambiado`() = prueba { token, sesion ->
        val r = client.get("/lan/v1/carta") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.OK, r.status)
        val etag = r.headers[HttpHeaders.ETag]!!
        val otra = client.get("/lan/v1/carta") {
            credenciales(token, sesion)
            header(HttpHeaders.IfNoneMatch, etag)
        }
        assertEquals(HttpStatusCode.NotModified, otra.status)
    }

    @Test
    fun `la carta con el mismo contenido da siempre el mismo ETag`() = prueba { token, sesion ->
        e.agotados.marcar(Agotado("ag-1", Ejemplos.CANA.id, e.reloj.ts, Long.MAX_VALUE, "emp-encargado"))
        val a = client.get("/lan/v1/carta") { credenciales(token, sesion) }
        val b = client.get("/lan/v1/carta") { credenciales(token, sesion) }
        assertEquals(a.headers[HttpHeaders.ETag], b.headers[HttpHeaders.ETag])
        assertEquals(a.bodyAsText(), b.bodyAsText())
    }

    @Test
    fun `abrir mesa la abre a nombre del camarero, si ya está abierta, 409 con su cuenta`() = prueba { token, sesion ->
        val r = client.post("/lan/v1/mesas/${Ejemplos.I1.id}/abrir") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{"comensales":4}""")
        }
        assertEquals(HttpStatusCode.OK, r.status)
        val c = JSON_LAN.decodeFromString(CuentaDto.serializer(), r.bodyAsText())
        assertEquals(paco, c.empleadoId)
        assertEquals("dev-1", c.dispositivoId)
        val otra = client.post("/lan/v1/mesas/${Ejemplos.I1.id}/abrir") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{}""")
        }
        assertEquals(HttpStatusCode.Conflict, otra.status)
        val err = JSON_LAN.decodeFromString(ErrorDto.serializer(), otra.bodyAsText())
        assertEquals("mesa_ocupada", err.error)
        assertEquals(c.id, err.cuentaId)
    }

    @Test
    fun `enviar añade y envía, repetirlo no duplica`() = prueba { token, sesion ->
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val cuerpo = """{"lineas":[{"id":"l-1","productoId":"${Ejemplos.CANA.id}","formatoId":"fmt-cana","cantidad":2}]}"""
        val r = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(cuerpo)
        }
        assertEquals(HttpStatusCode.OK, r.status)
        val enviada = JSON_LAN.decodeFromString(CuentaDto.serializer(), r.bodyAsText())
        assertEquals(listOf("l-1"), enviada.lineas.map { it.id })
        assertTrue(enviada.lineas.none { it.estado == "PENDIENTE" })
        val otra = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(cuerpo)
        }
        assertEquals(1, JSON_LAN.decodeFromString(CuentaDto.serializer(), otra.bodyAsText()).lineas.size)
        val vista = client.get("/lan/v1/cuentas/${c.id}") { credenciales(token, sesion) }
        assertEquals(enviada.version, JSON_LAN.decodeFromString(CuentaDto.serializer(), vista.bodyAsText()).version)
    }

    @Test
    fun `enviar a una cuenta cerrada da 409 cuenta_cerrada`() = prueba { token, sesion ->
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (c.id to c.copy(estado = EstadoCuenta.COBRADA))
        val r = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{"lineas":[]}""")
        }
        assertEquals(HttpStatusCode.Conflict, r.status)
        assertEquals("cuenta_cerrada", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
    }

    @Test
    fun `un plato agotado da 409 no_disponible con la línea`() = prueba { token, sesion ->
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.agotados.marcar(Agotado("ag-1", Ejemplos.CANA.id, e.reloj.ts, Long.MAX_VALUE, "emp-encargado"))
        val r = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{"lineas":[{"id":"l-9","productoId":"${Ejemplos.CANA.id}","formatoId":"fmt-cana","cantidad":1}]}""")
        }
        assertEquals(HttpStatusCode.Conflict, r.status)
        val err = JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText())
        assertEquals("no_disponible", err.error)
        assertEquals("l-9", err.lineaId)
    }

    @Test
    fun `enviar admite hasta 32 KiB, más, 413`() = prueba { token, sesion ->
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val linea = """{"id":"%s","productoId":"${Ejemplos.CANA.id}","formatoId":"fmt-cana","cantidad":1}"""
        val treinta = (1..30).joinToString(",") { linea.format("l-$it") }
        val ok = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{"lineas":[$treinta]}""")
        }
        assertEquals(HttpStatusCode.OK, ok.status)
        val grande = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{"lineas":[],"relleno":"${"x".repeat(33 * 1024)}"}""")
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, grande.status)
    }

    @Test
    fun `una cuenta que no existe da 404`() = prueba { token, sesion ->
        val r = client.get("/lan/v1/cuentas/no-existe") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.NotFound, r.status)
    }
}
