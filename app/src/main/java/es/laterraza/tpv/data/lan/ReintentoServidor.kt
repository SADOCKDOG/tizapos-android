package es.laterraza.tpv.data.lan

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Esperas entre intentos de levantar el servidor: 5 s, 15 s y 30 s; después, cada 60 s. */
val ESPERAS_SERVIDOR_MS = listOf(5_000L, 15_000L, 30_000L)
const val ESPERA_SERVIDOR_FINAL_MS = 60_000L

/**
 * Llama a [arrancar] hasta que lo consigue (spec §6.3: si no se levanta, se
 * reintenta; la caída posterior no se vigila todavía). Cada fallo se comunica a [alFallar] y, tras esperar, se
 * reintenta. Solo termina al arrancar o al cancelarse la corrutina.
 */
suspend fun arrancarConReintentos(
    esperar: suspend (Long) -> Unit = { delay(it) },
    alFallar: (Throwable) -> Unit,
    arrancar: () -> Unit,
) {
    var intento = 0
    while (true) {
        try {
            arrancar()
            return
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            alFallar(e)
        }
        esperar(ESPERAS_SERVIDOR_MS.getOrElse(intento) { ESPERA_SERVIDOR_FINAL_MS })
        intento++
    }
}
