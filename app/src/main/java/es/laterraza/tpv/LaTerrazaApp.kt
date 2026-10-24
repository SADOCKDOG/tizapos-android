package es.laterraza.tpv

import android.app.Application
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import es.laterraza.tpv.application.impresion.ColaImpresion
import es.laterraza.tpv.data.lan.CasosLan
import es.laterraza.tpv.data.lan.ServidorLan
import es.laterraza.tpv.data.lan.arrancarConReintentos
import es.laterraza.tpv.data.lan.moduloLan
import es.laterraza.tpv.data.seed.Inicializador
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@HiltAndroidApp
class LaTerrazaApp : Application() {

    /**
     * Con `Provider`, Hilt no crea el inicializador en `super.onCreate()`: crearlo
     * abre la base, que pide la clave al Keystore, y eso no debe pasar en el hilo
     * principal.
     */
    @Inject
    lateinit var inicializador: Provider<Inicializador>

    /** Con `Provider`, Hilt no construye la cola (ni abre la base) antes de que los datos estén listos. */
    @Inject
    lateinit var cola: Provider<ColaImpresion>

    /** Con `Provider`, el servidor (y su certificado, que usa el Keystore) se crea fuera del hilo principal. */
    @Inject
    lateinit var servidor: Provider<ServidorLan>

    @Inject
    lateinit var casosLan: Provider<CasosLan>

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
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.e("LaTerrazaApp", "No se han podido preparar los datos", e)
                throw e
            }
        }
        // La cola necesita la base abierta. Si se para, queda en el log y se vuelve a arrancar: la caja sigue.
        alcance.launch {
            try {
                datosListos.await()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                return@launch // Ya está en el registro.
            }
            launch {
                // Spec §6.3: si no se levanta, se reintenta con espera creciente.
                arrancarConReintentos(
                    alFallar = { e -> Log.e("ServidorLan", "No se ha podido arrancar el servidor de comanderas; se reintenta", e) },
                ) { servidor.get().arrancar { moduloLan(casosLan.get()) } }
            }
            launch {
                try {
                    cola.get().consultarEstados()
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    Log.w("ColaImpresion", "No se ha podido consultar el estado de las impresoras", e)
                }
            }
            while (isActive) {
                try {
                    cola.get().arrancar { e -> Log.w("ColaImpresion", "Error en la cola de impresión; se reintenta", e) }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e("LaTerrazaApp", "La cola de impresión se ha parado; se vuelve a arrancar", e)
                }
                delay(ESPERA_AVERIA_MS)
            }
        }
    }
}
