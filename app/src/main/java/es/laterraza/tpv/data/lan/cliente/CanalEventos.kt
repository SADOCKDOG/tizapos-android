package es.laterraza.tpv.data.lan.cliente

import android.util.Log
import es.laterraza.tpv.data.lan.EventoLan
import es.laterraza.tpv.data.lan.JSON_LAN
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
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
import kotlinx.coroutines.flow.takeWhile

private const val ETIQUETA = "CanalEventos"
private const val PREFIJO_DATOS = "data:"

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
 */
class CanalEventos(private val sr: SesionRemota, private val esperar: suspend (Long) -> Unit = { delay(it) }) {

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
        var fallos = 0
        try {
            while (true) {
                val corte = try {
                    if (leer(esta) { fallos = 0 }) return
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
                val espera = ESPERAS_MS.getOrElse(fallos) { ESPERA_FINAL_MS }
                fallos++
                Log.d(ETIQUETA, "Cortado ($corte): se reintenta en $espera ms")
                esperar(espera)
            }
        } finally {
            if (vigente === esta) {
                marcar(esta, false)
                Log.d(ETIQUETA, "Cerrado")
            }
        }
    }

    /**
     * Lee el canal hasta que se corta; true si la caja ha dicho que la sesión ya no vale.
     * Se recoge dentro de `sr.escuchar`: el flujo es frío y sus errores solo salen al recogerlo.
     */
    private suspend fun leer(esta: Any, alAbrir: () -> Unit): Boolean {
        var sesionPerdida = false
        sr.escuchar { s ->
            eventos(s).takeWhile { e ->
                when (e) {
                    ABIERTO -> {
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
