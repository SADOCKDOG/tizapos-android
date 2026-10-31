package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.lan.huellaSha256
import java.io.IOException
import java.net.InetSocketAddress
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Conecta por TLS **sin fijar** nada solo para leer el certificado que presenta esa dirección
 * (spec de la entrega 2, §7.2). No se envía ningún dato: el camarero compara la huella corta
 * con la de la tablet y solo entonces se empareja, ya con la huella fijada.
 */
suspend fun leerHuella(host: String, puerto: Int): String = withContext(Dispatchers.IO) {
    var vista: X509Certificate? = null
    val anotar = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            vista = chain.firstOrNull()
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    try {
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(anotar), null) }
        (ctx.socketFactory.createSocket() as SSLSocket).use { s ->
            s.soTimeout = 5_000
            s.connect(InetSocketAddress(host, puerto), 5_000)
            s.startHandshake()
        }
    } catch (e: IOException) {
        throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "No hay ninguna caja en esa dirección")
    }
    val cert = vista ?: throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "No hay ninguna caja en esa dirección")
    huellaSha256(cert)
}
