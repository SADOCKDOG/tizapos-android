package es.laterraza.tpv.data.lan

import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Solo acepta el certificado cuya huella llegó en el QR (spec §7.2). No se fía de
 * ninguna autoridad: el Core usa un certificado propio en una IP de la red local.
 */
class ConfianzaFijada(huella: String) : X509TrustManager {

    private val esperada = huella.lowercase().toByteArray()

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        val cert = chain.firstOrNull() ?: throw CertificateException("Sin certificado")
        if (!MessageDigest.isEqual(huellaSha256(cert).toByteArray(), esperada)) throw CertificateException("La caja no es la del QR")
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
        throw CertificateException("No se aceptan certificados de cliente")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    fun contexto(): SSLContext = SSLContext.getInstance("TLS").apply { init(null, arrayOf(this@ConfianzaFijada), SecureRandom()) }
}
