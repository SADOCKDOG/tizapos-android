package es.laterraza.tpv.ui.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import es.laterraza.tpv.ServicioCore
import es.laterraza.tpv.data.apagado.AlmacenSenalAndroid
import kotlinx.coroutines.CancellationException

/** En las preferencias [AlmacenSenalAndroid.PREFERENCIAS], junto a la señal de la caja y sin pisar sus claves. */
private const val PEDIDAS = "notificaciones_pedidas"

/** El permiso de notificaciones existe desde Android 13; la caja lo pide una sola vez (spec §5.3). */
fun hayQuePedirNotificaciones(sdk: Int, concedido: Boolean, yaPedido: Boolean): Boolean =
    sdk >= Build.VERSION_CODES.TIRAMISU && !concedido && !yaPedido

/**
 * Pide el permiso de notificaciones para que se vea la de [ServicioCore]. Al concederlo se arranca otra vez el
 * servicio: Android no enseña después la notificación que se puso estando bloqueada. Si se niega, todo lo demás
 * funciona igual. Un fallo queda en el registro y la caja sigue.
 */
@Composable
fun PedirPermisoNotificaciones() {
    val context = LocalContext.current.applicationContext
    val dialogo = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        // Los fallos al arrancarlo los recoge y registra el propio [ServicioCore.arrancar].
        if (concedido) ServicioCore.arrancar(context)
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        try {
            val prefs = context.getSharedPreferences(AlmacenSenalAndroid.PREFERENCIAS, Context.MODE_PRIVATE)
            val concedido = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!hayQuePedirNotificaciones(Build.VERSION.SDK_INT, concedido, prefs.getBoolean(PEDIDAS, false))) {
                return@LaunchedEffect
            }
            // Se apunta antes de abrir el diálogo: si la app muere o la pantalla gira con él abierto, no se repite.
            // Si no se puede apuntar, no se pide: se repetiría en cada arranque.
            check(prefs.edit().putBoolean(PEDIDAS, true).commit()) { "No se pudo apuntar la petición" }
            dialogo.launch(Manifest.permission.POST_NOTIFICATIONS)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Log.w("PermisoNotificaciones", "No se ha podido pedir el permiso de notificaciones", e)
        }
    }
}
