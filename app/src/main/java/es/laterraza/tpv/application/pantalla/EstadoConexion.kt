package es.laterraza.tpv.application.pantalla

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest

/** Lo que se perdona: un corte corto del Wi-Fi no enseña nada. */
private const val MARGEN_MS = 3_000L

/** Lo que dura «buscando» tras el margen: 15 s en total hasta «sin conexión». */
private const val HASTA_SIN_CONEXION_MS = 12_000L

/** La conexión con la caja que se enseña, la misma para la Sala y la Cuenta (spec de la entrega 4, §6). */
enum class EstadoConexion { CONECTADO, BUSCANDO, SIN_CONEXION }

/** De si hay conexión al estado que se enseña: 3 s de margen y 15 s hasta «sin conexión». */
@OptIn(ExperimentalCoroutinesApi::class)
fun estadoConexion(hayConexion: Flow<Boolean>): Flow<EstadoConexion> = hayConexion.distinctUntilChanged().transformLatest { hay ->
    emit(EstadoConexion.CONECTADO)
    if (!hay) {
        delay(MARGEN_MS)
        emit(EstadoConexion.BUSCANDO)
        delay(HASTA_SIN_CONEXION_MS)
        emit(EstadoConexion.SIN_CONEXION)
    }
}
