package es.laterraza.tpv

import android.app.Application
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import es.laterraza.tpv.application.Rol
import es.laterraza.tpv.application.arrancaElCore
import es.laterraza.tpv.application.impresion.ColaImpresion
import es.laterraza.tpv.application.guardarRolSiFalta
import es.laterraza.tpv.application.lan.EstadoServidor
import es.laterraza.tpv.application.tarjeta.CobrosTarjeta
import es.laterraza.tpv.application.rolInicial
import es.laterraza.tpv.data.copias.AlmacenCopiasAndroid
import es.laterraza.tpv.data.copias.CambioDeBase
import es.laterraza.tpv.data.copias.ResultadoCambio
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.lan.AnuncioNsd
import es.laterraza.tpv.data.lan.CasosLan
import es.laterraza.tpv.data.lan.ServidorLan
import es.laterraza.tpv.data.lan.arrancarConReintentos
import es.laterraza.tpv.data.lan.moduloLan
import es.laterraza.tpv.data.seed.Inicializador
import es.laterraza.tpv.data.sistema.AlmacenRol
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    /** Con `Provider`, como la cola: no se construye (ni abre la base) antes de que los datos estén listos. */
    @Inject
    lateinit var cobrosTarjeta: Provider<CobrosTarjeta>

    /** Vive lo que vive el proceso: la Application no se destruye antes. */
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var almacenRol: AlmacenRol
    private val _rol = MutableStateFlow<Rol?>(null)

    /** null mientras no se haya elegido (instalación nueva, sin base). */
    val rol: StateFlow<Rol?> = _rol.asStateFlow()

    private val datos = CompletableDeferred<Unit>()

    /**
     * Serie, motivos, encargado y, en debug, la carta de ejemplo. Solo en el Core, y solo
     * se espera desde el Core: en una comandera no se completa nunca, porque no hay base.
     * Al terminar, la base ya está abierta y el grafo se puede pedir desde el hilo
     * principal sin tocar el Keystore. Si falla, el error queda en el registro y en el `await`.
     */
    val datosListos: Deferred<Unit> get() = datos

    private val coreArrancado = AtomicBoolean(false)

    private val anuncioNsd by lazy { AnuncioNsd(this) }

    override fun onCreate() {
        super.onCreate()
        almacenRol = AlmacenRol(getSharedPreferences(AlmacenRol.PREFERENCIAS, MODE_PRIVATE))
        val guardado = almacenRol.leer()
        val r = rolInicial(guardado, getDatabasePath(PosDatabase.NOMBRE_BASE).exists())
        guardarRolSiFalta(guardado, r, almacenRol::guardar) { e ->
            Log.e("LaTerrazaApp", "No se ha podido guardar el rol; se sigue con el deducido", e)
        }
        _rol.value = r
        if (arrancaElCore(r)) arrancarCore()
    }

    /** Desde la pantalla de la primera vez. El rol no se cambia después. */
    fun elegirRol(r: Rol) {
        if (_rol.value != null) return
        almacenRol.guardar(r)
        _rol.value = r
        if (arrancaElCore(r)) arrancarCore()
    }

    /** Datos, servidor y cola de impresión: solo cuando el rol es CORE. */
    private fun arrancarCore() {
        if (!coreArrancado.compareAndSet(false, true)) return
        alcance.launch {
            try {
                // Antes que nada abra la base: si hay una copia importada lista, se pone en su sitio.
                aplicarImportacionPendiente()
                // Si la base sigue apartada y no se pudo devolver, abrirla crearía una vacía encima: no se arranca.
                check(!CambioDeBase.baseApartada(dirBases())) {
                    "La base está apartada por una importación que no se pudo deshacer (${CambioDeBase.ANTERIOR}); " +
                        "no se abre para no crear una vacía."
                }
                inicializador.get().asegurarDatos()
                datos.complete(Unit)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.e("LaTerrazaApp", "No se han podido preparar los datos", e)
                datos.completeExceptionally(e)
            }
        }
        // La cola necesita la base abierta. Si se para, queda en el log y se vuelve a arrancar: la caja sigue.
        alcance.launch {
            try {
                datos.await()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                return@launch // Ya está en el registro.
            }
            launch {
                // Spec §6.3: si no se levanta, se reintenta con espera creciente.
                arrancarConReintentos(
                    alFallar = { e -> Log.e("ServidorLan", "No se ha podido arrancar el servidor de comanderas; se reintenta", e) },
                ) {
                    servidor.get().arrancar { moduloLan(casosLan.get()) }
                    (servidor.get().estado.value as? EstadoServidor.Escuchando)?.let { anuncioNsd.anunciar(it.huella) }
                }
            }
            launch {
                // Spec §5: los cobros con tarjeta cortados o desconocidos se retoman. Si falla, al log: la caja sigue.
                try {
                    cobrosTarjeta.get().recuperar()
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    Log.e("CobrosTarjeta", "No se han podido recuperar los cobros con tarjeta pendientes", e)
                }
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
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    Log.e("LaTerrazaApp", "La cola de impresión se ha parado; se vuelve a arrancar", e)
                }
                delay(ESPERA_AVERIA_MS)
            }
        }
    }

    /**
     * El cambio de base que deja preparado la importación de una copia (fase 7). Va en el hilo de fondo y antes de
     * pedir nada al grafo que abra la base. Si falla, la base de antes sigue en su sitio; el resultado se apunta
     * para que Gestión lo diga una vez. Un error aquí no impide arrancar con la base que haya.
     */
    private fun dirBases(): File = checkNotNull(getDatabasePath(PosDatabase.NOMBRE_BASE).parentFile)

    private fun aplicarImportacionPendiente() {
        try {
            val resultado = CambioDeBase.alArrancar(dirBases(), File(cacheDir, CambioDeBase.DIRECTORIO))
            if (resultado == ResultadoCambio.NADA) return
            Log.i("Copias", "Cambio de base al arrancar: $resultado")
            getSharedPreferences(AlmacenCopiasAndroid.PREFERENCIAS, MODE_PRIVATE).edit()
                .putString(AlmacenCopiasAndroid.RESULTADO_IMPORTAR, resultado.name)
                .commit()
        } catch (e: Exception) {
            Log.e("Copias", "No se pudo revisar si había una copia importada pendiente", e)
        }
    }
}
