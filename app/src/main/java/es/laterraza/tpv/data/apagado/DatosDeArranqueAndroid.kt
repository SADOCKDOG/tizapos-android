package es.laterraza.tpv.data.apagado

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import es.laterraza.tpv.application.apagado.DatosDeArranque

/** El arranque de la tablet según Android: el contador de arranques y el tiempo que lleva encendida. */
class DatosDeArranqueAndroid(private val context: Context) : DatosDeArranque {

    override fun numero(): Int? = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)
    } catch (e: Settings.SettingNotFoundException) {
        null
    }

    /** `elapsedRealtime` cuenta también el tiempo con la tablet dormida. */
    override fun encendida(): Long = System.currentTimeMillis() - SystemClock.elapsedRealtime()
}
