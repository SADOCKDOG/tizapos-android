package es.laterraza.tpv.data.gestion

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Olvido del PIN (ver `docs/runbook.md`). Protegido con el permiso DUMP: solo
 * lo puede lanzar `adb shell`, no otra app. Borra el PIN y lo deja auditado;
 * la próxima entrada en Gestión pide crear uno nuevo.
 */
@AndroidEntryPoint
class BorrarPinReceiver : BroadcastReceiver() {

    @Inject lateinit var almacen: AlmacenPin
    @Inject lateinit var auditoria: AuditLog
    @Inject lateinit var sesion: SesionEncargado
    @Inject lateinit var reloj: Clock
    @Inject lateinit var ids: IdGenerator

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACCION) return
        val pendiente = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                almacen.olvidar()
                sesion.cerrar()
                // Si la auditoría falla, el PIN ya está borrado: no se tumba la app.
                try {
                    val dispositivo = sesion.actor().dispositivoId
                    auditoria.registrar(
                        EventoAuditoria(ids.nuevo(), reloj.ahora(), EMPLEADO_ADB, dispositivo,
                            TipoEvento.PIN_BORRADO, TipoEntidad.PIN, "encargado", "adb", emptyMap()),
                    )
                } catch (e: Exception) {
                    Log.w("BorrarPinReceiver", "PIN borrado, pero sin rastro en la auditoría: ${e.javaClass.simpleName}")
                }
            } catch (e: Exception) {
                Log.w("BorrarPinReceiver", "No se pudo borrar el PIN: ${e.javaClass.simpleName}")
            } finally {
                pendiente.finish()
            }
        }
    }

    companion object {
        const val ACCION = "es.laterraza.tpv.BORRAR_PIN"

        /** Quien firma el evento: no es el encargado ni el camarero, es quien tiene la tablet por USB. */
        const val EMPLEADO_ADB = "adb"
    }
}
