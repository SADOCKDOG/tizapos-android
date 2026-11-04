package es.laterraza.tpv.data.lan.cliente

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.data.lan.AlmacenClaveCertificado
import es.laterraza.tpv.data.lan.CABECERA_SESION
import es.laterraza.tpv.data.lan.CertificadoLan
import es.laterraza.tpv.data.lan.ServidorLan
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.uri
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ServicioComanderaLanTest {

    /** Lo que ha recibido la caja de [conCaja]: ruta y cabeceras de cada petición. */
    private val peticiones = CopyOnWriteArrayList<Pair<String, List<Pair<String, String>>>>()

    private var descifrando = 0
    private var fallaElKeystore = false

    private val cifrador = object : Cifrador {
        override fun cifrar(datos: ByteArray) = datos
        override fun descifrar(datos: ByteArray): ByteArray {
            descifrando++
            if (fallaElKeystore) throw IllegalStateException("Keystore")
            return datos
        }
    }

    private val prefs = ApplicationProvider.getApplicationContext<Application>()
        .getSharedPreferences(AlmacenComandera.PREFERENCIAS, Context.MODE_PRIVATE)
    private val almacen = AlmacenComandera(prefs, cifrador)
    private val servicio = ServicioComanderaLan(almacen)

    private fun emparejar() = almacen.guardar(DatosCore("192.168.1.10", 8443, "AB".repeat(32), "dev-1", "tok-secreto"))

    @Test
    fun `un fallo al descifrar no es una revocación y no borra el emparejamiento`() = runTest {
        emparejar()
        fallaElKeystore = true
        try {
            servicio.empleados()
            fail()
        } catch (x: ErrorComandera) {
            assertEquals(TipoErrorComandera.SIN_CONEXION, x.tipo)
            assertEquals("No se pudo leer el emparejamiento: inténtalo de nuevo", x.message)
        }
        assertTrue("sigue emparejada", servicio.emparejada())
        assertTrue("las preferencias siguen ahí", almacen.hayEmparejamiento())
        fallaElKeystore = false
        assertEquals("dev-1", servicio.dispositivoId())
    }

    @Test
    fun `sin nada guardado sí es una revocación`() = runTest {
        try {
            servicio.empleados()
            fail()
        } catch (x: ErrorComandera) {
            assertEquals(TipoErrorComandera.REVOCADO, x.tipo)
        }
    }

    @Test
    fun `lo leído se guarda en memoria y olvidar lo limpia`() {
        emparejar()
        assertEquals("dev-1", servicio.dispositivoId())
        assertEquals("dev-1", servicio.dispositivoId())
        assertEquals(1, descifrando)
        servicio.olvidar()
        assertEquals(null, servicio.dispositivoId())
        assertEquals(false, servicio.emparejada())
    }

    @Test(expected = IllegalStateException::class)
    fun `el almacén lanza si hay datos y no se pueden descifrar`() {
        emparejar()
        fallaElKeystore = true
        almacen.leer()
    }

    @Test
    fun `cambiarDireccion guarda host y puerto y conserva token, huella e id`() = runTest {
        emparejar()
        servicio.cambiarDireccion("192.168.1.20", 9000)
        assertEquals(DatosCore("192.168.1.20", 9000, "AB".repeat(32), "dev-1", "tok-secreto"), almacen.leer())
    }

    @Test
    fun `tras cambiarDireccion lo que hay en memoria es la dirección nueva`() = runTest {
        emparejar()
        assertEquals("192.168.1.10" to 8443, servicio.direccionGuardada())
        servicio.cambiarDireccion("192.168.1.20", 9000)
        assertEquals("192.168.1.20" to 9000, servicio.direccionGuardada())
        assertEquals("AB".repeat(32), servicio.huellaGuardada())
    }

    @Test
    fun `una petición con la dirección de antes no vuelve a ella ni cierra el cliente nuevo`() = runTest {
        emparejar()
        val antes = almacen.leer()!!
        servicio.cambiarDireccion("192.168.1.20", 9000)
        val cliente = servicio.clienteDe(almacen.leer()!!)
        assertSame(cliente, servicio.clienteDe(antes))
    }

    @Test
    fun `cambiarDireccion tras olvidar no resucita el emparejamiento`() = runTest {
        emparejar()
        servicio.olvidar()
        try {
            servicio.cambiarDireccion("192.168.1.20", 9000)
            fail()
        } catch (x: ErrorComandera) {
            assertEquals(TipoErrorComandera.REVOCADO, x.tipo)
        }
        assertFalse(almacen.hayEmparejamiento())
    }

    @Test
    fun `huella y dirección guardadas son null sin emparejar o si no se pueden leer`() {
        assertNull(servicio.huellaGuardada())
        assertNull(servicio.direccionGuardada())
        emparejar()
        fallaElKeystore = true
        assertNull(servicio.huellaGuardada())
        assertNull(servicio.direccionGuardada())
        fallaElKeystore = false
        assertEquals("AB".repeat(32), servicio.huellaGuardada())
    }

    /** Una caja de verdad, con su certificado, que solo responde a /ping. El bloque recibe su huella. */
    private fun conCaja(puerto: Int, bloque: suspend (String) -> Unit) {
        val carpeta = createTempDirectory("caja").toFile()
        val claves = object : AlmacenClaveCertificado {
            var c: CharArray? = null
            override fun leer() = c
            override fun guardar(clave: CharArray) { c = clave }
        }
        val certificados = CertificadoLan(File(carpeta, "core.p12"), claves)
        val caja = ServidorLan(certificados)
        caja.arrancar(puerto) {
            intercept(ApplicationCallPipeline.Setup) {
                peticiones += call.request.uri to call.request.headers.entries().flatMap { (nombre, valores) -> valores.map { nombre to it } }
            }
            routing { get("/lan/v1/ping") { call.respondText("{}", ContentType.Application.Json) } }
        }
        try {
            runBlocking { bloque(certificados.obtener().huella) }
        } finally {
            caja.detener()
            carpeta.deleteRecursively()
        }
    }

    private fun puertoLibre() = ServerSocket(0).use { it.localPort }

    @Test
    fun `probarDireccion acepta la caja con la huella fijada`() {
        val puerto = puertoLibre()
        conCaja(puerto) { huella ->
            almacen.guardar(DatosCore("192.168.1.10", 8443, huella, "dev-1", "tok-secreto"))
            assertTrue(servicio.probarDireccion("127.0.0.1", puerto))
        }
    }

    @Test
    fun `probarDireccion rechaza sin lanzar a quien no pasa la fijación`() {
        val puerto = puertoLibre()
        conCaja(puerto) {
            emparejar()
            assertFalse(servicio.probarDireccion("127.0.0.1", puerto))
        }
        assertEquals("no toca lo guardado", "192.168.1.10", almacen.leer()?.host)
    }

    /** Quien anuncia la caja puede ser cualquiera: hasta pasar la prueba no se le da nada del móvil. */
    @Test
    fun `probarDireccion solo pide el ping y no manda credenciales`() {
        val puerto = puertoLibre()
        conCaja(puerto) { huella ->
            almacen.guardar(DatosCore("192.168.1.10", 8443, huella, "dev-1", "tok-secreto"))
            assertTrue(servicio.probarDireccion("127.0.0.1", puerto))
        }
        val (ruta, cabeceras) = peticiones.single()
        assertEquals("/lan/v1/ping", ruta)
        val nombres = cabeceras.map { it.first.lowercase() }
        assertFalse(nombres.toString(), HttpHeaders.Authorization.lowercase() in nombres)
        assertFalse(nombres.toString(), CABECERA_SESION.lowercase() in nombres)
        assertFalse("ni el token ni el id del móvil, en ninguna cabecera", cabeceras.any { "tok-secreto" in it.second || "dev-1" in it.second })
    }

    @Test
    fun `probarDireccion dice no si no hay nadie o si no hay emparejamiento`() = runBlocking {
        val puerto = puertoLibre()
        assertFalse("sin emparejar", servicio.probarDireccion("127.0.0.1", puerto))
        emparejar()
        assertFalse("sin nadie", servicio.probarDireccion("127.0.0.1", puerto))
    }

    @Test
    fun `cancelar una prueba colgada es inmediato`() = runBlocking {
        emparejar()
        // Acepta la conexión y no contesta: ni la búsqueda ni la pantalla deben esperar a los 10 s del socket.
        ServerSocket(0).use { mudo ->
            val trabajo = launch(Dispatchers.IO) { servicio.probarDireccion("127.0.0.1", mudo.localPort) }
            delay(500)
            trabajo.cancel()
            withTimeout(2_000) { trabajo.join() }
        }
    }
}
