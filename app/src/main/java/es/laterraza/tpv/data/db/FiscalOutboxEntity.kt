package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "fiscal_outbox",
    foreignKeys = [
        ForeignKey(
            entity = FiscalRecordEntity::class,
            parentColumns = ["id"],
            childColumns = ["record_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [
        Index(value = ["record_id"], unique = true),
        Index(value = ["state", "next_attempt_ts"]),
    ],
)
data class FiscalOutboxEntity(
    @PrimaryKey @ColumnInfo(name = "record_id") val recordId: String,
    @ColumnInfo(name = "state") val state: String,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "next_attempt_ts") val nextAttemptTs: Long,
    @ColumnInfo(name = "attempts") val attempts: Int = 0,
    @ColumnInfo(name = "lease_token") val leaseToken: String? = null,
    @ColumnInfo(name = "lease_until_ts") val leaseUntilTs: Long? = null,
    @ColumnInfo(name = "last_error") val lastError: String? = null,
)
