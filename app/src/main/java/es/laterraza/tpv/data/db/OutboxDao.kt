package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

// Fichero aparte a propósito: la outbox es una cola técnica y es el único DAO
// que borra filas. SinBorradosTest revisa todos los demás.

/**
 * Cola de salida.
 */
@Dao
interface OutboxDao {

    /**
     * Lo que toca reintentar ahora, en orden de creación.
     *
     * `next_attempt_ts <= :now` es lo que hace funcionar el retroceso exponencial:
     * una fila que falló queda fechada en el futuro y el worker no la mira hasta
     * que le toca, sin ningún temporizador en memoria.
     */
    @Query("SELECT * FROM outbox WHERE next_attempt_ts <= :now ORDER BY created_ts ASC")
    suspend fun dueForSync(now: Long): List<OutboxEntity>

    @Query("SELECT COUNT(*) FROM outbox")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM outbox WHERE entity_type = :type")
    suspend fun countByType(type: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: OutboxEntity)

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE outbox SET attempts = attempts + 1, next_attempt_ts = :nextAttempt, last_error = :error WHERE id = :id")
    suspend fun markFailed(id: String, nextAttempt: Long, error: String?)

    /** Filas oldest-first para no acumular indefinidamente. */
    @Query("DELETE FROM outbox WHERE id IN (SELECT id FROM outbox ORDER BY created_ts ASC LIMIT :limit)")
    suspend fun deleteOldest(limit: Int)
}
