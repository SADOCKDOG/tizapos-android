package es.laterraza.tpv.data.lan.cliente

import android.content.SharedPreferences
import android.util.Base64
import es.laterraza.tpv.data.gestion.Cifrador

/** Con qué Core está emparejada esta comandera. El token va cifrado con el Keystore (spec §7.2). */
data class DatosCore(val host: String, val puerto: Int, val huella: String, val dispositivoId: String, val token: String) {
    override fun toString() = "DatosCore(host=$host, puerto=$puerto, huella=$huella, dispositivoId=$dispositivoId, token=***)"
}

class AlmacenComandera(private val prefs: SharedPreferences, private val cifrador: Cifrador) {

    /** ¿Hay algún emparejamiento guardado? No toca el Keystore. */
    fun hayEmparejamiento(): Boolean = prefs.contains(TOKEN)

    /**
     * Null solo si no hay nada guardado. Si hay algo y no se puede leer o descifrar (un fallo pasajero del
     * Keystore), lanza: no es lo mismo que «no emparejado» y no debe desemparejar el móvil.
     */
    fun leer(): DatosCore? {
        val cifrado = prefs.getString(TOKEN, null) ?: return null
        try {
            val token = String(cifrador.descifrar(Base64.decode(cifrado, Base64.NO_WRAP)))
            val host = prefs.getString(HOST, null)
            val huella = prefs.getString(HUELLA, null)
            val id = prefs.getString(DISPOSITIVO, null)
            check(host != null && huella != null && id != null) { "Emparejamiento incompleto" }
            return DatosCore(host, prefs.getInt(PUERTO, 0), huella, id, token)
        } catch (e: Exception) {
            throw IllegalStateException("No se pudo leer el emparejamiento")
        }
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
