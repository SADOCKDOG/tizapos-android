package es.laterraza.tpv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CancellationException

/**
 * Mantiene vivo el proceso del Core con la pantalla apagada, para que las
 * comanderas sigan llegando al servidor (spec §6.3). El servidor no vive aquí:
 * vive en [LaTerrazaApp]; esto solo pone la notificación fija.
 */
class ServicioCore : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Si Android no deja pasar a primer plano, la caja sigue como estaba: nunca debe caer por este servicio.
        try {
            val gestor = getSystemService(NotificationManager::class.java)
            gestor.createNotificationChannel(NotificationChannel(CANAL, "Servidor de comanderas", NotificationManager.IMPORTANCE_LOW))
            val aviso = Notification.Builder(this, CANAL)
                .setContentTitle("La Terraza")
                .setContentText("Atendiendo comanderas")
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setOngoing(true)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(ID, aviso, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(ID, aviso)
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Log.w("ServicioCore", "No se ha podido pasar a primer plano", e)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    companion object {
        private const val CANAL = "servidor"
        private const val ID = 1

        /** Desde la actividad, con la app en primer plano: Android no deja arrancarlo desde el fondo. */
        fun arrancar(context: Context) {
            try {
                context.startForegroundService(Intent(context, ServicioCore::class.java))
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.w("ServicioCore", "No se ha podido arrancar el servicio en primer plano", e)
            }
        }
    }
}
