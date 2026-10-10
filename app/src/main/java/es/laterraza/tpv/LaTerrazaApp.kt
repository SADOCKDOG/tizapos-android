package es.laterraza.tpv

import android.app.Application
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import es.laterraza.tpv.data.seed.Inicializador
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

@HiltAndroidApp
class LaTerrazaApp : Application() {

    /**
     * Con `Provider`, Hilt no crea el inicializador en `super.onCreate()`: crearlo
     * abre la base, que pide la clave al Keystore, y eso no debe pasar en el hilo
     * principal.
     */
    @Inject
    lateinit var inicializador: Provider<Inicializador>

    /** Vive lo que vive el proceso: la Application no se destruye antes. */
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Serie, motivos, encargado y, en debug, la carta de ejemplo. Al terminar, la
     * base ya está abierta y el grafo se puede pedir desde el hilo principal sin
     * tocar el Keystore. Si falla, el error queda en el registro y en el `await`.
     */
    lateinit var datosListos: Deferred<Unit>
        private set

    override fun onCreate() {
        super.onCreate()
        datosListos = alcance.async {
            try {
                inicializador.get().asegurarDatos()
            } catch (e: Exception) {
                Log.e("LaTerrazaApp", "No se han podido preparar los datos", e)
                throw e
            }
        }
    }
}
