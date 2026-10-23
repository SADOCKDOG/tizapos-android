package es.laterraza.tpv.data.lan

import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/** Dónde se guarda la contraseña del almacén del certificado (en Android, cifrada con el Keystore). */
interface AlmacenClaveCertificado {
    fun leer(): CharArray?
    fun guardar(clave: CharArray)
}

/** El certificado del Core listo para el servidor, con la huella que viaja en el QR. */
class CertificadoCore(val almacen: KeyStore, val clave: CharArray, val huella: String) {
    companion object {
        const val ALIAS = "core"
    }
}

/** SHA-256 del certificado en DER, en hexadecimal minúscula: 64 caracteres. */
fun huellaSha256(cert: X509Certificate): String =
    MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }

private const val VALIDEZ_MS = 20L * 365 * 24 * 60 * 60 * 1000

/**
 * El certificado propio del Core (spec §6.2): clave EC P-256 y autofirmado, válido
 * 20 años, en un PKCS12 en la carpeta privada de la app. Si falta el fichero o su
 * contraseña, o no se puede abrir, se genera otro: las comanderas tendrán que
 * emparejarse de nuevo.
 */
class CertificadoLan(private val fichero: File, private val claves: AlmacenClaveCertificado) {

    private var cargado: CertificadoCore? = null

    @Synchronized
    fun obtener(): CertificadoCore {
        cargado?.let { return it }
        val existente = claves.leer()?.let { clave -> runCatching { cargar(clave) }.getOrNull() }
        return (existente ?: generar()).also { cargado = it }
    }

    private fun cargar(clave: CharArray): CertificadoCore? {
        if (!fichero.isFile) return null
        val ks = KeyStore.getInstance("PKCS12").apply { fichero.inputStream().use { load(it, clave) } }
        val cert = ks.getCertificate(CertificadoCore.ALIAS) as? X509Certificate ?: return null
        return CertificadoCore(ks, clave, huellaSha256(cert))
    }

    private fun generar(): CertificadoCore {
        val par = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), SecureRandom()) }.generateKeyPair()
        val nombre = X500Name("CN=La Terraza Core")
        val ahora = System.currentTimeMillis()
        val firmante = JcaContentSignerBuilder("SHA256withECDSA").build(par.private)
        val cert = JcaX509CertificateConverter().getCertificate(
            JcaX509v3CertificateBuilder(
                nombre,
                BigInteger(64, SecureRandom()),
                Date(ahora - 60_000L),
                Date(ahora + VALIDEZ_MS),
                nombre,
                par.public,
            ).build(firmante),
        )
        val clave = CharArray(32).also { c ->
            val azar = SecureRandom()
            val letras = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            for (i in c.indices) c[i] = letras[azar.nextInt(letras.length)]
        }
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry(CertificadoCore.ALIAS, par.private, clave, arrayOf(cert))
        }
        fichero.parentFile?.mkdirs()
        val temporal = File(fichero.parentFile, fichero.name + ".nuevo")
        temporal.outputStream().use { ks.store(it, clave) }
        check(temporal.renameTo(fichero) || (fichero.delete() && temporal.renameTo(fichero))) { "No se pudo guardar el certificado" }
        claves.guardar(clave)
        return CertificadoCore(ks, clave, huellaSha256(cert))
    }
}
