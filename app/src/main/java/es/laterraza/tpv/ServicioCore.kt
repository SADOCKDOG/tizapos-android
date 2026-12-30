package es.laterraza.tpv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import es.laterraza.tpv.domain.MARCA
import es.laterraza.tpv.ui.core.MainActivity
import kotlinx.coroutines.CancellationException

/**
 * Mantiene vivo el proceso del Core con la pantalla apagada, para que las
 * comanderas sigan llegando al servidor (spec §6.3). El servidor no vive aquí:
 * vive en [LaTerrazaApp]; esto solo pone la notificación fija, que al tocarla abre la app.
 */
class ServicioCore : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Si Android no deja pasar a primer plano, la caja sigue como estaba: nunca debe caer por este servicio.
        try {
            val gestor = getSystemService(NotificationManager::class.java)
            gestor.createNotificationChannel(NotificationChannel(CANAL, "Servidor de comanderas", NotificationManager.IMPORTANCE_LOW))
            // Sin intent (Android lo reinicia solo) o sin el extra (lo arranca la pantalla), el texto de siempre.
            val alEncender = intent?.getBooleanExtra(EXTRA_AL_ENCENDER, false) == true
            val aviso = Notification.Builder(this, CANAL)
                .setContentTitle(MARCA)
                .setContentText(if (alEncender) "Toca para abrir la caja" else "Atendiendo comanderas")
                .setContentIntent(abrirLaApp())
                .setSmallIcon(R.drawable.ic_notificacion)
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

    /** El mismo intent que el icono de la app: trae al frente la tarea que haya, sin abrir otra pantalla encima. */
    private fun abrirLaApp(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val CANAL = "servidor"
        private const val ID = 1

        /** Lo arranca el encendido de la tablet, no la pantalla: la notificación invita a abrir la app. */
        const val EXTRA_AL_ENCENDER = "es.laterraza.tpv.AL_ENCENDER"

        /** Desde la actividad, con la app en primer plano. */
        fun arrancar(context: Context) = lanzar(context, Intent(context, ServicioCore::class.java))

        /** Desde [ArranqueReceiver]: el aviso de encendido es de los pocos casos en que Android lo deja desde el fondo. */
        fun arrancarAlEncender(context: Context) =
            lanzar(context, Intent(context, ServicioCore::class.java).putExtra(EXTRA_AL_ENCENDER, true))

        private fun lanzar(context: Context, intent: Intent) {
            try {
                context.startForegroundService(intent)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.w("ServicioCore", "No se ha podido arrancar el servicio en primer plano", e)
            }
        }
    }
}
