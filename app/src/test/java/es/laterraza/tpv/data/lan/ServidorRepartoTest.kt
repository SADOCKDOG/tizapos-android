package es.laterraza.tpv.data.lan

import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ServidorRepartoTest {

    private val abiertos = mutableListOf<ServidorReparto>()

    @After
    fun cerrar() = abiertos.forEach { it.cerrar() }

    private fun puertoLibre(): Int = ServerSocket(0).use { it.localPort }

    private fun servidor(apk: FuenteApk, puerto: Int) = ServidorReparto(apk, puerto).also { abiertos += it }

    private fun pedir(puerto: Int, ruta: String, metodo: String = "GET"): HttpURLConnection =
        (URL("http://127.0.0.1:$puerto$ruta").openConnection() as HttpURLConnection).apply {
            requestMethod = metodo
            connectTimeout = 5_000
            readTimeout = 20_000
            if (metodo == "POST") doOutput = true
        }

    @Test
    fun `sirve el APK como descarga`() {
        val apk = FuenteApkDePrueba(tamano = 6 * 1024 * 1024)
        val puerto = puertoLibre()
        servidor(apk, puerto).abrir()
        val c = pedir(puerto, "/laterraza.apk")
        assertEquals(200, c.responseCode)
        assertEquals("application/vnd.android.package-archive", c.contentType)
        assertEquals("attachment; filename=laterraza.apk", c.getHeaderField("Content-Disposition"))
        assertEquals(apk.archivo().length(), c.getHeaderField("Content-Length").toLong())
        // El cuerpo llega completo con el motor real: con el Content-Length que calcula LocalFileContent.
        val recibido = c.inputStream.use { it.readBytes() }
        assertArrayEquals(apk.archivo().readBytes(), recibido)
    }

    @Test
    fun `cualquier otra ruta da 404`() {
        val puerto = puertoLibre()
        servidor(FuenteApkDePrueba(), puerto).abrir()
        for (ruta in listOf("/", "/lan/v1/version", "/lan/v1/ping", "/laterraza.apk/otra")) {
            assertEquals(ruta, 404, pedir(puerto, ruta).responseCode)
        }
    }

    @Test
    fun `solo GET`() {
        val puerto = puertoLibre()
        servidor(FuenteApkDePrueba(), puerto).abrir()
        val c = pedir(puerto, "/laterraza.apk", "POST")
        c.outputStream.use { it.write(1) }
        assertNotEquals(200, c.responseCode)
    }

    @Test
    fun `al cerrar deja de responder`() {
        val puerto = puertoLibre()
        val s = servidor(FuenteApkDePrueba(), puerto)
        s.abrir()
        assertEquals(200, pedir(puerto, "/laterraza.apk").also { it.inputStream.close() }.responseCode)
        s.cerrar()
        try {
            pedir(puerto, "/laterraza.apk").responseCode
            fail("Debería rechazar la conexión")
        } catch (e: ConnectException) {
            // esperado
        }
    }

    @Test
    fun `con el puerto ocupado abrir lanza`() {
        val ocupado = ServerSocket(0)
        val puerto = ocupado.localPort
        val s = servidor(FuenteApkDePrueba(), puerto)
        try {
            s.abrir()
            fail("Debería lanzar con el puerto ocupado")
        } catch (e: Exception) {
            // esperado
        } finally {
            ocupado.close()
        }
        s.abrir()
        assertEquals(200, pedir(puerto, "/laterraza.apk").also { it.inputStream.close() }.responseCode)
    }

    @Test
    fun `abrir dos veces no abre otro servidor`() {
        val puerto = puertoLibre()
        val s = servidor(FuenteApkDePrueba(), puerto)
        s.abrir()
        s.abrir()
        assertTrue(pedir(puerto, "/laterraza.apk").also { it.inputStream.close() }.responseCode == 200)
    }
}
