package es.laterraza.tpv.data.web

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.FakeAjustes
import es.laterraza.tpv.application.tarjeta.ModoPruebasTarjeta
import es.laterraza.tpv.application.web.AlmacenConfigWeb
import es.laterraza.tpv.application.web.CLAVE_WEB
import es.laterraza.tpv.application.web.ClaveNoLeida
import es.laterraza.tpv.application.web.ConfigWeb
import es.laterraza.tpv.application.web.DireccionesWeb
import es.laterraza.tpv.application.web.FakeAlmacenConfigWeb
import es.laterraza.tpv.application.web.ResultadoEnvio
import es.laterraza.tpv.data.lan.AlmacenClaveCertificado
import es.laterraza.tpv.data.lan.CertificadoCore
import es.laterraza.tpv.data.lan.CertificadoLan
import es.laterraza.tpv.data.lan.ConfianzaFijada
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
import io.ktor.server.netty.Netty
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receive
import io.ktor.server.request.uri
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val CUERPO = """{"version":1,"nombre":"Piñón 🔒"}"""

/** El cartero contra un servidor HTTPS de este equipo. */
class CarteroHttpTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private class Peticion(val metodo: String, val uri: String, val cabeceras: Map<String, String>, val cuerpo: ByteArray)

    private val peticiones = CopyOnWriteArrayList<Peticion>()
    private var contestar: suspend (ApplicationCall) -> Unit = { it.json(200, """{"ok":true}""") }
    private lateinit var servidor: EmbeddedServer<*, *>
    private lateinit var certificado: CertificadoCore
    private var puerto = 0

    private val almacen = FakeAlmacenConfigWeb(claveGuardada = CLAVE_WEB)

    @Before
    fun arrancar() {
        certificado = CertificadoLan(File(carpeta.root, "prueba.p12"), object : AlmacenClaveCertificado {
            override fun leer(): CharArray? = null
            override fun guardar(clave: CharArray) = Unit
        }).obtener()
        servidor = embeddedServer(
            Netty,
            environment = applicationEnvironment(),
            configure = {
                sslConnector(certificado.almacen, CertificadoCore.ALIAS, { certificado.clave.clone() }, { certificado.clave.clone() }) {
                    host = "127.0.0.1"
                    port = 0
                }
            },
        ) {
            routing {
                route("{...}") {
                    handle {
                        val cabeceras = call.request.headers.entries().associate { it.key.lowercase() to it.value.joinToString(",") }
                        peticiones += Peticion(call.request.httpMethod.value, call.request.uri, cabeceras, call.receive<ByteArray>())
                        contestar(call)
                    }
                }
            }
        }
        servidor.start(wait = false)
        puerto = runBlocking { servidor.engine.resolvedConnectors().first().port }
        almacen.flujo.value = ConfigWeb(true, "https://127.0.0.1:$puerto/carta/")
    }

    @After
    fun parar() {
        servidor.stop(0, 500)
    }

    private suspend fun ApplicationCall.json(estado: Int, cuerpo: String) =
        respondText(cuerpo, ContentType.Application.Json, HttpStatusCode.fromValue(estado))

    /** El certificado de esta prueba no lo avala nadie ni lleva el nombre de este equipo. */
    private fun fiarse(c: HttpsURLConnection) {
        fiarseSinNombre(c)
        c.hostnameVerifier = HostnameVerifier { _, _ -> true }
    }

    private fun fiarseSinNombre(c: HttpsURLConnection) {
        c.sslSocketFactory = ConfianzaFijada(certificado.huella).contexto().socketFactory
    }

    private fun cartero(plazoMs: Long = 5_000, tls: (HttpsURLConnection) -> Unit = ::fiarse, pruebas: Boolean = true) =
        CarteroHttp(almacen, DireccionesWeb(ModoPruebasTarjeta(FakeAjustes(), pruebas)) { true }, clienteWeb(tls), plazoMs)

    private fun enviar(c: CarteroHttp = cartero()) = runBlocking { c.enviar(1_798_700_000_123, CUERPO) }

    @Test
    fun `la firma es la del vector que comparten Python, PHP y la caja`() {
        val v = Json.parseToJsonElement(File("../web/pruebas/vector.json").readText()).jsonObject
        fun texto(k: String) = v.getValue(k).jsonPrimitive.content
        assertEquals(texto("firma"), firmaCarta(texto("clave"), v.getValue("numero").jsonPrimitive.long, texto("cuerpo").toByteArray()))
    }

    @Test
    fun `manda la carta firmada al receptor, y nada más`() {
        assertEquals(ResultadoEnvio.Ok, enviar())
        val p = peticiones.single()
        assertEquals("POST" to "/carta/recibir.php", p.metodo to p.uri)
        assertEquals(CUERPO, p.cuerpo.toString(Charsets.UTF_8))
        assertEquals("1798700000123", p.cabeceras["x-carta-numero"])
        assertEquals(firmaCarta(CLAVE_WEB, 1_798_700_000_123, p.cuerpo), p.cabeceras["x-carta-firma"])
        assertTrue(p.cabeceras.getValue("content-type").startsWith("application/json"))
        assertEquals("TizaPOS", p.cabeceras["user-agent"])
        assertFalse(p.cabeceras.values.any { CLAVE_WEB in it })
    }

    @Test
    fun `cada respuesta del receptor se entiende`() {
        val casos = listOf(
            Triple(401, """{"ok":false}""", ResultadoEnvio.ClaveMala),
            Triple(409, """{"ultimo":1798700000999}""", ResultadoEnvio.Atrasado(1_798_700_000_999)),
            Triple(413, """{"ok":false}""", ResultadoEnvio.CartaRechazada),
            Triple(422, """{"ok":false}""", ResultadoEnvio.CartaRechazada),
            Triple(405, """{"ok":false}""", ResultadoEnvio.NoEsLaWeb),
            Triple(404, "<h1>No está</h1>", ResultadoEnvio.NoEsLaWeb),
            Triple(403, "", ResultadoEnvio.NoEsLaWeb),
            Triple(500, """{"ok":false}""", ResultadoEnvio.WebAveriada),
            Triple(503, "", ResultadoEnvio.WebAveriada),
            Triple(200, "<h1>Bienvenido</h1>", ResultadoEnvio.NoEsLaWeb),
            Triple(200, "", ResultadoEnvio.NoEsLaWeb),
            Triple(200, """{"ok":false}""", ResultadoEnvio.NoEsLaWeb),
            Triple(200, "[]", ResultadoEnvio.NoEsLaWeb),
            Triple(409, """{"ultimo":"muchos"}""", ResultadoEnvio.NoEsLaWeb),
            // Con uno más ya no cabría en las 18 cifras que admite la web.
            Triple(409, """{"ultimo":999999999999999999}""", ResultadoEnvio.NoEsLaWeb),
            Triple(422, "otra cosa", ResultadoEnvio.NoEsLaWeb),
        )
        for ((estado, cuerpo, esperado) in casos) {
            contestar = { it.json(estado, cuerpo) }
            assertEquals("$estado $cuerpo", esperado, enviar())
        }
    }

    @Test
    fun `no sigue redirecciones`() {
        for (estado in listOf(301, 302, 307, 308)) {
            peticiones.clear()
            contestar = {
                it.response.header("Location", "https://127.0.0.1:$puerto/otra/")
                it.json(estado, """{"ok":true}""")
            }
            assertEquals(ResultadoEnvio.NoEsLaWeb, enviar())
            assertEquals(listOf("/carta/recibir.php"), peticiones.map { it.uri })
        }
    }

    @Test
    fun `una respuesta enorme no se lee entera`() {
        contestar = { it.respondBytes(ByteArray(20_000_000) { ' '.code.toByte() }, ContentType.Application.Json) }
        repeat(5) { assertEquals(ResultadoEnvio.NoEsLaWeb, enviar()) }
    }

    @Test
    fun `el plazo es de 10 segundos y vale para todo el envío`() {
        assertEquals(10_000L, PLAZO_ENVIO_MS)
        val puerta = CompletableDeferred<Unit>()
        try {
            contestar = { puerta.await() }
            assertEquals(ResultadoEnvio.SinConexion, enviar(cartero(plazoMs = 300)))
            // Gota a gota: siempre llega algo, pero no se espera más.
            contestar = {
                it.respondTextWriter(ContentType.Application.Json) {
                    repeat(100) {
                        write(" ")
                        flush()
                        delay(50)
                    }
                }
            }
            val inicio = System.nanoTime()
            assertEquals(ResultadoEnvio.SinConexion, enviar(cartero(plazoMs = 300)))
            assertTrue((System.nanoTime() - inicio) / 1_000_000 < 3_000)
        } finally {
            puerta.complete(Unit)
        }
    }

    @Test
    fun `si la web manda las cabeceras y se calla, el plazo total es el mismo`() {
        // A mano: Ktor no manda las cabeceras solas.
        val claves = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(certificado.almacen, certificado.clave.clone()) }
        val contexto = SSLContext.getInstance("TLS").apply { init(claves.keyManagers, null, null) }
        contexto.serverSocketFactory.createServerSocket(0).use { callada ->
            val conexiones = CopyOnWriteArrayList<Socket>()
            val mandadas = CountDownLatch(1)
            thread(isDaemon = true) {
                runCatching {
                    val s = callada.accept().also { conexiones += it }
                    s.getInputStream().read(ByteArray(8_192))
                    s.getOutputStream().run {
                        write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 11\r\n\r\n".toByteArray())
                        flush()
                    }
                    mandadas.countDown()
                }
            }
            almacen.flujo.value = ConfigWeb(true, "https://127.0.0.1:${callada.localPort}/")
            try {
                val inicio = System.nanoTime()
                assertEquals(ResultadoEnvio.SinConexion, enviar(cartero(plazoMs = 2_000)))
                val ms = (System.nanoTime() - inicio) / 1_000_000
                assertEquals("no han llegado a salir las cabeceras", 0L, mandadas.count)
                assertTrue("$ms ms", ms < 6_000)
            } finally {
                conexiones.forEach { it.close() }
            }
        }
    }

    @Test
    fun `quien envía no toca la red ni para cerrar`() {
        contestar = { it.respondBytes(ByteArray(20_000_000) { ' '.code.toByte() }, ContentType.Application.Json) }
        val c = cartero()
        val hilo = Executors.newSingleThreadExecutor()
        try {
            var quien: Thread? = null
            val vistos = mutableSetOf<String>()
            val envio = hilo.submit {
                quien = Thread.currentThread()
                repeat(3) { enviar(c) }
            }
            while (!envio.isDone) {
                quien?.stackTrace?.filter { it.className.startsWith("sun.net.") || it.className.startsWith("sun.security.ssl.") }?.forEach { vistos += "${it.className}.${it.methodName}" }
                Thread.sleep(1)
            }
            envio.get()
            assertEquals(emptySet<String>(), vistos)
        } finally {
            hilo.shutdownNow()
        }
    }

    @Test
    fun `una cancelación ajena es un fallo pasajero`() {
        assertEquals(ResultadoEnvio.SinConexion, enviar(cartero(tls = { throw CancellationException("de otro") })))
    }

    @Test
    fun `si ahora no se puede leer la clave, no la da por mala`() {
        val roto = object : AlmacenConfigWeb by almacen {
            override suspend fun clave(): String? = throw ClaveNoLeida(IllegalStateException("el Keystore no contesta"))
        }
        val c = CarteroHttp(roto, DireccionesWeb(ModoPruebasTarjeta(FakeAjustes(), true)) { true }, clienteWeb(::fiarse))
        assertEquals(ResultadoEnvio.ClaveNoLeida, enviar(c))
        assertTrue(peticiones.isEmpty())
    }

    @Test
    fun `sin nadie al otro lado no hay conexión`() {
        val libre = ServerSocket(0).use { it.localPort }
        almacen.flujo.value = ConfigWeb(true, "https://127.0.0.1:$libre/")
        assertEquals(ResultadoEnvio.SinConexion, enviar())
    }

    @Test
    fun `un certificado que no avala nadie no vale`() {
        assertEquals(ResultadoEnvio.ConexionNoSegura, enviar(cartero(tls = {})))
        // Ni uno que vale para otro nombre.
        assertEquals(ResultadoEnvio.ConexionNoSegura, enviar(cartero(tls = ::fiarseSinNombre)))
        assertTrue(peticiones.isEmpty())
    }

    @Test
    fun `una dirección que aquí no se puede usar no recibe nada`() {
        // La que se guardó en la app de pruebas, en un bar de verdad.
        assertEquals(ResultadoEnvio.DireccionNoPermitida, enviar(cartero(pruebas = false)))
        almacen.flujo.value = ConfigWeb(true, null)
        assertEquals(ResultadoEnvio.DireccionNoPermitida, enviar())
        // Y al revés: en el bar de ejemplo, una web de verdad.
        almacen.flujo.value = ConfigWeb(true, "https://www.ejemplo.es/carta/")
        val demo = CarteroHttp(almacen, DireccionesWeb(ModoPruebasTarjeta(FakeAjustes(mapOf(Ajuste.DEMO to "1")), false)) { true }, clienteWeb())
        assertEquals(ResultadoEnvio.DireccionNoPermitida, enviar(demo))
        assertTrue(peticiones.isEmpty())
    }

    @Test
    fun `sin una clave que valga no se envía nada`() {
        for (mala in listOf(null, "", "CLAVEDEPRUEBANXVALE23456787J")) {
            almacen.claveGuardada = mala
            assertEquals(ResultadoEnvio.ClaveMala, enviar())
        }
        assertTrue(peticiones.isEmpty())
    }

    @Test
    fun `cancelar no espera a la web`() = runBlocking {
        val puerta = CompletableDeferred<Unit>()
        contestar = { puerta.await() }
        val inicio = System.nanoTime()
        val envio = launch(Dispatchers.Default) { cartero(plazoMs = 10_000).enviar(1, CUERPO) }
        withTimeout(5_000) { while (peticiones.isEmpty()) delay(10) }
        envio.cancelAndJoin()
        puerta.complete(Unit)
        assertTrue((System.nanoTime() - inicio) / 1_000_000 < 8_000)
    }

    @Test
    fun `la clave no sale en ningún mensaje`() {
        val salida = ByteArrayOutputStream()
        val (out, err) = System.out to System.err
        System.setOut(PrintStream(salida, true))
        System.setErr(PrintStream(salida, true))
        val textos = mutableListOf<String>()
        try {
            val c = cartero()
            textos += c.toString()
            textos += almacen.flujo.value.toString()
            for (estado in listOf(200, 401, 500)) {
                contestar = { it.json(estado, """{"ok":${estado == 200}}""") }
                textos += enviar(c).toString()
            }
            textos += enviar(cartero(tls = {})).toString()
        } finally {
            System.setOut(out)
            System.setErr(err)
        }
        assertTrue(textos.size == 6)
        assertFalse(CLAVE_WEB in textos.joinToString() + salida.toString())
    }
}
