package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.CrearInvitacion
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.application.pantalla.CartaActual
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.personal.Dispositivo
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.utils.io.ByteReadChannel
import org.junit.Assert.assertEquals
import org.junit.Test

class RutasLanTest {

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

    private fun prueba(bloque: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { moduloLan(casos) }
        bloque()
    }

    private suspend fun conMovil(): String {
        e.dispositivos.insertar(Dispositivo("dev-1", "Móvil de Paco", "emp-encargado", Ejemplos.T0), sha256("token-1"))
        return "token-1"
    }

    @Test
    fun `emparejar por la red`() = prueba {
        val inv = CrearInvitacion(e.emparejamientos, e.empleados, e.secretos, e.sesion, e.reloj)("Móvil", "emp-encargado")
        val r = client.post("/lan/v1/pair") {
            contentType(ContentType.Application.Json)
            setBody("""{"codigo":"${inv.codigo}","modelo":"Xiaomi"}""")
        }
        assertEquals(HttpStatusCode.OK, r.status)
        val id = JSON_LAN.decodeFromString(SolicitudDto.serializer(), r.bodyAsText()).solicitudId
        val estado = client.get("/lan/v1/pair/$id") { header(CABECERA_CODIGO, inv.codigo) }
        assertEquals("""{"estado":"pendiente"}""", estado.bodyAsText())
        val malo = client.post("/lan/v1/pair") {
            contentType(ContentType.Application.Json)
            setBody("""{"codigo":"otro","modelo":"Xiaomi"}""")
        }
        assertEquals(HttpStatusCode.Gone, malo.status)
        assertEquals("""{"error":"caducado","mensaje":"El código ha caducado: genera otro en la caja"}""", malo.bodyAsText())
    }

    @Test
    fun `sin token o con uno malo, 401`() = prueba {
        val r = client.get("/lan/v1/employees")
        assertEquals(HttpStatusCode.Unauthorized, r.status)
        assertEquals("revocado", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
        val otro = client.get("/lan/v1/employees") { header(HttpHeaders.Authorization, "Bearer otro") }
        assertEquals(HttpStatusCode.Unauthorized, otro.status)
    }

    @Test
    fun `empleados, sesión, quién soy y cerrar`() = prueba {
        val token = conMovil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        val lista = client.get("/lan/v1/employees") { header(HttpHeaders.Authorization, "Bearer $token") }
        val empleados = JSON_LAN.decodeFromString(EmpleadosDto.serializer(), lista.bodyAsText())
        assertEquals(listOf("Encargado", "Paco"), empleados.empleados.map { it.nombre })
        assertEquals("emp-encargado", empleados.porDefectoId)

        val malo = client.post("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"empleadoId":"$paco","pin":"9999"}""")
        }
        assertEquals(HttpStatusCode.Forbidden, malo.status)
        assertEquals("PIN incorrecto", JSON_LAN.decodeFromString(ErrorDto.serializer(), malo.bodyAsText()).mensaje)

        val bueno = client.post("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"empleadoId":"$paco","pin":"1234"}""")
        }
        val sesion = JSON_LAN.decodeFromString(SesionDto.serializer(), bueno.bodyAsText())
        assertEquals("Paco", sesion.nombre)

        val yo = client.get("/lan/v1/me") {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(CABECERA_SESION, sesion.token)
        }
        assertEquals(YoDto("dev-1", "Móvil de Paco", paco, "Paco"), JSON_LAN.decodeFromString(YoDto.serializer(), yo.bodyAsText()))

        client.delete("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(CABECERA_SESION, sesion.token)
        }
        val tarde = client.get("/lan/v1/me") {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(CABECERA_SESION, sesion.token)
        }
        assertEquals(HttpStatusCode.Unauthorized, tarde.status)
        assertEquals("sesion", JSON_LAN.decodeFromString(ErrorDto.serializer(), tarde.bodyAsText()).error)
    }

    @Test
    fun `bloqueado devuelve 423`() = prueba {
        val token = conMovil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        repeat(5) {
            client.post("/lan/v1/session") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody("""{"empleadoId":"$paco","pin":"9999"}""")
            }
        }
        val r = client.post("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"empleadoId":"$paco","pin":"1234"}""")
        }
        assertEquals(423, r.status.value)
        assertEquals("bloqueado", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
    }

    @Test
    fun `una petición mal formada es 400`() = prueba {
        val r = client.post("/lan/v1/pair") {
            contentType(ContentType.Application.Json)
            setBody("no es json")
        }
        assertEquals(HttpStatusCode.BadRequest, r.status)
        assertEquals("peticion", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
    }

    @Test
    fun `un cuerpo demasiado grande es 413`() = prueba {
        val grande = """{"codigo":"${"a".repeat(5_000)}","modelo":"Xiaomi"}"""
        val r = client.post("/lan/v1/pair") {
            contentType(ContentType.Application.Json)
            setBody(grande)
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, r.status)
        assertEquals("peticion", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
    }

    @Test
    fun `un cuerpo troceado sin longitud también se limita`() = prueba {
        val bytes = """{"codigo":"${"a".repeat(5_000)}","modelo":"Xiaomi"}""".toByteArray()
        val r = client.post("/lan/v1/pair") {
            setBody(object : OutgoingContent.ReadChannelContent() {
                override val contentType = ContentType.Application.Json
                override fun readFrom(): ByteReadChannel = ByteReadChannel(bytes)
            })
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, r.status)
    }

    @Test
    fun `un dispositivo no cierra la sesión de otro`() = prueba {
        val token = conMovil()
        e.dispositivos.insertar(Dispositivo("dev-2", "Otro móvil", "emp-encargado", Ejemplos.T0), sha256("token-2"))
        val paco = e.personal.alta("Paco", "1234", "1234")
        val sesion = JSON_LAN.decodeFromString(
            SesionDto.serializer(),
            client.post("/lan/v1/session") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody("""{"empleadoId":"$paco","pin":"1234"}""")
            }.bodyAsText(),
        )
        client.delete("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer token-2")
            header(CABECERA_SESION, sesion.token)
        }
        val sigue = client.get("/lan/v1/me") {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(CABECERA_SESION, sesion.token)
        }
        assertEquals(HttpStatusCode.OK, sigue.status)
    }
}
