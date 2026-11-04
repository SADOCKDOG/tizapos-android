package es.laterraza.tpv.application

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** La hora de ahora y luego una vez por minuto, para recalcular la franja y los agotados. */
fun cadaMinuto(reloj: Clock): Flow<Long> = flow {
    while (true) {
        emit(reloj.ahora())
        delay(60_000L - reloj.ahora() % 60_000L)
    }
}
