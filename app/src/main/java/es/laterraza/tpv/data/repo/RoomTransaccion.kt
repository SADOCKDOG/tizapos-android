package es.laterraza.tpv.data.repo

import androidx.room.withTransaction
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.data.db.PosDatabase
import javax.inject.Inject

/**
 * Transacción de Room. Si dentro ya hay otra abierta, Room la reutiliza: los
 * repositorios pueden abrir la suya sin romper la del caso de uso.
 */
class RoomTransaccion @Inject constructor(private val db: PosDatabase) : Transaccion {
    override suspend fun <T> ejecutar(bloque: suspend () -> T): T = db.withTransaction { bloque() }
}
