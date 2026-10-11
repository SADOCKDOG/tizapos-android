package es.laterraza.tpv.data.gestion

import android.content.SharedPreferences
import android.util.Base64
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.domain.gestion.EstadoPin
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * El PIN del encargado (especificación, §4): PBKDF2 con sal, y el resultado
 * cifrado con el Keystore. Ni en claro ni en la base. El estado de la espera
 * va en las mismas preferencias, en claro (no es secreto), con `commit()`
 * para que sobreviva a un cierre brusco.
 */
class AlmacenPinAndroid(private val prefs: SharedPreferences, private val cifrador: Cifrador) : AlmacenPin {

    override suspend fun hayPin(): Boolean = prefs.contains(HASH)

    override suspend fun guardar(pin: String) {
        val sal = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val cifrado = cifrador.cifrar(sal + derivar(pin, sal))
        prefs.edit().putString(HASH, Base64.encodeToString(cifrado, Base64.NO_WRAP)).commit()
    }

    override suspend fun comprueba(pin: String): Boolean {
        val guardado = prefs.getString(HASH, null) ?: return false
        val claro = cifrador.descifrar(Base64.decode(guardado, Base64.NO_WRAP))
        val sal = claro.copyOfRange(0, 16)
        return MessageDigest.isEqual(claro.copyOfRange(16, claro.size), derivar(pin, sal))
    }

    override suspend fun estado(): EstadoPin =
        EstadoPin(prefs.getInt(FALLOS, 0), prefs.getInt(BLOQUEOS, 0), prefs.getLong(HASTA, 0L))

    override suspend fun guardarEstado(e: EstadoPin) {
        prefs.edit().putInt(FALLOS, e.fallosSeguidos).putInt(BLOQUEOS, e.bloqueos).putLong(HASTA, e.bloqueadoHasta).commit()
    }

    override suspend fun olvidar() {
        prefs.edit().clear().commit()
    }

    private fun derivar(pin: String, sal: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), sal, ITERACIONES, 256))
            .encoded

    companion object {
        const val PREFERENCIAS = "terraza_pin"
        private const val HASH = "hash"
        private const val FALLOS = "fallos"
        private const val BLOQUEOS = "bloqueos"
        private const val HASTA = "bloqueado_hasta"
        private const val ITERACIONES = 120_000
    }
}
