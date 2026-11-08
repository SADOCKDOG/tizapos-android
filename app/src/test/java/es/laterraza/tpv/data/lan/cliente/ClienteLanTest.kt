package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.CrearInvitacion
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.data.lan.AlmacenClaveCertificado
import es.laterraza.tpv.data.lan.casosLanDe
import es.laterraza.tpv.data.lan.CertificadoLan
import es.laterraza.tpv.data.lan.DESCARGAS_MAXIMAS
import es.laterraza.tpv.data.lan.ConfianzaFijada
import es.laterraza.tpv.data.lan.ErrorDto
import es.laterraza.tpv.data.lan.FuenteApkDePrueba
import es.laterraza.tpv.data.lan.JSON_LAN
import es.laterraza.tpv.data.lan.VersionAppDto
import es.laterraza.tpv.data.lan.EventoLan
import es.laterraza.tpv.data.lan.ServidorLan
import es.laterraza.tpv.data.lan.moduloLan
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.personal.Dispositivo
import java.io.File
import java.net.ServerSocket
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ClienteLanTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private val e = Escenario().also { it.sesion.abrir() }
    private val puerto = ServerSocket(0).use { it.localPort }
    private lateinit var servidor: ServidorLan
    private lateinit var huella: String
    private lateinit var certificados: CertificadoLan

    @Before
    fun arrancar() {
        val claves = object : AlmacenClaveCertificado {
            var c: CharArray? = null
            override fun leer() = c
            override fun guardar(clave: CharArray) { c = clave }
        }
        certificados = CertificadoLan(File(carpeta.root, "core.p12"), claves)
        huella = certificados.obtener().huella
        val casos = casosLanDe(e)
        servidor = ServidorLan(certificados)
        servidor.arrancar(puerto) { moduloLan(casos) }
    }

    @After
    fun parar() = servidor.detener()

    private fun cliente(h: String = huella) = ClienteLan("127.0.0.1", puerto, h)

    @Test
    fun `emparejar, entrar con PIN y preguntar quién soy`() = runTest {
        val inv = CrearInvitacion(e.emparejamientos, e.empleados, e.jornada, e.secretos, e.sesion, e.reloj)("Móvil", "emp-encargado")
        val c = cliente()
        val id = c.pedirEmparejamiento(inv.codigo, "Xiaomi")
        assertEquals("pendiente", c.estadoEmparejamiento(id, inv.codigo).estado)

        e.dispositivos.insertar(Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0), sha256("token-1"))
        val paco = e.personal.alta("Paco", "1234", "1234")
        assertEquals(listOf("Encargado", "Paco"), c.empleados("token-1").empleados.map { it.nombre })
        val s = c.abrirSesion("token-1", paco, "1234")
        assertEquals("Paco", c.yo("token-1", s.token).empleado)
        c.cerrarSesion("token-1", s.token)
        val err = runCatching { c.yo("token-1", s.token) }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.SESION, err.tipo)
        c.close()
    }

    @Test
    fun `con otra huella no se conecta`() = runTest {
        val err = runCatching { cliente("0".repeat(64)).empleados("token-1") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.CAJA_DISTINTA, err.tipo)
        assertEquals("La caja no es la del QR: no se conecta", err.message)
    }

    @Test
    fun `revocado y sin conexión`() = runTest {
        val revocado = runCatching { cliente().empleados("nadie") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.REVOCADO, revocado.tipo)
        assertEquals("Este móvil se ha dado de baja: hay que emparejarlo otra vez", revocado.message)
        servidor.detener()
        val caida = runCatching { cliente().empleados("token-1") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.SIN_CONEXION, caida.tipo)
        assertEquals("Sin conexión con la caja", caida.message)
    }

    @Test
    fun `una cuenta que la caja no tiene llega como no encontrada`() = runTest {
        e.dispositivos.insertar(Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0), sha256("token-1"))
        val paco = e.personal.alta("Paco", "1234", "1234")
        val c = cliente()
        val s = c.abrirSesion("token-1", paco, "1234")
        val err = runCatching { c.cuenta("token-1", s.token, "no-existe") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.NO_ENCONTRADO, err.tipo)
        c.close()
    }

    @Test
    fun `PIN malo llega con el texto del Core`() = runTest {
        e.dispositivos.insertar(Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0), sha256("token-1"))
        val paco = e.personal.alta("Paco", "1234", "1234")
        val err = runCatching { cliente().abrirSesion("token-1", paco, "9999") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.PIN, err.tipo)
        assertEquals("PIN incorrecto", err.message)
    }

    @Test
    fun `toString no deja ver token, PIN ni código`() {
        val textos = listOf(
            DatosCore("192.168.1.5", 8443, "a".repeat(64), "dev-1", "secreto-token").toString(),
            es.laterraza.tpv.data.lan.SesionDto("secreto-token", "e1", "Paco", 1L).toString(),
            es.laterraza.tpv.data.lan.EstadoEmparejamientoDto("aceptado", "dev-1", "secreto-token").toString(),
            es.laterraza.tpv.data.lan.PedirSesionDto("e1", "secreto-pin").toString(),
            es.laterraza.tpv.data.lan.PedirEmparejamientoDto("secreto-codigo", "Xiaomi").toString(),
        )
        textos.forEach { assertEquals(textos.toString(), false, it.contains("secreto")) }
    }

    @Test
    fun `un corte durante el handshake es sin conexión y no caja distinta`() = runTest {
        val tcp = ServerSocket(0)
        val hilo = Thread { runCatching { while (true) tcp.accept().close() } }.also { it.isDaemon = true; it.start() }
        try {
            val err = runCatching { ClienteLan("127.0.0.1", tcp.localPort, huella).empleados("token-1") }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.SIN_CONEXION, err.tipo)
        } finally {
            tcp.close()
            hilo.join(1_000)
        }
    }

    @Test
    fun `una respuesta que no encaja llega como ErrorComandera`() = runTest {
        val otro = ServerSocket(0).use { it.localPort }
        val raro = ServidorLan(certificados)
        raro.arrancar(otro) {
            routing { get("/lan/v1/employees") { call.respondText("{}", ContentType.Application.Json) } }
        }
        try {
            val err = runCatching { ClienteLan("127.0.0.1", otro, huella).empleados("token-1") }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.RECHAZO, err.tipo)
        } finally {
            raro.detener()
        }
    }

    /** Una caja cuyo canal hace lo que diga [canal]. */
    private fun cajaConCanal(canal: suspend (suspend (String) -> Unit) -> Unit): Pair<ServidorLan, Int> {
        val otro = ServerSocket(0).use { it.localPort }
        val caja = ServidorLan(certificados)
        caja.arrancar(otro) {
            routing {
                get("/lan/v1/eventos") {
                    call.respondBytesWriter(contentType = ContentType.Text.EventStream) {
                        canal { texto ->
                            writeStringUtf8(texto)
                            flush()
                        }
                    }
                }
            }
        }
        return caja to otro
    }

    @Test
    fun `el canal avisa con el primer latido, sin esperar a que acabe la respuesta`() = runTest {
        val (caja, otro) = cajaConCanal { escribir ->
            escribir(": latido\n\n")
            awaitCancellation()
        }
        try {
            val primero = ClienteLan("127.0.0.1", otro, huella).eventos("token-1", "ses").first()
            assertEquals(EventoLan("abierto"), primero)
        } finally {
            caja.detener()
        }
    }

    @Test
    fun `el canal trae los eventos, y el fin de la respuesta es un corte`() = runTest {
        val (caja, otro) = cajaConCanal { escribir ->
            escribir(": latido\n\n")
            escribir("data: {\"tipo\":\"cuenta\",\"id\":\"c1\"}\n\n")
            escribir(": latido\n\n")
            escribir("data: {\"tipo\":\"sala\"}\n\n")
        }
        try {
            val vistos = mutableListOf<EventoLan>()
            val err = runCatching { ClienteLan("127.0.0.1", otro, huella).eventos("token-1", "ses").collect { vistos += it } }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.SIN_CONEXION, err.tipo)
            assertEquals(listOf(EventoLan("abierto"), EventoLan("cuenta", "c1"), EventoLan("sala")), vistos)
        } finally {
            caja.detener()
        }
    }

    @Test
    fun `el canal de la caja real traduce un móvil revocado y una sesión caducada`() = runTest {
        val revocado = runCatching { cliente().eventos("nadie", "ses").first() }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.REVOCADO, revocado.tipo)

        e.dispositivos.insertar(Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0), sha256("token-1"))
        val sesion = runCatching { cliente().eventos("token-1", "no-es").first() }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.SESION, sesion.tipo)
    }

    @Test
    fun `con otra huella el canal tampoco se conecta, y sin caja es sin conexión`() = runTest {
        val distinta = runCatching { cliente("0".repeat(64)).eventos("token-1", "ses").first() }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.CAJA_DISTINTA, distinta.tipo)
        servidor.detener()
        val caida = runCatching { cliente().eventos("token-1", "ses").first() }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.SIN_CONEXION, caida.tipo)
    }

    /** Una caja con las rutas que diga [rutas]. */
    private fun cajaCon(rutas: io.ktor.server.routing.Routing.() -> Unit): Pair<ServidorLan, Int> {
        val otro = ServerSocket(0).use { it.localPort }
        val caja = ServidorLan(certificados)
        caja.arrancar(otro) { routing(rutas) }
        return caja to otro
    }

    /** Una caja real con [apk] y el móvil `token-1` emparejado. */
    private fun cajaConApk(apk: FuenteApkDePrueba): Pair<ServidorLan, Int> {
        runBlocking { e.dispositivos.insertar(Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0), sha256("token-1")) }
        val otro = ServerSocket(0).use { it.localPort }
        val caja = ServidorLan(certificados)
        val casos = casosLanDe(e, apk)
        caja.arrancar(otro) { moduloLan(casos) }
        return caja to otro
    }

    @Test
    fun `version devuelve lo que dice la caja`() = runTest {
        val esperada = VersionAppDto(2, "0.2.0", 1, 1024L, "ab".repeat(32))
        val (caja, otro) = cajaCon { get("/lan/v1/version") { call.respondText(JSON_LAN.encodeToString(VersionAppDto.serializer(), esperada), ContentType.Application.Json) } }
        try {
            assertEquals(esperada, ClienteLan("127.0.0.1", otro, huella).version())
        } finally {
            caja.detener()
        }
    }

    @Test
    fun `version de una caja antigua, con 404, es null`() = runTest {
        val (caja, otro) = cajaCon { }
        try {
            assertEquals(null, ClienteLan("127.0.0.1", otro, huella).version())
        } finally {
            caja.detener()
        }
    }

    @Test
    fun `descargarApk deja los bytes del archivo y avisa del progreso`() = runTest {
        val apk = FuenteApkDePrueba(100_000)
        val (caja, otro) = cajaConApk(apk)
        try {
            val salida = ByteArrayOutputStream()
            val avisos = mutableListOf<Long>()
            ClienteLan("127.0.0.1", otro, huella).descargarApk("token-1", salida) { avisos += it }
            assertTrue(apk.archivo().readBytes().contentEquals(salida.toByteArray()))
            assertEquals(100_000L, avisos.last())
            assertEquals(avisos.sorted(), avisos)
        } finally {
            caja.detener()
        }
    }

    @Test
    fun `una descarga de varios MB llega entera y con Content-Length`() = runTest {
        val tamano = 6 * 1024 * 1024
        val apk = FuenteApkDePrueba(tamano)
        val (caja, otro) = cajaConApk(apk)
        try {
            val salida = ByteArrayOutputStream()
            ClienteLan("127.0.0.1", otro, huella).descargarApk("token-1", salida) { }
            assertTrue(apk.archivo().readBytes().contentEquals(salida.toByteArray()))
            // Sin Content-Length la respuesta saldría por trozos y el móvil no podría comprobar el tamaño.
            val con = URL("https://127.0.0.1:$otro/lan/v1/app.apk").openConnection() as HttpsURLConnection
            try {
                con.sslSocketFactory = ConfianzaFijada(huella).contexto().socketFactory
                con.hostnameVerifier = HostnameVerifier { _, _ -> true }
                con.setRequestProperty("Authorization", "Bearer token-1")
                assertEquals(200, con.responseCode)
                assertEquals(tamano.toLong(), con.contentLengthLong)
                assertEquals(null, con.getHeaderField("Transfer-Encoding"))
                assertEquals(tamano, con.inputStream.use { it.readBytes().size })
            } finally {
                con.disconnect()
            }
        } finally {
            caja.detener()
        }
    }

    @Test
    fun `descargarApk con la caja ocupada lanza OCUPADA`() = runTest {
        val (caja, otro) = cajaCon {
            get("/lan/v1/app.apk") {
                val cuerpo = JSON_LAN.encodeToString(ErrorDto.serializer(), ErrorDto("ocupada", "La caja está ocupada"))
                call.respondText(cuerpo, ContentType.Application.Json, HttpStatusCode.ServiceUnavailable)
            }
        }
        try {
            val err = runCatching { ClienteLan("127.0.0.1", otro, huella).descargarApk("token-1", ByteArrayOutputStream()) { } }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.OCUPADA, err.tipo)
        } finally {
            caja.detener()
        }
    }

    @Test
    fun `descargarApk de un móvil revocado lanza REVOCADO`() = runTest {
        val err = runCatching { cliente().descargarApk("nadie", ByteArrayOutputStream()) { } }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.REVOCADO, err.tipo)
    }

    @Test
    fun `descargarApk con otra huella lanza CAJA_DISTINTA`() = runTest {
        val err = runCatching { cliente("0".repeat(64)).descargarApk("token-1", ByteArrayOutputStream()) { } }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.CAJA_DISTINTA, err.tipo)
    }

    @Test
    fun `con Netty real el sitio de una descarga se suelta al acabar el envío, no antes`() = runTest {
        val (caja, otro) = cajaConApk(FuenteApkDePrueba(48 * 1024 * 1024))
        val abiertas = mutableListOf<HttpsURLConnection>()
        try {
            // Dos móviles que piden el APK y no leen: el envío no acaba mientras sigan así.
            repeat(DESCARGAS_MAXIMAS) {
                val con = URL("https://127.0.0.1:$otro/lan/v1/app.apk").openConnection() as HttpsURLConnection
                con.sslSocketFactory = ConfianzaFijada(huella).contexto().socketFactory
                con.hostnameVerifier = HostnameVerifier { _, _ -> true }
                con.setRequestProperty("Authorization", "Bearer token-1")
                assertEquals(200, con.responseCode)
                abiertas += con
            }
            val err = runCatching { ClienteLan("127.0.0.1", otro, huella).descargarApk("token-1", ByteArrayOutputStream()) { } }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.OCUPADA, err.tipo)
            abiertas.forEach { it.disconnect() }
            abiertas.clear()
            // Al cortarse los dos envíos se sueltan los sitios.
            val salida = ByteArrayOutputStream()
            withContext(Dispatchers.IO) {
                withTimeout(10_000) {
                    while (runCatching { ClienteLan("127.0.0.1", otro, huella).descargarApk("token-1", salida) { } }.isFailure) {
                        salida.reset()
                        delay(50)
                    }
                }
            }
            assertEquals(48 * 1024 * 1024, salida.size())
        } finally {
            abiertas.forEach { it.disconnect() }
            caja.detener()
        }
    }

    @Test
    fun `cancelar el canal no espera al siguiente byte de la caja`() = runBlocking<Unit> {
        val (caja, otro) = cajaConCanal { escribir ->
            escribir(": latido\n\n")
            awaitCancellation()
        }
        try {
            val abierto = CompletableDeferred<Unit>()
            val lectura = launch(Dispatchers.IO) {
                ClienteLan("127.0.0.1", otro, huella).eventos("token-1", "ses").collect { abierto.complete(Unit) }
            }
            withTimeout(5_000) { abierto.await() }
            // Ya está parada en la lectura del socket: la caja no manda nada más.
            delay(300)
            lectura.cancel()
            assertTrue("sigue esperando al socket", withTimeoutOrNull(2_000) { lectura.join() } != null)
        } finally {
            caja.detener()
        }
    }
}
