package es.laterraza.tpv.data.fiscal.aeat

import es.laterraza.tpv.application.fiscal.FacturaEnAeat
import es.laterraza.tpv.application.fiscal.RespuestaConsulta
import es.laterraza.tpv.application.fiscal.ResultadoEnvio
import es.laterraza.tpv.data.fiscal.aeat.RespuestasAeat.linea
import es.laterraza.tpv.data.fiscal.aeat.RespuestasAeat.lote
import es.laterraza.tpv.data.fiscal.aeat.RespuestasAeat.registro
import es.laterraza.tpv.data.fiscal.aeat.RespuestasAeat.sobre
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import java.net.ServerSocket
import java.net.URL
import java.security.Provider
import java.security.Security
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource

/**
 * El cliente contra un servidor HTTPS local que exige certificado, con certificados inventados. Nunca sale a la red.
 *
 * Usa el TLS de Java. Las pruebas con Robolectric dejan instalado en el proceso un Conscrypt antiguo que, en Java 21,
 * no sabe comprobar certificados como servidor: se aparta mientras duran estas. El Conscrypt de Android de verdad se
 * prueba en el emulador (Tarea 10).
 */
class AeatSoapClientTest {

    @get:Rule
    val sinConscrypt = object : ExternalResource() {
        private var apartado: Pair<Int, Provider>? = null

        override fun before() {
            val puesto = Security.getProviders().indexOfFirst { it.name.contains("Conscrypt") }
            if (puesto < 0) return
            val proveedor = Security.getProviders()[puesto]
            Security.removeProvider(proveedor.name)
            apartado = puesto + 1 to proveedor
        }

        override fun after() {
            apartado?.let { (posicion, proveedor) -> Security.insertProviderAt(proveedor, posicion) }
        }
    }

    private val titular = Identidad.nueva("Titular sintetico")
    private val sede = Identidad.nueva("Sede sintetica", dns = "localhost")
    private val conCertificado = ProveedorCertificadoAeat { titular.material }

    private var servidor: ServidorAeatLocal? = null
    private val peticiones get() = servidor!!.peticiones

    /** [contestar] recibe la conexión con la petición ya leída. */
    private fun servir(identidad: Identidad = sede, contestar: (SSLSocket) -> Unit): URL =
        ServidorAeatLocal(titular, identidad, contestar).also { servidor = it }.url

    private fun cliente(
        url: URL,
        cert: ProveedorCertificadoAeat = conCertificado,
        confianza: X509Certificate = sede.cert,
        lecturaMs: Int = 5_000,
    ) = AeatSoapClient(url, cert, confiarEn(confianza), conexionMs = 2_000, lecturaMs = lecturaMs)

    private fun fallo(e: ErrorEnvioFiscal) = ResultadoEnvio.Fallo(e)

    @After
    fun cerrar() {
        servidor?.close()
    }

    private val buena = sobre(registro("Correcto", linea("T-000001", "Correcto")))

    @Test
    fun `envia el XML guardado byte a byte dentro de un sobre SOAP 1_1`() = runBlocking<Unit> {
        val xml = "<lr:Peticion xmlns:lr=\"urn:x\"><a>Ñandú &amp; más  </a></lr:Peticion>"
        val url = servir { it.responder(buena) }

        val r = cliente(url).registrar(lote("T-000001", requestXml = xml))

        assertTrue(r.toString(), r is ResultadoEnvio.Recibida)
        val (cabecera, cuerpo) = peticiones.single()
        val texto = cuerpo.toString(Charsets.UTF_8)
        assertTrue(cabecera, cabecera.startsWith("POST /wlpl/TIKE-CONT/ws/SistemaFacturacion/VerifactuSOAP HTTP/1.1"))
        assertTrue(cabecera, Regex("(?i)\r\nSOAPAction: \"\"\r\n").containsMatchIn(cabecera))
        assertTrue(cabecera, Regex("(?i)\r\nContent-Type: text/xml; ?charset=utf-8\r\n").containsMatchIn(cabecera))
        assertTrue(texto, texto.contains("<soapenv:Body>$xml</soapenv:Body>"))
        assertTrue(texto, texto.contains("\"http://schemas.xmlsoap.org/soap/envelope/\""))
    }

    @Test
    fun `sin certificado no abre ninguna conexion`() = runBlocking<Unit> {
        val url = servir { it.responder(buena) }
        assertEquals(fallo(ErrorEnvioFiscal.Configuracion), cliente(url, { null }).registrar(lote("T-000001")))
        assertTrue(peticiones.isEmpty())
    }

    @Test
    fun `un certificado de cliente que el servidor no acepta es un fallo de configuracion`() = runBlocking<Unit> {
        val otro = Identidad.nueva("Otro titular")
        val url = servir { it.responder(buena) }
        val r = cliente(url, { otro.material }).registrar(lote("T-000001"))
        assertEquals(fallo(ErrorEnvioFiscal.Configuracion), r)
        assertTrue(peticiones.isEmpty())
    }

    @Test
    fun `un servidor en el que no se confia no recibe nada`() = runBlocking<Unit> {
        val url = servir { it.responder(buena) }
        assertEquals(fallo(ErrorEnvioFiscal.Configuracion), cliente(url, confianza = titular.cert).registrar(lote("T-000001")))
        assertTrue(peticiones.isEmpty())
    }

    @Test
    fun `un servidor con el nombre cambiado no recibe nada`() = runBlocking<Unit> {
        val impostor = Identidad.nueva("Impostor", dns = "otra.sede.test")
        val url = servir(impostor) { it.responder(buena) }
        assertEquals(fallo(ErrorEnvioFiscal.Configuracion), cliente(url, confianza = impostor.cert).registrar(lote("T-000001")))
        assertTrue(peticiones.isEmpty())
    }

    @Test
    fun `el nombre del servidor se comprueba aunque otro haya relajado el ajuste comun de la app`() = runBlocking<Unit> {
        val comun = HttpsURLConnection.getDefaultHostnameVerifier()
        HttpsURLConnection.setDefaultHostnameVerifier { _, _ -> true }
        try {
            val impostor = Identidad.nueva("Impostor", dns = "otra.sede.test")
            val url = servir(impostor) { it.responder(buena) }
            assertEquals(fallo(ErrorEnvioFiscal.Configuracion), cliente(url, confianza = impostor.cert).registrar(lote("T-000001")))
            assertTrue(peticiones.isEmpty())
        } finally {
            HttpsURLConnection.setDefaultHostnameVerifier(comun)
        }
    }

    @Test
    fun `sin conexion es un fallo de red porque no salio nada`() = runBlocking<Unit> {
        val libre = ServerSocket(0).use { it.localPort }
        assertEquals(fallo(ErrorEnvioFiscal.Red), cliente(URL("https://localhost:$libre/")).registrar(lote("T-000001")))
    }

    @Test
    fun `si se envia y no contesta el resultado es indeterminado y no se repite solo`() = runBlocking<Unit> {
        val url = servir { Thread.sleep(1_500) }
        assertEquals(fallo(ErrorEnvioFiscal.Timeout), cliente(url, lecturaMs = 300).registrar(lote("T-000001")))
        assertEquals(1, peticiones.size)
    }

    @Test
    fun `si se envia y se corta el resultado es indeterminado y no se repite solo`() = runBlocking<Unit> {
        val url = servir { }
        assertEquals(fallo(ErrorEnvioFiscal.Timeout), cliente(url).registrar(lote("T-000001")))
        assertEquals(1, peticiones.size)
    }

    @Test
    fun `un SOAP Fault con HTTP 500 conserva su clase`() = runBlocking<Unit> {
        val xml = sobre(RespuestasAeat.fault("Client", "Codigo[4104].Error en la cabecera"))
        val url = servir { it.responder(xml, "500 Internal Server Error") }
        assertEquals(fallo(ErrorEnvioFiscal.SoapClient(4104)), cliente(url).registrar(lote("T-000001")))
    }

    @Test
    fun `los errores HTTP sin SOAP se clasifican por su codigo`() = runBlocking<Unit> {
        val casos = listOf(
            "503 Service Unavailable" to ErrorEnvioFiscal.SoapServer(),
            "403 Forbidden" to ErrorEnvioFiscal.Configuracion,
            "404 Not Found" to ErrorEnvioFiscal.SoapClient(),
        )
        var estado = ""
        val url = servir { it.responder("<html/>", estado) }
        for ((http, esperado) in casos) {
            estado = http
            assertEquals(http, fallo(esperado), cliente(url).registrar(lote("T-000001")))
        }
    }

    @Test
    fun `una redireccion no se sigue`() = runBlocking<Unit> {
        val url = servir { it.responder("", "302 Found", "Location: https://localhost:1/otra\r\n") }
        assertEquals(fallo(ErrorEnvioFiscal.Configuracion), cliente(url).registrar(lote("T-000001")))
        assertEquals(1, peticiones.size)
    }

    @Test
    fun `la consulta manda el criterio y lee el estado`() = runBlocking<Unit> {
        val url = servir { it.responder(sobre(RespuestasAeat.consulta(""))) }
        val r = cliente(url).consultar(
            DatosObligadoAeat("Obligado test", RespuestasAeat.NIF),
            FacturaEnAeat(RespuestasAeat.NIF, "T-000001", RespuestasAeat.FECHA),
        )
        assertEquals(ResultadoEnvio.Recibida(RespuestaConsulta(null, null)), r)
        assertTrue(peticiones.single().second.toString(Charsets.UTF_8).contains("ConsultaFactuSistemaFacturacion"))
    }

    @Test
    fun `el cliente de la app solo apunta al servicio de pruebas de la AEAT`() {
        assertEquals(
            "https://prewww1.aeat.es/wlpl/TIKE-CONT/ws/SistemaFacturacion/VerifactuSOAP",
            AeatSoapClient.pruebas(conCertificado).destino.toString(),
        )
    }
}
