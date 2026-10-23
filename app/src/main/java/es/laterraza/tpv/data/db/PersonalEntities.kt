package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Comanderas emparejadas (versión 8). Solo el SHA-256 del token: el token en claro vive en el móvil. */
@Entity(tableName = "devices", indices = [Index(value = ["token_hash"], unique = true)])
data class DeviceEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "default_employee_id") val defaultEmployeeId: String,
    @ColumnInfo(name = "token_hash") val tokenHash: String,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "last_seen_ts") val lastSeenTs: Long? = null,
    @ColumnInfo(name = "revoked_ts") val revokedTs: Long? = null,
)
