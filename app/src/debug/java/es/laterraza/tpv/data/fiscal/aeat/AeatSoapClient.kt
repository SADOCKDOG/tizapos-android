package es.laterraza.tpv.data.fiscal.aeat

import es.laterraza.tpv.application.fiscal.AeatPort
import es.laterraza.tpv.application.fiscal.FacturaEnAeat
import es.laterraza.tpv.application.fiscal.LoteFiscal
import es.laterraza.tpv.application.fiscal.RespuestaConsulta
import es.laterraza.tpv.application.fiscal.RespuestaRemision
import es.laterraza.tpv.application.fiscal.ResultadoEnvio
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.security.Principal
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLProtocolException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedKeyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** Una respuesta con 1.000 líneas no llega a 4 MB: más es que no es una respuesta. */
private const val RESPUESTA_MAXIMA = 16 * 1024 * 1024

/**
 * El servicio web VERI*FACTU (SOAP 1.1, document/literal) del entorno de **pruebas** de la AEAT. Solo está en la app
 * de pruebas: la release no lleva esta clase ni esta dirección.
 *
 * La conexión se identifica con el certificado de [certificado] y comprueba el del servidor y su nombre como cualquier
 * HTTPS. [confianza] solo la cambian las pruebas, para su servidor local. Los tiempos juntos no llegan a la reserva
 * del lote (5 minutos). No apunta en ningún sitio lo que envía ni lo que recibe.
 */
class AeatSoapClient internal constructor(
    internal val destino: URL,
    private val certificado: ProveedorCertificadoAeat,
    private val confianza: Array<TrustManager>? = null,
    private val conexionMs: Int = 10_000,
    private val lecturaMs: Int = 60_000,
) : AeatPort {

    init {
        require(destino.protocol == "https") { "La AEAT solo se llama por HTTPS." }
    }

    override suspend fun registrar(lote: LoteFiscal): ResultadoEnvio<RespuestaRemision> {
        val peticion = requireNotNull(lote.requestXml) { "La petición se guarda antes de enviarla." }
        return enviar(peticion) { AeatResponseParser.registro(it, lote) }
    }

    override suspend fun consultar(obligado: DatosObligadoAeat, factura: FacturaEnAeat): ResultadoEnvio<RespuestaConsulta> {
        val criterio = AeatXmlBuilder.CriterioConsultaAeat(factura.idEmisor, factura.numSerie, factura.fechaExpedicion)
        return enviar(AeatXmlBuilder.construirSolicitudConsulta(obligado, listOf(criterio))) {
            AeatResponseParser.consulta(it, factura)
        }
    }

    private suspend fun <T> enviar(xml: String, leer: (String) -> ResultadoEnvio<T>): ResultadoEnvio<T> =
        runInterruptible(Dispatchers.IO) {
            val material = certificado.obtenerMaterialTls()
                ?: return@runInterruptible ResultadoEnvio.Fallo(ErrorEnvioFiscal.Configuracion)
            llamar(xml, material, leer)
        }

    private fun <T> llamar(xml: String, material: MaterialCertificadoAeat, leer: (String) -> ResultadoEnvio<T>): ResultadoEnvio<T> {
        val cuerpo = (SOBRE_INICIO + xml + SOBRE_FIN).toByteArray(Charsets.UTF_8)
        val con = destino.openConnection() as HttpsURLConnection
        // Desde que empieza a salir la petición, un corte deja en duda si la AEAT la tiene.
        var enviando = false
        return try {
            con.sslSocketFactory = ConNombreComprobado(
                SSLContext.getInstance("TLS").apply { init(arrayOf(ClaveUnica(material)), confianza, null) }.socketFactory,
            )
            con.connectTimeout = conexionMs
            con.readTimeout = lecturaMs
            con.instanceFollowRedirects = false
            con.useCaches = false
            con.requestMethod = "POST"
            con.doOutput = true
            // Con el tamaño fijado, HttpURLConnection tampoco repite el POST por su cuenta si se corta.
            con.setFixedLengthStreamingMode(cuerpo.size)
            con.setRequestProperty("Content-Type", "text/xml; charset=utf-8")
            con.setRequestProperty("SOAPAction", "\"\"")
            con.setRequestProperty("Connection", "close")
            con.connect()
            enviando = true
            con.outputStream.use { it.write(cuerpo) }
            val estado = con.responseCode
            val texto = (if (estado >= 400) con.errorStream else con.inputStream)?.use(::leerTexto).orEmpty()
            if (estado == 200) leer(texto) else ResultadoEnvio.Fallo(AeatResponseParser.fault(texto) ?: porEstadoHttp(estado))
        } catch (e: SSLHandshakeException) {
            // Un certificado que no vale (el nuestro o el suyo) corta antes de que la AEAT atienda nada.
            ResultadoEnvio.Fallo(ErrorEnvioFiscal.Configuracion)
        } catch (e: SSLPeerUnverifiedException) {
            ResultadoEnvio.Fallo(ErrorEnvioFiscal.Configuracion)
        } catch (e: IOException) {
            ResultadoEnvio.Fallo(
                when {
                    e.avisaElServidor() -> ErrorEnvioFiscal.Configuracion
                    enviando -> ErrorEnvioFiscal.Timeout
                    e is SSLException -> ErrorEnvioFiscal.Configuracion
                    else -> ErrorEnvioFiscal.Red
                },
            )
        } finally {
            con.disconnect()
        }
    }

    /**
     * Con TLS 1.3 el servidor rechaza nuestro certificado cuando para Android el saludo ya ha acabado: llega al leer, como
     * un aviso TLS (`..._ALERT_CERTIFICATE_UNKNOWN`). No es un corte: la petición no se ha atendido.
     */
    private fun IOException.avisaElServidor() = this is SSLProtocolException && message.orEmpty().contains("_ALERT_")

    /** Sin SOAP no hay código de la AEAT: manda el HTTP. Sin un certificado que valga contesta 403 o redirige. */
    private fun porEstadoHttp(estado: Int): ErrorEnvioFiscal = when {
        estado in 300..399 || estado == 401 || estado == 403 -> ErrorEnvioFiscal.Configuracion
        estado in 400..499 -> ErrorEnvioFiscal.SoapClient()
        estado >= 500 -> ErrorEnvioFiscal.SoapServer()
        else -> ErrorEnvioFiscal.RespuestaInvalida
    }

    private fun leerTexto(entrada: InputStream): String {
        val salida = ByteArrayOutputStream()
        val bloque = ByteArray(16 * 1024)
        while (true) {
            val n = entrada.read(bloque)
            if (n < 0) return salida.toString(Charsets.UTF_8.name())
            salida.write(bloque, 0, n)
            if (salida.size() > RESPUESTA_MAXIMA) throw IOException("Respuesta demasiado grande")
        }
    }

    /**
     * Comprueba en el propio saludo TLS que el certificado es del servidor al que se llama, antes de enseñarle el
     * nuestro. El verificador de nombres de `HttpsURLConnection` es común a toda la app: no se depende de él.
     */
    private class ConNombreComprobado(private val fabrica: SSLSocketFactory) : SSLSocketFactory() {
        private fun Socket.comprobado(): Socket = apply {
            this as SSLSocket
            sslParameters = sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
        }

        override fun getDefaultCipherSuites(): Array<String> = fabrica.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = fabrica.supportedCipherSuites
        override fun createSocket() = fabrica.createSocket().comprobado()
        override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean) =
            fabrica.createSocket(s, host, port, autoClose).comprobado()
        override fun createSocket(host: String, port: Int) = fabrica.createSocket(host, port).comprobado()
        override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int) =
            fabrica.createSocket(host, port, local, localPort).comprobado()
        override fun createSocket(host: InetAddress, port: Int) = fabrica.createSocket(host, port).comprobado()
        override fun createSocket(host: InetAddress, port: Int, local: InetAddress, localPort: Int) =
            fabrica.createSocket(host, port, local, localPort).comprobado()
    }

    /**
     * Ofrece siempre el certificado elegido. No pasa por un KeyStore porque la clave del almacén de Android no se puede
     * copiar: solo se puede firmar con ella.
     */
    private class ClaveUnica(private val material: MaterialCertificadoAeat) : X509ExtendedKeyManager() {
        override fun chooseClientAlias(tipos: Array<out String>?, emisores: Array<out Principal>?, s: Socket?) = ALIAS
        override fun chooseEngineClientAlias(tipos: Array<out String>?, emisores: Array<out Principal>?, e: SSLEngine?) = ALIAS
        override fun getClientAliases(tipo: String?, emisores: Array<out Principal>?) = arrayOf(ALIAS)
        override fun getCertificateChain(alias: String?) = material.cadena.toTypedArray()
        override fun getPrivateKey(alias: String?) = material.clavePrivada
        override fun getServerAliases(tipo: String?, emisores: Array<out Principal>?): Array<String>? = null
        override fun chooseServerAlias(tipo: String?, emisores: Array<out Principal>?, s: Socket?): String? = null
    }

    companion object {
        private const val ALIAS = "aeat"
        private const val SOBRE_INICIO =
            "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\"><soapenv:Header/><soapenv:Body>"
        private const val SOBRE_FIN = "</soapenv:Body></soapenv:Envelope>"

        /** `SistemaVerifactuPruebas` del WSDL versionado. Es la única dirección de la AEAT a la que se envía algo. */
        private const val SERVICIO_DE_PRUEBAS = "https://prewww1.aeat.es/wlpl/TIKE-CONT/ws/SistemaFacturacion/VerifactuSOAP"

        fun pruebas(certificado: ProveedorCertificadoAeat) = AeatSoapClient(URL(SERVICIO_DE_PRUEBAS), certificado)
    }
}
