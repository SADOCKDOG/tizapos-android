package es.laterraza.tpv.application.apagado

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.domain.apagado.Apagon
import es.laterraza.tpv.domain.apagado.EstadoBateria
import es.laterraza.tpv.domain.apagado.Senal
import es.laterraza.tpv.domain.apagado.apagonDesde
import es.laterraza.tpv.domain.cuenta.Actor
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

/** La última señal de vida de la caja, guardada fuera de la base. */
interface AlmacenSenal {
    fun leer(): Senal?
    fun guardar(senal: Senal)
}

/** Lo que Android sabe del arranque de la tablet. */
interface DatosDeArranque {
    /** Número de arranque, distinto tras cada reinicio; `null` si no se puede saber. */
    fun numero(): Int?

    /** Hora (milisegundos) a la que se encendió la tablet, según su reloj de ahora. */
    fun encendida(): Long
}

/** La batería de la tablet. */
interface Bateria {
    /** El estado de ahora y sus cambios; `null` cuando Android no da el dato. */
    fun observar(): Flow<EstadoBateria?>
}

/** Quien firma en el Registro lo que apunta la caja sola. */
const val EMPLEADO_CAJA = "caja"

/** Lo que se espera antes de apuntar un apagado, para que la tablet ajuste su hora. */
const val ESPERA_APUNTE_MS = 60_000L

/** Cada cuánto se guarda la señal de vida. */
const val CADA_SENAL_MS = 60_000L

/** La tablet de la caja: el dispositivo que firma el apunte y la entidad sobre la que va. */
private const val TABLET_CAJA = "core"

private const val ULTIMA_SENAL = "ultimaSenal"
private const val ENCENDIDA = "encendida"

/** El apagado que llevan los datos de un [TipoEvento.CAJA_APAGADA], o `null` si falta una hora o no es un número. */
fun apagonDeDatos(datos: Map<String, String>): Apagon? {
    val ultimaSenal = datos[ULTIMA_SENAL]?.toLongOrNull() ?: return null
    val encendida = datos[ENCENDIDA]?.toLongOrNull() ?: return null
    return Apagon(ultimaSenal, encendida)
}

/**
 * Deja constancia de que la caja sigue en marcha y, tras un reinicio de la tablet, apunta en el Registro cuánto
 * estuvo apagada. Es una sola: quien la pone en marcha ([vigilar]) y quien recibe el aviso de apagado ([senalar])
 * comparten el saber si el apunte pendiente ya está resuelto, cada uno desde su hilo.
 */
@Singleton
class VigiaApagado @Inject constructor(
    private val almacen: AlmacenSenal,
    private val arranque: DatosDeArranque,
    private val tx: Transaccion,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    /**
     * El número de arranque con el que se guardan las señales; `null` mientras quede un apunte por resolver.
     * Hasta entonces la señal guardada es la de antes del apagado y no se puede pisar.
     */
    @Volatile private var arranqueResuelto: Int? = null

    private val cerrojo = Any()

    /**
     * No vuelve mientras no se cancele. Si la tablet se ha reiniciado desde la última señal, espera
     * [ESPERA_APUNTE_MS] y apunta el apagado; después guarda una señal cada [CADA_SENAL_MS]. Un fallo no la para:
     * se pasa a [alFallar] y se reintenta en el siguiente ciclo. Sin número de arranque no guarda ni apunta nada.
     */
    suspend fun vigilar(alFallar: (Exception) -> Unit) {
        val numero = arranque.numero() ?: awaitCancellation()
        var yaEsperado = false
        while (true) {
            aguantando(alFallar) {
                if (arranqueResuelto == null) {
                    val anterior = almacen.leer()
                    if (anterior != null && anterior.arranque != numero) {
                        if (!yaEsperado) {
                            delay(ESPERA_APUNTE_MS)
                            yaEsperado = true
                        }
                        // La hora de encendido se pide ahora: la de la tablet puede haberse ajustado en la espera.
                        apagonDesde(anterior, numero, arranque.encendida())?.let { apuntar(it) }
                    }
                    arranqueResuelto = numero
                }
                guardar(numero)
            }
            delay(CADA_SENAL_MS)
        }
    }

    /**
     * Guarda una señal ahora (Android avisa de que la tablet se apaga). No hace nada hasta que [vigilar] haya
     * resuelto el apunte pendiente. Nunca lanza por un fallo al guardar: se pasa a [alFallar].
     */
    fun senalar(alFallar: (Exception) -> Unit) {
        val numero = arranqueResuelto ?: return
        aguantando(alFallar) { guardar(numero) }
    }

    /** La hora se lee con el cerrojo puesto: así una señal más antigua no pisa a otra más nueva. */
    private fun guardar(numero: Int) = synchronized(cerrojo) { almacen.guardar(Senal(reloj.ahora(), numero)) }

    private suspend fun apuntar(apagon: Apagon) = tx.ejecutar {
        val datos = mapOf(ULTIMA_SENAL to apagon.ultimaSenal.toString(), ENCENDIDA to apagon.encendida.toString())
        auditoria.registrar(
            nuevoEvento(
                ids, reloj.ahora(), Actor(EMPLEADO_CAJA, TABLET_CAJA),
                TipoEvento.CAJA_APAGADA, TipoEntidad.TABLET, TABLET_CAJA, datos,
            ),
        )
    }

    private inline fun aguantando(alFallar: (Exception) -> Unit, bloque: () -> Unit) {
        try {
            bloque()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            alFallar(e)
        }
    }
}
