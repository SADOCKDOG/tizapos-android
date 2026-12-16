package es.laterraza.tpv.data.fiscal.aeat

import android.content.Context
import android.content.SharedPreferences
import android.security.KeyChain
import java.security.PrivateKey
import java.security.cert.X509Certificate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** El certificado con el que la caja se identifica ante la AEAT, solo en memoria y mientras dura la conexión. */
class MaterialCertificadoAeat(val clavePrivada: PrivateKey, val cadena: List<X509Certificate>) {
    /** Sin el titular ni la clave. */
    override fun toString() = "MaterialCertificadoAeat"
}

fun interface ProveedorCertificadoAeat {
    /** null si no hay certificado elegido o Android ya no deja usarlo. Bloquea: nunca en el hilo principal. */
    fun obtenerMaterialTls(): MaterialCertificadoAeat?
}

/**
 * El certificado de pruebas instalado en el almacén de Android. Aquí solo se guarda su [alias]: ni el fichero, ni la
 * clave, ni su contraseña. No tiene nada que ver con el certificado de la red local de las comanderas.
 */
class AndroidKeyChainCertificateProvider(
    private val preferencias: SharedPreferences,
    private val clave: (alias: String) -> PrivateKey?,
    private val cadena: (alias: String) -> Array<X509Certificate>?,
) : ProveedorCertificadoAeat {

    constructor(contexto: Context) : this(
        contexto.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE),
        { KeyChain.getPrivateKey(contexto, it) },
        { KeyChain.getCertificateChain(contexto, it) },
    )

    /** El alias que eligió el encargado en el selector de Android; null quita el certificado. */
    var alias: String?
        get() = preferencias.getString(ALIAS, null)
        set(valor) {
            preferencias.edit().putString(ALIAS, valor).apply()
            _elegido.value = valor != null
        }

    private val _elegido = MutableStateFlow(preferencias.getString(ALIAS, null) != null)

    /** Hay un certificado elegido (que Android aún deje usarlo se sabe al conectar). */
    val elegido: StateFlow<Boolean> = _elegido.asStateFlow()

    override fun obtenerMaterialTls(): MaterialCertificadoAeat? {
        val elegido = alias ?: return null
        return try {
            val privada = clave(elegido) ?: return null
            val certificados = cadena(elegido)?.toList().orEmpty()
            if (certificados.isEmpty()) null else MaterialCertificadoAeat(privada, certificados)
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            // Permiso retirado o certificado desinstalado: es como no tenerlo.
            null
        }
    }

    companion object {
        const val PREFERENCIAS = "aeat_pruebas"
        private const val ALIAS = "alias_certificado"
    }
}
