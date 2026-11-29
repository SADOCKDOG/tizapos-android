package es.laterraza.tpv.data.apagado

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import es.laterraza.tpv.application.apagado.Bateria
import es.laterraza.tpv.domain.apagado.EstadoBateria
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * La batería según el aviso `ACTION_BATTERY_CHANGED`. Android guarda el último y se lo entrega a quien se apunta,
 * así que el estado llega enseguida. Solo escucha mientras alguien mira: sin alarmas ni nada que despierte la tablet.
 */
class BateriaAndroid(private val context: Context) : Bateria {

    override fun observar(): Flow<EstadoBateria?> = callbackFlow {
        val receptor = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(estadoDe(intent))
            }
        }
        ContextCompat.registerReceiver(
            context, receptor, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        awaitClose { context.unregisterReceiver(receptor) }
    }.conflate().distinctUntilChanged() // Solo importa el último estado, y solo cuando cambia.

    /** `null` si falta el nivel, la escala o el saber si está enchufada, o si la escala no sirve para dividir. */
    private fun estadoDe(aviso: Intent): EstadoBateria? {
        val nivel = aviso.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val escala = aviso.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val enchufada = aviso.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        if (nivel < 0 || escala <= 0 || enchufada < 0) return null
        return EstadoBateria(porcentaje = nivel * 100 / escala, enchufada = enchufada != 0)
    }
}
