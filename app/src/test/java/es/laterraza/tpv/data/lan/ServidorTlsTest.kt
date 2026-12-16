package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.personal.Dispositivo
import java.io.BufferedReader
import java.io.File
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ServidorTlsTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private class ClavesEnMemoria : AlmacenClaveCertificado {
        var clave: CharArray? = null
        override fun leer(): CharArray? = clave
        override fun guardar(clave: CharArray) { this.clave = clave }
    }

    private lateinit var claves: ClavesEnMemoria
    private lateinit var certificados: CertificadoLan
    private lateinit var servidor: ServidorLan
    private var puerto = 0

    @Before
    fun preparar() {
        claves = ClavesEnMemoria()
        certificados = CertificadoLan(File(carpeta.root, "core.p12"), claves)
        servidor = ServidorLan(certificados)
        // Entre soltar el puerto libre y usarlo se lo puede quedar otro proceso (las dos variantes se prueban a la vez).
        repeat(INTENTOS_DE_PUERTO) { intento ->
            puerto = ServerSocket(0).use { it.localPort }
            try {
                servidor.arrancar(puerto) { moduloLan(casosVacios()) }
                return
            } catch (e: java.net.BindException) {
                if (intento == INTENTOS_DE_PUERTO - 1) throw e
            }
        }
    }

    private fun casosVacios(): CasosLan {
        val e = Escenario()
        return casosLanDe(e)
    }

    @After
    fun parar() = servidor.detener()

    private fun pedir(huella: String): Pair<Int, String> {
        val conexion = URL("https://127.0.0.1:$puerto/lan/v1/ping").openConnection() as HttpsURLConnection
        conexion.sslSocketFactory = ConfianzaFijada(huella).contexto().socketFactory
        conexion.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
        return conexion.responseCode to conexion.inputStream.bufferedReader().readText()
    }

    @Test
    fun `con la huella del certificado responde por TLS`() {
        val (codigo, cuerpo) = pedir(certificados.obtener().huella)
        assertEquals(200, codigo)
        assertEquals("{\"ok\":true}", cuerpo)
    }

    @Test
    fun `el canal de eventos avisa al momento por TLS y un segundo canal cierra el primero`() {
        val e = Escenario()
        val casos = casosLanDe(e)
        val sesion = runBlocking {
            e.sesion.abrir()
            val paco = e.personal.alta("Paco", "1234", "1234")
            e.dispositivos.insertar(Dispositivo("dev-1", "xiaomi", paco, Ejemplos.T0), sha256("token-1"))
            casos.abrirSesion(casos.autenticar("token-1"), paco, "1234").token
        }
        val conCanal = ServidorLan(certificados)
        val puertoCanal = ServerSocket(0).use { it.localPort }
        conCanal.arrancar(puertoCanal) { moduloLan(casos, latidoMs = 200) }
        fun abrirCanal(): HttpsURLConnection {
            val c = URL("https://127.0.0.1:$puertoCanal/lan/v1/eventos").openConnection() as HttpsURLConnection
            c.sslSocketFactory = ConfianzaFijada(certificados.obtener().huella).contexto().socketFactory
            c.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
            c.readTimeout = 5_000
            c.setRequestProperty("Authorization", "Bearer token-1")
            c.setRequestProperty(CABECERA_SESION, sesion)
            assertEquals(200, c.responseCode)
            return c
        }
        /** La siguiente línea `data:`, sin latidos ni separadores; null si el canal se ha cerrado. */
        fun BufferedReader.siguienteDato(): String? = generateSequence { readLine() }.firstOrNull { it.startsWith("data: ") }
        try {
            // Si Netty retuviera lo escrito, estas lecturas agotarían el readTimeout.
            val primero = abrirCanal().inputStream.bufferedReader()
            assertEquals(": latido", primero.readLine())
            runBlocking {
                esperarFotos(e)
                e.abrirMesa(Ejemplos.I1.id, 2)
            }
            assertEquals("data: {\"tipo\":\"sala\"}", primero.siguienteDato())
            val segundo = abrirCanal()
            val lector = segundo.inputStream.bufferedReader()
            assertEquals(": latido", lector.readLine())
            assertNull(primero.siguienteDato())
            // El móvil se va sin avisar: en el siguiente latido la caja lo nota y deja de observar.
            segundo.disconnect()
            val limite = System.currentTimeMillis() + 5_000
            while (e.cuentas.cuentas.subscriptionCount.value != 0 && System.currentTimeMillis() < limite) Thread.sleep(20)
            assertEquals(0, e.cuentas.cuentas.subscriptionCount.value)
        } finally {
            conCanal.detener()
        }
    }

    /** Un fallo que no es de la API (la base, en el latido): acaba esa llamada, no el servidor, y no echa al camarero. */
    @Test
    fun `un fallo inesperado en el canal lo cierra sin decir sesion y la caja sigue atendiendo`() {
        val e = Escenario()
        val casos = casosLanDe(e)
        val sesion = runBlocking {
            e.sesion.abrir()
            val paco = e.personal.alta("Paco", "1234", "1234")
            e.dispositivos.insertar(Dispositivo("dev-1", "xiaomi", paco, Ejemplos.T0), sha256("token-1"))
            casos.abrirSesion(casos.autenticar("token-1"), paco, "1234").token
        }
        val conCanal = ServidorLan(certificados)
        val puertoCanal = ServerSocket(0).use { it.localPort }
        conCanal.arrancar(puertoCanal) { moduloLan(casos, latidoMs = 200) }
        fun pedirCon(ruta: String): HttpsURLConnection {
            val c = URL("https://127.0.0.1:$puertoCanal/lan/v1/$ruta").openConnection() as HttpsURLConnection
            c.sslSocketFactory = ConfianzaFijada(certificados.obtener().huella).contexto().socketFactory
            c.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
            c.readTimeout = 5_000
            c.setRequestProperty("Authorization", "Bearer token-1")
            c.setRequestProperty(CABECERA_SESION, sesion)
            assertEquals(200, c.responseCode)
            return c
        }
        try {
            val canal = pedirCon("eventos").inputStream.bufferedReader()
            assertEquals(": latido", canal.readLine())
            e.dispositivos.falloAlBuscar = IllegalStateException("La base ha fallado")
            val leido = mutableListOf<String>()
            // Termine en fin de datos o en corte, termina: agotar el readTimeout dejaría al móvil colgado.
            val fin = runCatching { generateSequence { canal.readLine() }.forEach { leido += it } }.exceptionOrNull()
            assertTrue("el canal debe cerrarse: $fin", fin !is SocketTimeoutException)
            assertTrue(leido.toString(), leido.none { it.startsWith("data:") })
            e.dispositivos.falloAlBuscar = null

            assertEquals(200, pedirCon("impresoras").responseCode)
            val otro = pedirCon("eventos").inputStream.bufferedReader()
            assertEquals(": latido", otro.readLine())
            runBlocking {
                esperarFotos(e)
                e.abrirMesa(Ejemplos.I1.id, 2)
            }
            assertEquals("el canal nuevo sigue avisando", "data: {\"tipo\":\"sala\"}", generateSequence { otro.readLine() }.firstOrNull { it.startsWith("data: ") })
        } finally {
            conCanal.detener()
        }
    }

    @Test(expected = SSLHandshakeException::class)
    fun `con otra huella no se conecta`() {
        pedir("0".repeat(64))
    }

    @Test
    fun `el certificado se guarda y se reutiliza`() {
        val primero = certificados.obtener().huella
        val otraVez = CertificadoLan(File(carpeta.root, "core.p12"), claves).obtener().huella
        assertEquals(primero, otraVez)
        assertEquals(64, primero.length)
        assertTrue(primero.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `sin la clave guardada se genera otro certificado`() {
        val primero = certificados.obtener().huella
        val otro = CertificadoLan(File(carpeta.root, "core.p12"), ClavesEnMemoria()).obtener().huella
        assertTrue(primero != otro)
    }

    @Test
    fun `un fallo al arrancar no deja estado y se puede reintentar`() {
        val ocupado = ServidorLan(certificados)
        try {
            ocupado.arrancar(puerto) { moduloLan(casosVacios()) } // El puerto ya lo tiene el servidor de @Before.
            org.junit.Assert.fail("Debía fallar: el puerto está ocupado")
        } catch (e: Throwable) {
            if (e is AssertionError) throw e
        }
        servidor.detener()
        // La misma instancia que falló sirve para arrancar de nuevo, ahora con el puerto libre.
        ocupado.arrancar(puerto) { moduloLan(casosVacios()) }
        try {
            assertEquals(200, pedir(certificados.obtener().huella).first)
        } finally {
            ocupado.detener()
        }
        val otro = ServidorLan(certificados)
        val otroPuerto = ServerSocket(0).use { it.localPort }
        otro.arrancar(otroPuerto) { moduloLan(casosVacios()) }
        otro.detener()
    }

    private companion object {
        const val INTENTOS_DE_PUERTO = 5
    }
}
