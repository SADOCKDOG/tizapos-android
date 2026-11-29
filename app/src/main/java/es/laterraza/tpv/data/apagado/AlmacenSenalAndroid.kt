package es.laterraza.tpv.data.apagado

import android.content.SharedPreferences
import es.laterraza.tpv.application.apagado.AlmacenSenal
import es.laterraza.tpv.domain.apagado.Senal

/**
 * La última señal de vida de la caja, fuera de la base: en las preferencias [PREFERENCIAS]. No es secreta.
 * Siempre `commit()`, para que sobreviva a que la tablet se apague de golpe.
 */
class AlmacenSenalAndroid(private val prefs: SharedPreferences) : AlmacenSenal {

    /** Sin las dos claves no hay señal. */
    override fun leer(): Senal? {
        if (!prefs.contains(TS) || !prefs.contains(ARRANQUE)) return null
        return Senal(prefs.getLong(TS, 0L), prefs.getInt(ARRANQUE, 0))
    }

    /** `commit()` devuelve `false` sin lanzar: aquí se lanza para que el fallo llegue al log. */
    override fun guardar(senal: Senal) {
        val ok = prefs.edit().putLong(TS, senal.ts).putInt(ARRANQUE, senal.arranque).commit()
        check(ok) { "No se pudo guardar la señal de la caja" }
    }

    companion object {
        const val PREFERENCIAS = "apagado"
        private const val TS = "ts"
        private const val ARRANQUE = "arranque"
    }
}
