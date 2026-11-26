package es.laterraza.tpv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import es.laterraza.tpv.application.Rol
import es.laterraza.tpv.application.arrancaElCore
import es.laterraza.tpv.application.rolInicial
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.sistema.AlmacenRol

/** Solo la caja se pone en marcha al encender la tablet; ni una comandera ni una instalación sin rol (spec §5.3). */
fun arrancaAlEncender(accion: String?, rol: Rol?): Boolean = accion == Intent.ACTION_BOOT_COMPLETED && arrancaElCore(rol)

/**
 * El aviso de que la tablet ha terminado de encenderse. Está declarado solo en el manifiesto de `release`: la app de
 * pruebas no lo recibe, para no quitarle el puerto a la real.
 *
 * Datos, servidor y cola ya los levanta [LaTerrazaApp] al crearse el proceso; aquí solo se arranca [ServicioCore] para
 * que Android lo mantenga. Cualquier fallo queda en el registro y la app se sigue pudiendo abrir a mano.
 */
class ArranqueReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        try {
            // El mismo rol que deduce LaTerrazaApp.onCreate.
            val almacen = AlmacenRol(context.getSharedPreferences(AlmacenRol.PREFERENCIAS, Context.MODE_PRIVATE))
            val rol = rolInicial(almacen.leer(), context.getDatabasePath(PosDatabase.NOMBRE_BASE).exists())
            if (arrancaAlEncender(intent.action, rol)) ServicioCore.arrancarAlEncender(context)
        } catch (e: Throwable) {
            Log.e("ArranqueReceiver", "No se ha podido poner la caja en marcha al encender la tablet", e)
        }
    }
}
