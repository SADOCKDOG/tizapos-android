package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Series de numeración, pagos y auditoría. Ver la especificación, §3.5.

/**
 * Serie de numeración. [nextNumber] se lee y se incrementa dentro de la misma
 * transacción que crea la venta: sin huecos ni duplicados.
 */
@Entity(tableName = "invoice_series")
data class InvoiceSeriesEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "description") val description: String,
    @ColumnInfo(name = "next_number") val nextNumber: Long,
    @ColumnInfo(name = "is_rectifying") val isRectifying: Boolean,
)

/**
 * Pago de una venta. Una venta puede tener varios (pago mixto, fase 4).
 *
 * [method] lleva el `name` de `MetodoPago`. De la tarjeta solo se guardan los
 * 4 últimos dígitos ([cardLast4]), nunca el número completo.
 */
@Entity(
    tableName = "sale_payments",
    foreignKeys = [
        ForeignKey(entity = SaleEntity::class, parentColumns = ["id"], childColumns = ["sale_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["sale_id"])],
)
data class SalePaymentEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "sale_id") val saleId: String,
    @ColumnInfo(name = "method") val method: String,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    /** Efectivo entregado. Invariante: `cashGiven - cashChange == amountCents`. */
    @ColumnInfo(name = "cash_given_cents") val cashGivenCents: Long?,
    @ColumnInfo(name = "cash_change_cents") val cashChangeCents: Long?,
    @ColumnInfo(name = "provider") val provider: String? = null,
    @ColumnInfo(name = "provider_tx_id") val providerTxId: String? = null,
    @ColumnInfo(name = "auth_code") val authCode: String? = null,
    @ColumnInfo(name = "card_last4") val cardLast4: String? = null,
    @ColumnInfo(name = "attempt_id") val attemptId: String? = null,
)

/**
 * Evento de auditoría. Solo se añaden filas: ningún DAO las cambia ni las borra.
 * [payloadJson] guarda los datos del evento (por ejemplo, el precio original de
 * una línea invitada).
 */
@Entity(
    tableName = "audit_events",
    indices = [Index(value = ["entity_type", "entity_id"]), Index(value = ["kind"])],
)
data class AuditEventEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "ts") val ts: Long,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "device_id") val deviceId: String,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id") val entityId: String,
    @ColumnInfo(name = "reason") val reason: String?,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
)
