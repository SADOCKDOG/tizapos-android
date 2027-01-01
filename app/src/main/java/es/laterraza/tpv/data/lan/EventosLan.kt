package es.laterraza.tpv.data.lan

import android.util.Log
import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OfertasRepository
import es.laterraza.tpv.application.cadaMinuto
import es.laterraza.tpv.application.impresion.AvisosImpresion
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/** Cada cuánto el canal manda un latido y vuelve a comprobar el token y la sesión (spec de la entrega 4, §3.2). */
const val LATIDO_MS = 15_000L

private const val REINTENTO_MS = 5_000L
private const val LATIDO_SSE = ": latido\n\n"

/** Qué ha cambiado, sin datos del negocio: el móvil relee por las rutas de siempre. */
@Serializable
data class EventoLan(val tipo: String, val id: String? = null) {
    companion object {
        const val SALA = "sala"
        const val CUENTA = "cuenta"
        const val CARTA = "carta"
        const val IMPRESORAS = "impresoras"
        const val SESION = "sesion"
    }
}

/** Compara dos fotos de las cuentas abiertas (id → versión). */
fun eventosDeCuentas(antes: Map<String, Long>, ahora: Map<String, Long>): List<EventoLan> {
    if (antes == ahora) return emptyList()
    val cambiadas = antes.filter { (id, version) -> ahora[id] != version }.keys
    return cambiadas.map { EventoLan(EventoLan.CUENTA, it) } + EventoLan(EventoLan.SALA)
}

/** Una fuente que falla (la base, por ejemplo) se vuelve a observar: no puede tumbar el servidor. */
internal fun <T> Flow<T>.reintentando(): Flow<T> = retryWhen { causa, _ ->
    Log.w("EventosLan", "Fallo al observar los cambios: se reintenta", causa)
    delay(REINTENTO_MS)
    true
}

private fun datosSse(e: EventoLan) = "data: ${JSON_LAN.encodeToString(EventoLan.serializer(), e)}\n\n"

/**
 * Escribe el canal de un móvil: eventos, latido y comprobación de la sesión. El primer
 * latido dice al móvil que está conectado y relee; se empieza a escuchar antes de
 * mandarlo, para que lo que cambie después de esa relectura también le avise.
 */
suspend fun canalEventos(
    eventos: Flow<EventoLan>,
    latidoMs: Long = LATIDO_MS,
    vigente: suspend () -> Boolean,
    escribir: suspend (String) -> Unit,
) = coroutineScope {
    val mutex = Mutex()
    val colector = mutex.withLock {
        val colector = launch(start = CoroutineStart.UNDISPATCHED) {
            eventos.collect { e -> mutex.withLock { escribir(datosSse(e)) } }
        }
        escribir(LATIDO_SSE)
        colector
    }
    while (true) {
        delay(latidoMs)
        if (!vigente()) {
            colector.cancel()
            mutex.withLock { escribir(datosSse(EventoLan(EventoLan.SESION))) }
            return@coroutineScope
        }
        mutex.withLock { escribir(LATIDO_SSE) }
    }
}

/**
 * Qué cambia en la caja, para los móviles conectados (spec de la entrega 4, §3.1). Sin
 * móviles no se observa nada. Es único: reparte un solo flujo y recuerda el canal de cada móvil.
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class EventosLan @Inject constructor(
    private val comanda: CasosComanda,
    private val calendario: CalendarioRepository,
    private val agotados: AgotadosRepository,
    private val ofertas: OfertasRepository,
    private val avisos: AvisosImpresion,
    private val reloj: Clock,
) {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val canales = ConcurrentHashMap<String, Job>()

    // Cada fuente se reintenta por su cuenta: si falla una, las demás siguen avisando.
    private val compartido: SharedFlow<EventoLan> =
        merge(cambiosDeCuentas().reintentando(), cambiosDeSala().reintentando(), cambiosDeCarta().reintentando(), cambiosDeImpresoras().reintentando())
            .shareIn(alcance, SharingStarted.WhileSubscribed())

    fun observar(): Flow<EventoLan> = compartido

    /** Un canal por dispositivo: si el móvil reconecta, se cierra el anterior. */
    fun abrirCanal(dispositivoId: String, job: Job) {
        canales.put(dispositivoId, job)?.cancel()
        job.invokeOnCompletion { canales.remove(dispositivoId, job) }
    }

    private fun cambiosDeCuentas(): Flow<EventoLan> = flow {
        var antes: Map<String, Long>? = null
        comanda.cuentas.observarAbiertas().map { l -> l.associate { it.id to it.version } }.collect { ahora ->
            antes?.let { a -> eventosDeCuentas(a, ahora).forEach { emit(it) } }
            antes = ahora
        }
    }

    private fun cambiosDeSala(): Flow<EventoLan> =
        combine(comanda.catalogo.observarSala(), comanda.catalogo.observarPases()) { plano, pases -> plano to pases }
            .distinctUntilChanged()
            .drop(1)
            .map { EventoLan(EventoLan.SALA) }

    /** Se compara lo que vería el móvil: así avisan la franja que cambia sola y el agotado o la oferta que caducan, y no lo que no altera nada. */
    private fun cambiosDeCarta(): Flow<EventoLan> =
        cadaMinuto(reloj).flatMapLatest { ahora ->
            combine(
                comanda.catalogo.observarCarta(), calendario.observar(), agotados.observarVigentes(ahora), ofertas.observarVigentes(ahora),
            ) { _, _, _, _ ->
                comanda.carta.ahora().aDtoEstable()
            }
        }
            .distinctUntilChanged()
            .drop(1)
            .map { EventoLan(EventoLan.CARTA) }

    /** También aquí se compara lo que vería el móvil: la IP o el último error técnico no avisan. */
    private fun cambiosDeImpresoras(): Flow<EventoLan> =
        avisos.observar(cadaMinuto(reloj))
            .map { it.aImpresorasDto() }
            .distinctUntilChanged()
            .drop(1)
            .map { EventoLan(EventoLan.IMPRESORAS) }
}
