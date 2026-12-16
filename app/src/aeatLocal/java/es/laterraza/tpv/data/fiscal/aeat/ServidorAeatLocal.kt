package es.laterraza.tpv.data.fiscal.aeat

import java.math.BigInteger
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/** Una clave con su certificado, inventados para la prueba. */
internal class Identidad(val par: KeyPair, val cert: X509Certificate) {
    val material get() = MaterialCertificadoAeat(par.private, listOf(cert))

    companion object {
        fun nueva(nombre: String, dns: String? = null): Identidad {
            val par = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            val x500 = X500Name("CN=$nombre")
            val ahora = System.currentTimeMillis()
            val b = JcaX509v3CertificateBuilder(
                x500, BigInteger.valueOf(ahora), Date(ahora - 60_000), Date(ahora + 3_600_000), x500, par.public,
            )
            if (dns != null) {
                b.addExtension(Extension.subjectAlternativeName, false, GeneralNames(GeneralName(GeneralName.dNSName, dns)))
            }
            val firmante = JcaContentSignerBuilder("SHA256withECDSA").build(par.private)
            return Identidad(par, JcaX509CertificateConverter().getCertificate(b.build(firmante)))
        }
    }
}

internal fun confiarEn(cert: X509Certificate): Array<TrustManager> {
    val ks = KeyStore.getInstance("PKCS12").apply { load(null, null); setCertificateEntry("ca", cert) }
    return TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }.trustManagers
}

/**
 * Un servidor HTTPS en la propia máquina que hace de AEAT: exige el certificado de [titular] y apunta lo que recibe. Lo
 * usan las pruebas del PC y las de Android. Nada sale a la red.
 */
internal class ServidorAeatLocal(titular: Identidad, sede: Identidad, contestar: (SSLSocket) -> Unit) : AutoCloseable {
    private val socket = ServerSocket(0)

    /** Cabecera y cuerpo de cada petición recibida entera. */
    val peticiones = CopyOnWriteArrayList<Pair<String, ByteArray>>()

    init {
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry("s", sede.par.private, CharArray(0), arrayOf(sede.cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks, CharArray(0)) }
        val ssl = SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, confiarEn(titular.cert), null) }
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                runCatching {
                    socket.accept().use { crudo ->
                        // Sin cerrar el socket de debajo con el de TLS: antes hay que despedirse bien.
                        val c = ssl.socketFactory.createSocket(crudo, null, crudo.port, false) as SSLSocket
                        c.useClientMode = false
                        c.needClientAuth = true
                        runCatching {
                            peticiones += leerPeticion(c)
                            contestar(c)
                        }
                        runCatching { c.close() }
                        despedir(crudo)
                    }
                }
            }
        }
    }

    /**
     * Espera a que el cliente lea lo último (la respuesta o el aviso de que su certificado no vale) antes de cerrar.
     * Cerrar con datos suyos sin leer manda un RST, y con él Windows tira lo que el cliente aún no había leído.
     */
    private fun despedir(crudo: Socket) {
        runCatching {
            crudo.shutdownOutput()
            crudo.soTimeout = 500
            val entrada = crudo.getInputStream()
            val bloque = ByteArray(4096)
            while (entrada.read(bloque) >= 0) Unit
        }
    }

    val url get() = URL("https://localhost:${socket.localPort}/wlpl/TIKE-CONT/ws/SistemaFacturacion/VerifactuSOAP")

    override fun close() = socket.close()

    private fun leerPeticion(c: SSLSocket): Pair<String, ByteArray> {
        val entrada = c.inputStream
        val cabecera = StringBuilder()
        while (!cabecera.endsWith("\r\n\r\n")) cabecera.append(entrada.read().also { check(it >= 0) }.toChar())
        val largo = Regex("(?i)content-length: (\\d+)").find(cabecera)!!.groupValues[1].toInt()
        val cuerpo = ByteArray(largo)
        var leidos = 0
        while (leidos < largo) leidos += entrada.read(cuerpo, leidos, largo - leidos).also { check(it > 0) }
        return cabecera.toString() to cuerpo
    }
}

internal fun SSLSocket.responder(xml: String, estado: String = "200 OK", extra: String = "") {
    val cuerpo = xml.toByteArray()
    outputStream.write(
        "HTTP/1.1 $estado\r\nContent-Type: text/xml;charset=UTF-8\r\nContent-Length: ${cuerpo.size}\r\n$extra\r\n".toByteArray(),
    )
    outputStream.write(cuerpo)
    outputStream.flush()
}
