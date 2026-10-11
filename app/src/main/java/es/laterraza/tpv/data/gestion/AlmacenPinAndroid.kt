package es.laterraza.tpv.data.gestion

import android.content.SharedPreferences
import android.util.Base64
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.domain.gestion.EstadoPin
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * El PIN del encargado (especificación, §4): PBKDF2 con sal, y el resultado
 * cifrado con el Keystore. Ni en claro ni en la base. El estado de la espera
 * va en las mismas preferencias, en claro (no es secreto), con `commit()`
 * para que sobreviva a un cierre brusco.
 */
class AlmacenPinAndroid(
    private val prefs: SharedPreferences,
    private val cifrador: Cifrador,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AlmacenPin {

    override suspend fun hayPin(): Boolean = prefs.contains(HASH)

    override suspend fun guardar(pin: String): Unit = withContext(io) {
        val sal = ByteArray(SAL).also { SecureRandom().nextBytes(it) }
        val cifrado = cifrador.cifrar(sal + derivar(pin, sal))
        val ok = prefs.edit().putString(HASH, Base64.encodeToString(cifrado, Base64.NO_WRAP)).commit()
        check(ok) { "No se pudo guardar el PIN" }
    }

    /** Cualquier fallo al leer lo guardado (clave perdida, datos corruptos) cuenta como PIN incorrecto. */
    override suspend fun comprueba(pin: String): Boolean = withContext(io) {
        if (pin.isEmpty()) return@withContext false
        val guardado = prefs.getString(HASH, null) ?: return@withContext false
        try {
            val claro = cifrador.descifrar(Base64.decode(guardado, Base64.NO_WRAP))
            if (claro.size <= SAL) return@withContext false
            val sal = claro.copyOfRange(0, SAL)
            MessageDigest.isEqual(claro.copyOfRange(SAL, claro.size), derivar(pin, sal))
        } catch (e: GeneralSecurityException) {
            false
        } catch (e: RuntimeException) {
            false
        }
    }

    override suspend fun estado(): EstadoPin =
        EstadoPin(prefs.getInt(FALLOS, 0), prefs.getInt(BLOQUEOS, 0), prefs.getLong(HASTA, 0L))

    override suspend fun guardarEstado(e: EstadoPin): Unit = withContext(io) {
        val ok = prefs.edit().putInt(FALLOS, e.fallosSeguidos).putInt(BLOQUEOS, e.bloqueos).putLong(HASTA, e.bloqueadoHasta).commit()
        check(ok) { "No se pudo guardar el estado del PIN" }
    }

    override suspend fun olvidar(): Unit = withContext(io) {
        check(prefs.edit().clear().commit()) { "No se pudo borrar el PIN" }
    }

    private fun derivar(pin: String, sal: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), sal, ITERACIONES, 256))
            .encoded

    companion object {
        const val PREFERENCIAS = "terraza_pin"
        private const val SAL = 16
        private const val HASH = "hash"
        private const val FALLOS = "fallos"
        private const val BLOQUEOS = "bloqueos"
        private const val HASTA = "bloqueado_hasta"
        private const val ITERACIONES = 120_000
    }
}
