package es.laterraza.tpv.ui.comandera

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

enum class ResultadoInstalacion { CANCELADA, RECHAZADA }

interface InstaladorApk {
    fun puedeInstalar(): Boolean

    fun pedirPermiso()

    /** Si va bien, Android cierra la app y esto no vuelve. */
    suspend fun instalar(apk: File): ResultadoInstalacion
}

/**
 * Instala con `PackageInstaller` y la confirmación de Android (spec de la entrega 5, §5.3).
 * El receptor cuelga del contexto de la aplicación y no de la Activity: si el móvil gira mientras
 * Android pregunta, la respuesta sigue llegando aquí y la espera no se queda colgada.
 */
class InstaladorAndroid(private val actividad: ComponentActivity) : InstaladorApk {
    private val aplicacion: Context = actividad.applicationContext

    override fun puedeInstalar() = actividad.packageManager.canRequestPackageInstalls()

    override fun pedirPermiso() {
        actividad.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${actividad.packageName}")))
    }

    override suspend fun instalar(apk: File): ResultadoInstalacion = suspendCancellableCoroutine { cont ->
        val accion = "${aplicacion.packageName}.INSTALACION"
        val instalador = aplicacion.packageManager.packageInstaller
        val id = AtomicInteger(-1)
        val receptor = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (val estado = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        val confirmacion = if (Build.VERSION.SDK_INT >= 33) {
                            i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        }
                        confirmacion?.let { aplicacion.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    // Android cierra la app al terminar: no se vuelve de `instalar`.
                    PackageInstaller.STATUS_SUCCESS -> runCatching { aplicacion.unregisterReceiver(this) }
                    else -> {
                        // Solo el estado y el mensaje de Android: sin rutas ni datos personales.
                        Log.w("Actualizacion", "Instalación rechazada: estado=$estado, mensaje=${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                        runCatching { aplicacion.unregisterReceiver(this) }
                        if (cont.isActive) {
                            cont.resume(if (estado == PackageInstaller.STATUS_FAILURE_ABORTED) ResultadoInstalacion.CANCELADA else ResultadoInstalacion.RECHAZADA)
                        }
                    }
                }
            }
        }
        ContextCompat.registerReceiver(aplicacion, receptor, IntentFilter(accion), ContextCompat.RECEIVER_NOT_EXPORTED)
        cont.invokeOnCancellation {
            runCatching { aplicacion.unregisterReceiver(receptor) }
            if (id.get() >= 0) runCatching { instalador.abandonSession(id.get()) }
        }
        try {
            val sesionId = instalador.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
            id.set(sesionId)
            instalador.openSession(sesionId).use { sesion ->
                apk.inputStream().use { entrada ->
                    sesion.openWrite("laterraza", 0, apk.length()).use { salida ->
                        entrada.copyTo(salida)
                        sesion.fsync(salida)
                    }
                }
                // Android rellena el intent con el estado: necesita ser mutable (desde la API 31 hay que decirlo).
                val banderas = if (Build.VERSION.SDK_INT >= 31) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendiente = PendingIntent.getBroadcast(aplicacion, sesionId, Intent(accion).setPackage(aplicacion.packageName), banderas)
                sesion.commit(pendiente.intentSender)
            }
        } catch (e: Exception) {
            // Escribir o confirmar la sesión falló (disco, sesión inválida…): nada de receptor suelto.
            Log.w("Actualizacion", "No se pudo preparar la sesión de instalación: ${e.javaClass.simpleName}")
            runCatching { aplicacion.unregisterReceiver(receptor) }
            if (id.get() >= 0) runCatching { instalador.abandonSession(id.get()) }
            if (cont.isActive) cont.resume(ResultadoInstalacion.RECHAZADA)
        }
    }
}
