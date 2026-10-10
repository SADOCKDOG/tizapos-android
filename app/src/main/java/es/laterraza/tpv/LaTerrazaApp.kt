package es.laterraza.tpv

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import es.laterraza.tpv.data.seed.Inicializador
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

@HiltAndroidApp
class LaTerrazaApp : Application() {

    @Inject
    lateinit var inicializador: Inicializador

    /** Vive lo que vive el proceso: la Application no se destruye antes. */
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Serie, motivos, encargado y, en debug, la carta de ejemplo. */
    lateinit var datosListos: Deferred<Unit>
        private set

    override fun onCreate() {
        super.onCreate()
        datosListos = alcance.async { inicializador.asegurarDatos() }
    }
}
