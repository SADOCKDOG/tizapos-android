package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * Auditoría: añadir y leer. Ni `@Update` ni borrados, a propósito; la única excepción es [replacePayload], que usa
 * `AuditLog.quitarDatosPersonales` para anonimizar a un cliente.
 */
@Dao
interface AuditDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(event: AuditEventEntity)

    @Query("SELECT * FROM audit_events ORDER BY ts DESC, rowid DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<AuditEventEntity>

    @Query("SELECT * FROM audit_events WHERE entity_type = :entityType AND entity_id = :entityId ORDER BY ts, rowid")
    suspend fun eventsOf(entityType: String, entityId: String): List<AuditEventEntity>

    /** Solo para quitar datos personales de un evento: id, fecha, autor y tipo no cambian. */
    @Query("UPDATE audit_events SET payload_json = :payloadJson WHERE id = :id")
    suspend fun replacePayload(id: String, payloadJson: String)

    @Query("SELECT COUNT(*) FROM audit_events WHERE kind = :kind")
    suspend fun countByKind(kind: String): Int
}
