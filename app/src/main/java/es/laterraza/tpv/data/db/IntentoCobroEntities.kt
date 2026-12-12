package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Intento de cobro con tarjeta integrado (versión 17). [provider], [status] y [resolution] llevan el `name` de
 * `ProveedorTarjeta`, `EstadoIntento` y `ResolucionIntento`; [clientRef] es el id que mandamos al proveedor (único).
 * Sin claves foráneas, como `card_op_refs`. Sin datos de tarjeta. Solo se inserta y se actualiza: nunca se borra.
 */
@Entity(
    tableName = "card_payment_attempts",
    indices = [
        Index(value = ["order_id", "status"]),
        Index(value = ["client_ref"], unique = true),
    ],
)
data class CardPaymentAttemptEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "order_id") val orderId: String,
    @ColumnInfo(name = "order_version") val orderVersion: Long,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    @ColumnInfo(name = "provider") val provider: String,
    @ColumnInfo(name = "client_ref") val clientRef: String,
    @ColumnInfo(name = "provider_ref") val providerRef: String?,
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "transaction_code") val transactionCode: String?,
    @ColumnInfo(name = "decline_reason") val declineReason: String?,
    @ColumnInfo(name = "resolution") val resolution: String?,
    @ColumnInfo(name = "sale_id") val saleId: String?,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "updated_ts") val updatedTs: Long,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "resolved_by") val resolvedBy: String?,
    @ColumnInfo(name = "invoice_data_json") val invoiceDataJson: String? = null,
)

/** Acceso a los intentos de cobro (versión 17). Solo `INSERT`, `UPDATE` y consultas. */
@Dao
interface CardPaymentAttemptDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(row: CardPaymentAttemptEntity)

    @Update(onConflict = OnConflictStrategy.ABORT)
    suspend fun update(row: CardPaymentAttemptEntity)

    @Query("SELECT * FROM card_payment_attempts WHERE id = :id")
    suspend fun byId(id: String): CardPaymentAttemptEntity?

    @Query("SELECT * FROM card_payment_attempts WHERE order_id = :orderId AND status IN ('IN_PROGRESS', 'UNKNOWN') ORDER BY created_ts DESC, id LIMIT 1")
    suspend fun pendingOf(orderId: String): CardPaymentAttemptEntity?

    @Query("SELECT * FROM card_payment_attempts WHERE status IN ('IN_PROGRESS', 'UNKNOWN') ORDER BY created_ts, id")
    suspend fun pending(): List<CardPaymentAttemptEntity>

    @Query("SELECT * FROM card_payment_attempts WHERE order_id = :orderId ORDER BY created_ts DESC, id LIMIT 1")
    fun latestOf(orderId: String): Flow<CardPaymentAttemptEntity?>

    @Query("SELECT * FROM card_payment_attempts WHERE status = 'APPROVED' AND sale_id IS NULL AND updated_ts >= :sinceTs ORDER BY updated_ts, id")
    suspend fun approvedWithoutSale(sinceTs: Long): List<CardPaymentAttemptEntity>

    @Query("SELECT * FROM card_payment_attempts WHERE status = 'FAILED' AND resolution = 'MANUAL' AND updated_ts >= :sinceTs ORDER BY updated_ts, id")
    suspend fun failedByHand(sinceTs: Long): List<CardPaymentAttemptEntity>

    @Query("SELECT * FROM card_payment_attempts WHERE sale_id IN (:saleIds) ORDER BY created_ts, id")
    suspend fun ofSales(saleIds: List<String>): List<CardPaymentAttemptEntity>
}
