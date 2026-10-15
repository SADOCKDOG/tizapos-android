package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/** Auditoría: solo añadir y leer. Ni `@Update` ni borrados, a propósito. */
@Dao
interface AuditDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(event: AuditEventEntity)

    @Query("SELECT * FROM audit_events ORDER BY ts DESC, rowid DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<AuditEventEntity>

    @Query("SELECT * FROM audit_events WHERE entity_type = :entityType AND entity_id = :entityId ORDER BY ts, rowid")
    suspend fun eventsOf(entityType: String, entityId: String): List<AuditEventEntity>

    @Query("SELECT COUNT(*) FROM audit_events WHERE kind = :kind")
    suspend fun countByKind(kind: String): Int
}
