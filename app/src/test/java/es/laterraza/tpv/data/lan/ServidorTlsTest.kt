package es.laterraza.tpv.data.lan

import java.io.File
import java.net.ServerSocket
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import org.junit.After
import org.junit.Assert.assertEquals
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
    private val puerto = ServerSocket(0).use { it.localPort }

    @Before
    fun preparar() {
        claves = ClavesEnMemoria()
        certificados = CertificadoLan(File(carpeta.root, "core.p12"), claves)
        servidor = ServidorLan(certificados)
        servidor.arrancar(puerto) { moduloPing() }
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
            ocupado.arrancar(puerto) { moduloPing() } // El puerto ya lo tiene el servidor de @Before.
            org.junit.Assert.fail("Debía fallar: el puerto está ocupado")
        } catch (e: Throwable) {
            if (e is AssertionError) throw e
        }
        servidor.detener()
        // La misma instancia que falló sirve para arrancar de nuevo, ahora con el puerto libre.
        ocupado.arrancar(puerto) { moduloPing() }
        try {
            assertEquals(200, pedir(certificados.obtener().huella).first)
        } finally {
            ocupado.detener()
        }
        val otro = ServidorLan(certificados)
        val otroPuerto = ServerSocket(0).use { it.localPort }
        otro.arrancar(otroPuerto) { moduloPing() }
        otro.detener()
    }
}
