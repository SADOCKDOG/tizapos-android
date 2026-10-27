package es.laterraza.tpv.data.lan.cliente

import android.content.SharedPreferences
import android.util.Base64
import es.laterraza.tpv.data.gestion.Cifrador

/** Con qué Core está emparejada esta comandera. El token va cifrado con el Keystore (spec §7.2). */
data class DatosCore(val host: String, val puerto: Int, val huella: String, val dispositivoId: String, val token: String) {
    override fun toString() = "DatosCore(host=$host, puerto=$puerto, huella=$huella, dispositivoId=$dispositivoId, token=***)"
}

class AlmacenComandera(private val prefs: SharedPreferences, private val cifrador: Cifrador) {

    fun leer(): DatosCore? = try {
        val token = prefs.getString(TOKEN, null)?.let { String(cifrador.descifrar(Base64.decode(it, Base64.NO_WRAP))) }
        val host = prefs.getString(HOST, null)
        val huella = prefs.getString(HUELLA, null)
        val id = prefs.getString(DISPOSITIVO, null)
        if (token == null || host == null || huella == null || id == null) null else DatosCore(host, prefs.getInt(PUERTO, 0), huella, id, token)
    } catch (e: Exception) {
        null
    }

    fun guardar(d: DatosCore) {
        val token = Base64.encodeToString(cifrador.cifrar(d.token.toByteArray()), Base64.NO_WRAP)
        val ok = prefs.edit()
            .putString(HOST, d.host).putInt(PUERTO, d.puerto).putString(HUELLA, d.huella)
            .putString(DISPOSITIVO, d.dispositivoId).putString(TOKEN, token)
            .commit()
        check(ok) { "No se pudo guardar el emparejamiento" }
    }

    fun borrar() {
        prefs.edit().clear().commit()
    }

    companion object {
        const val PREFERENCIAS = "terraza_comandera"
        private const val HOST = "host"
        private const val PUERTO = "puerto"
        private const val HUELLA = "huella"
        private const val DISPOSITIVO = "dispositivo"
        private const val TOKEN = "token"
    }
}
