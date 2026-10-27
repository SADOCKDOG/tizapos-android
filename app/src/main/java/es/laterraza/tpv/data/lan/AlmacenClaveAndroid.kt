package es.laterraza.tpv.data.lan

import android.content.SharedPreferences
import android.util.Base64
import es.laterraza.tpv.data.gestion.Cifrador

/** La contraseña del PKCS12 del Core, cifrada con el Keystore, en sus propias preferencias. */
class AlmacenClaveAndroid(private val prefs: SharedPreferences, private val cifrador: Cifrador) : AlmacenClaveCertificado {

    override fun leer(): CharArray? = try {
        prefs.getString(CLAVE, null)?.let { String(cifrador.descifrar(Base64.decode(it, Base64.NO_WRAP))).toCharArray() }
    } catch (e: Exception) {
        null
    }

    override fun guardar(clave: CharArray) {
        val cifrada = cifrador.cifrar(String(clave).toByteArray())
        check(prefs.edit().putString(CLAVE, Base64.encodeToString(cifrada, Base64.NO_WRAP)).commit()) { "No se pudo guardar la clave del certificado" }
    }

    companion object {
        const val PREFERENCIAS = "terraza_lan"
        private const val CLAVE = "clave_certificado"
    }
}
