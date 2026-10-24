package es.laterraza.tpv.data.sistema

import android.content.SharedPreferences
import es.laterraza.tpv.application.Rol

/** El rol elegido. No es secreto: preferencias en claro, con `commit()`. */
class AlmacenRol(private val prefs: SharedPreferences) {

    fun leer(): Rol? = prefs.getString(ROL, null)?.let { r -> Rol.entries.firstOrNull { it.name == r } }

    fun guardar(r: Rol) {
        check(prefs.edit().putString(ROL, r.name).commit()) { "No se pudo guardar el rol" }
    }

    companion object {
        const val PREFERENCIAS = "terraza_rol"
        private const val ROL = "rol"
    }
}
