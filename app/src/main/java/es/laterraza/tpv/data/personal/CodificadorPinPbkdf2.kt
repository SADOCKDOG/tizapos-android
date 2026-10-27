package es.laterraza.tpv.data.personal

import es.laterraza.tpv.application.personal.CodificadorPin
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject

/**
 * `pbkdf2$<iteraciones>$<sal>$<hash>` en Base64: el mismo PBKDF2 que el PIN del
 * encargado, pero en la base (cifrada con SQLCipher), porque hay uno por empleado.
 */
class CodificadorPinPbkdf2(private val iteraciones: Int) : CodificadorPin {

    @Inject
    constructor() : this(ITERACIONES)

    override fun codificar(pin: String): String {
        val sal = ByteArray(SAL).also { SecureRandom().nextBytes(it) }
        val b64 = Base64.getEncoder()
        return "pbkdf2\$$iteraciones\$${b64.encodeToString(sal)}\$${b64.encodeToString(derivar(pin, sal, iteraciones))}"
    }

    override fun comprueba(pin: String, guardado: String): Boolean = try {
        val partes = guardado.split('$')
        if (partes.size != 4 || partes[0] != "pbkdf2") {
            false
        } else {
            val b64 = Base64.getDecoder()
            MessageDigest.isEqual(derivar(pin, b64.decode(partes[2]), partes[1].toInt()), b64.decode(partes[3]))
        }
    } catch (e: IllegalArgumentException) {
        false
    }

    private fun derivar(pin: String, sal: ByteArray, n: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), sal, n, 256)).encoded

    private companion object {
        const val SAL = 16
        const val ITERACIONES = 120_000
    }
}
