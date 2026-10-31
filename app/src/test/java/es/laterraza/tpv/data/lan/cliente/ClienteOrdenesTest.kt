package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.lan.AlmacenClaveCertificado
import es.laterraza.tpv.data.lan.CertificadoLan
import es.laterraza.tpv.data.lan.ErrorDto
import es.laterraza.tpv.data.lan.JSON_LAN
import es.laterraza.tpv.data.lan.OkDto
import es.laterraza.tpv.data.lan.ServidorLan
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receiveText
import io.ktor.server.request.uri
import io.ktor.server.response.respondText
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Las órdenes nuevas del móvil contra un servidor de prueba (mismo motor TLS y misma huella que el real)
 * que responde un error por ruta y guarda cada petición para inspeccionarla.
 */
class ClienteOrdenesTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private class Peticion(val metodo: String, val url: String, val cuerpo: String)

    private val puerto = ServerSocket(0).use { it.localPort }
    private val peticiones = CopyOnWriteArrayList<Peticion>()
    private lateinit var servidor: ServidorLan
    private lateinit var huella: String

    /** Cuenta mínima válida para las respuestas correctas. */
    private val cuentaJson = """{"id":"c1","tipo":"BARRA","zonaId":"z1","estado":"ABIERTA","version":4,"abiertaTs":1,"empleadoId":"e1","dispositivoId":"d1"}"""

    private fun error(e: ErrorDto) = JSON_LAN.encodeToString(ErrorDto.serializer(), e)

    @Before
    fun arrancar() {
        val claves = object : AlmacenClaveCertificado {
            var c: CharArray? = null
            override fun leer() = c
            override fun guardar(clave: CharArray) { c = clave }
        }
        val certificados = CertificadoLan(File(carpeta.root, "core.p12"), claves)
        huella = certificados.obtener().huella
        servidor = ServidorLan(certificados)
        servidor.arrancar(puerto) { modulo() }
    }

    @After
    fun parar() = servidor.detener()

    private fun Application.modulo() {
        routing {
            route("/lan/v1/{...}") {
                handle {
                    val cuerpo = call.receiveText()
                    val uri = call.request.uri
                    peticiones += Peticion(call.request.httpMethod.value, uri, cuerpo)
                    val (estado, texto) = when {
                        uri.endsWith("/marchar") -> HttpStatusCode.Conflict to error(ErrorDto("cuenta_cambiada", "La cuenta ha cambiado"))
                        uri.endsWith("/precuenta") -> HttpStatusCode.Forbidden to error(ErrorDto("pin", "PIN incorrecto"))
                        uri.endsWith("/servir") -> HttpStatusCode.Forbidden to error(ErrorDto("pin_necesario", "Hace falta el PIN"))
                        uri.contains("/lineas/bloq/anular") -> HttpStatusCode.fromValue(423) to error(ErrorDto("bloqueado", "Bloqueado", esperaMs = 120_000))
                        uri.contains("/lineas/sinpin/anular") -> HttpStatusCode.Forbidden to error(ErrorDto("pin_sin_crear", "Crea tu PIN"))
                        uri.contains("/lineas/nope/anular") -> HttpStatusCode.Forbidden to error(ErrorDto("sin_permiso", "Sin permiso"))
                        uri.contains("/agotado") -> HttpStatusCode.OK to JSON_LAN.encodeToString(OkDto.serializer(), OkDto())
                        else -> HttpStatusCode.OK to cuentaJson
                    }
                    call.respondText(texto, ContentType.Application.Json, estado)
                }
            }
        }
    }

    private fun cliente() = ClienteLan("127.0.0.1", puerto, huella)

    private fun fallo(bloque: suspend () -> Unit): ErrorComandera =
        runBlocking { runCatching { bloque() }.exceptionOrNull() as ErrorComandera }

    @Test
    fun `los errores nuevos llegan con su tipo`() {
        cliente().use { c ->
            assertEquals(TipoErrorComandera.CUENTA_CAMBIADA, fallo { c.marchar("t", "s", "c1", 3, "p") }.tipo)
            assertEquals(TipoErrorComandera.PIN, fallo { c.precuenta("t", "s", "c1", 3) }.tipo)
            assertEquals(TipoErrorComandera.PIN_NECESARIO, fallo { c.servir("t", "s", "c1", 3, "l1") }.tipo)
            val b = fallo { c.anularLinea("t", "s", "c1", 3, "bloq", "m", null, "1111") }
            assertEquals(TipoErrorComandera.BLOQUEADO, b.tipo)
            assertEquals(120_000L, b.esperaMs)
            assertEquals(TipoErrorComandera.PIN_SIN_CREAR, fallo { c.anularLinea("t", "s", "c1", 3, "sinpin", "m", null, null) }.tipo)
            val s = fallo { c.anularLinea("t", "s", "c1", 3, "nope", "m", null, null) }
            assertEquals(TipoErrorComandera.SIN_PERMISO, s.tipo)
            assertNull(s.esperaMs)
        }
    }

    @Test
    fun `anular manda el PIN en el cuerpo y nunca en la URL`() {
        cliente().use { c -> runBlocking { c.anularLinea("t", "s", "c1", 3, "l1", "m1", "nota", "4321") } }
        val pedida = peticiones.single()
        assertFalse(pedida.url.contains("4321"))
        assertTrue(pedida.cuerpo.contains("\"pin\":\"4321\""))
    }

    @Test
    fun `cada orden usa su ruta, su método y su cuerpo`() {
        cliente().use { c ->
            runBlocking {
                c.abrirBarra("t", "s", "Barra 1")
                c.invitar("t", "s", "c1", 3, "l1", "cortesía", "4321")
                c.anularCuenta("t", "s", "c1", 3, "m1", null, null)
                c.agotado("t", "s", "p1", true)
                c.agotado("t", "s", "p1", false)
            }
        }
        val vistas = peticiones.map { "${it.metodo} ${it.url.removePrefix("/lan/v1")}" }
        assertEquals(
            listOf(
                "POST /barra/abrir",
                "POST /cuentas/c1/lineas/l1/invitar",
                "POST /cuentas/c1/anular",
                "POST /productos/p1/agotado",
                "DELETE /productos/p1/agotado",
            ),
            vistas,
        )
        val cuerpo = Json.parseToJsonElement(peticiones[1].cuerpo) as JsonObject
        assertEquals(buildJsonObject { put("version", 3); put("motivo", "cortesía"); put("pin", "4321") }, cuerpo)
    }

}
