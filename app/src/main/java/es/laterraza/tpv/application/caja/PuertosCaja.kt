package es.laterraza.tpv.application.caja

import es.laterraza.tpv.domain.caja.Cierre
import es.laterraza.tpv.domain.caja.Movimiento
import es.laterraza.tpv.domain.caja.Turno
import kotlinx.coroutines.flow.Flow

/** Turnos de caja con sus movimientos, recuento y Z (fase 4). Un turno cerrado no se modifica. */
interface TurnosRepository {
    fun observarAbierto(): Flow<Turno?>
    suspend fun abierto(): Turno?

    /** false si ya hay uno abierto. */
    suspend fun abrir(turno: Turno): Boolean
    suspend fun registrarMovimiento(m: Movimiento)
    suspend fun movimientos(turnoId: String): List<Movimiento>

    /** Guarda cierre, recuento y Z; falla si el turno ya está cerrado. Se llama dentro de una transacción. */
    suspend fun cerrar(turnoId: String, cierre: Cierre, resumenJson: String)
    suspend fun siguienteNumeroZ(): Int
    suspend fun turno(id: String): Turno?
    fun observarCerrados(limite: Int = 100): Flow<List<Turno>>
    suspend fun resumenGuardado(turnoId: String): String?
}
