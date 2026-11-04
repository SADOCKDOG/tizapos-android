package es.laterraza.tpv.data.lan.cliente

import android.util.Log
import es.laterraza.tpv.data.lan.EventoLan
import es.laterraza.tpv.data.lan.JSON_LAN
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

private const val ETIQUETA = "CanalEventos"
private const val PREFIJO_DATOS = "data:"

/** Intentos seguidos sin abrir el canal a partir de los cuales se busca la caja por la red. */
private const val FALLOS_PARA_BUSCAR = 2

/** Lo emite `ClienteLan.eventos` con la primera línea que recibe; la caja nunca lo manda. */
internal val ABIERTO = EventoLan("abierto")

/** Lee una línea SSE: el evento, o null si es latido, vacía o no se entiende. */
fun lineaSse(linea: String): EventoLan? {
    if (!linea.startsWith(PREFIJO_DATOS)) return null
    return runCatching { JSON_LAN.decodeFromString(EventoLan.serializer(), linea.removePrefix(PREFIJO_DATOS).trim()) }.getOrNull()
}

/**
 * Mantiene el canal con la caja mientras [ejecutar] esté en marcha (la app en primer plano)
 * y avisa de qué ha cambiado: quien escucha relee por las rutas de siempre (spec de la entrega 4, §3.3).
 *
 * [buscar] busca la caja en otra dirección y devuelve true si la dirección ha cambiado (§4.2).
 */
class CanalEventos(
    private val sr: SesionRemota,
    private val buscar: (suspend () -> Boolean)? = null,
    private val esperar: suspend (Long) -> Unit = { delay(it) },
) {

    private val _abierto = MutableStateFlow(false)
    val abierto: StateFlow<Boolean> = _abierto.asStateFlow()

    /**
     * La última ejecución lanzada, la única que escribe [abierto]. Al girar el móvil o volver a
     * entrar se lanza otra antes de que la anterior acabe, y esta no debe cerrar el canal de la nueva.
     */
    @Volatile private var vigente: Any? = null

    // Si alguien va tan lento que se llena, se pierden los más viejos: el sondeo lento lo arregla después.
    private val _cambios = MutableSharedFlow<EventoLan>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Lo que ha cambiado en la caja, y [TODO] al abrir o reabrir. */
    val cambios: SharedFlow<EventoLan> = _cambios.asSharedFlow()

    /** Bucle: conecta y reintenta tras cada corte. Termina al cancelarlo o al perder la sesión. */
    suspend fun ejecutar() {
        val esta = Any()
        vigente = esta
        try {
            coroutineScope {
                val busqueda = Busqueda(this)
                // Al terminar el bucle no se espera a la búsqueda: ya no le interesa a nadie.
                try {
                    reconectar(esta, busqueda)
                } finally {
                    busqueda.parar()
                }
            }
        } finally {
            if (vigente === esta) {
                marcar(esta, false)
                Log.d(ETIQUETA, "Cerrado")
            }
        }
    }

    /** Conecta y reintenta hasta perder la sesión. Los errores de la red no salen de aquí. */
    private suspend fun reconectar(esta: Any, busqueda: Busqueda) {
        var fallos = 0
        var sinAbrir = 0
        while (true) {
            var abrio = false
            val corte = try {
                val alAbrir = {
                    abrio = true
                    fallos = 0
                    sinAbrir = 0
                    // La dirección guardada ha vuelto: ya no hace falta buscar.
                    busqueda.parar()
                }
                if (leer(esta, alAbrir)) return
                "fin del flujo"
            } catch (e: ErrorComandera) {
                // REVOCADO y SESION ya los ha avisado `sr.escuchar`.
                if (e.tipo == TipoErrorComandera.SESION || e.tipo == TipoErrorComandera.REVOCADO) return
                e.tipo.name
            } catch (e: ErrorCuenta) {
                // Sin sesión en este móvil: no hay nada que escuchar.
                return
            } catch (e: CancellationException) {
                // Si no nos cancelan a nosotros, es el cliente HTTP que se cierra por debajo: un corte más.
                currentCoroutineContext().ensureActive()
                "cliente cerrado"
            }
            marcar(esta, false)
            if (!abrio) sinAbrir++
            val espera = ESPERAS_MS.getOrElse(fallos) { ESPERA_FINAL_MS }
            fallos++
            Log.d(ETIQUETA, "Cortado ($corte): se reintenta en $espera ms")
            // Una dirección nueva empieza de cero: sus reintentos y sus dos intentos antes de volver a buscar.
            if (esperarOEncontrar(espera, busqueda, sinAbrir >= FALLOS_PARA_BUSCAR)) {
                Log.d(ETIQUETA, "Dirección nueva: se reconecta sin esperar")
                fallos = 0
                sinAbrir = 0
            }
        }
    }

    /**
     * Espera [ms], o menos si la búsqueda encuentra la caja: true en ese caso. La búsqueda va junto a los
     * reintentos; lo que encuentre durante un intento se recoge aquí, al acabar este.
     */
    private suspend fun esperarOEncontrar(ms: Long, busqueda: Busqueda, hayQueBuscar: Boolean): Boolean {
        if (busqueda.encontrada.tryReceive().isSuccess) return true
        if (hayQueBuscar) busqueda.lanzar()
        return coroutineScope {
            // [runCatching]: una espera que lanza sale por el `select` y no como el fallo de una hija.
            val espera = async(start = CoroutineStart.UNDISPATCHED) { runCatching { esperar(ms) } }
            select {
                busqueda.encontrada.onReceive {
                    espera.cancel()
                    true
                }
                espera.onAwait {
                    it.getOrThrow()
                    false
                }
            }
        }
    }

    /** Como mucho una a la vez. Vive en el ámbito de la ejecución y sus fallos no la afectan. */
    private inner class Busqueda(private val alcance: CoroutineScope) {
        val encontrada = Channel<Unit>(Channel.CONFLATED)
        private var trabajo: Job? = null

        fun lanzar() {
            val b = buscar ?: return
            if (trabajo?.isActive == true) return
            trabajo = alcance.launch(start = CoroutineStart.UNDISPATCHED) {
                val cambio = try {
                    b()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(ETIQUETA, "La búsqueda ha fallado: ${e.javaClass.simpleName}")
                    false
                }
                if (cambio) encontrada.trySend(Unit)
            }
        }

        fun parar() {
            trabajo?.cancel()
            encontrada.tryReceive()
        }
    }

    /**
     * Lee el canal hasta que se corta; true si la caja ha dicho que la sesión ya no vale.
     * Se recoge dentro de `sr.escuchar`: el flujo es frío y sus errores solo salen al recogerlo.
     *
     * Ya abierto, una llamada que deja de ir bien corta el canal: un corte silencioso no se nota aquí
     * hasta `CANAL_MUERTO_MS`, y mientras tanto parecería que hay caja. Si la caja sigue viva, se
     * reabre en 1 s, dentro del margen de la banda. Corta solo el paso de bien a mal: si las lecturas
     * fallan con el canal sano, cortar en cada fallo daría un bucle de reabrir, releer y volver a cortar.
     */
    private suspend fun leer(esta: Any, alAbrir: () -> Unit): Boolean {
        var sesionPerdida = false
        sr.escuchar { s ->
            coroutineScope {
                var vigia: Job? = null
                eventos(s).takeWhile { e ->
                    when (e) {
                        ABIERTO -> {
                            // Antes de pedir releer: si esa lectura ya falla, también cuenta.
                            vigia = launch(start = CoroutineStart.UNDISPATCHED) {
                                sr.ultimaLlamadaBien.drop(1).first { !it }
                                throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
                            }
                            marcar(esta, true)
                            alAbrir()
                            Log.d(ETIQUETA, "Abierto")
                            _cambios.tryEmit(TODO)
                        }
                        EventoLan(EventoLan.SESION) -> sesionPerdida = true
                        else -> _cambios.tryEmit(e)
                    }
                    !sesionPerdida
                }.collect()
                vigia?.cancel()
            }
        }
        if (sesionPerdida) sr.alPerder(ErrorComandera(TipoErrorComandera.SESION, "Vuelve a entrar con tu PIN"))
        return sesionPerdida
    }

    private fun marcar(esta: Any, valor: Boolean) {
        if (vigente === esta) _abierto.value = valor
    }

    companion object {
        val TODO = EventoLan("todo")
        val ESPERAS_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L)
        const val ESPERA_FINAL_MS = 15_000L
    }
}
