package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Cuentas, líneas, comandas por puesto y motivos de anulación. Los estados se
// guardan con el `name` del enum del dominio. Ver la especificación, §3.3 y §3.4.

/** Motivo de anulación de la lista cerrada. [consumed]: SI, NO o SEGUN_ESTADO. */
@Entity(tableName = "void_reasons")
data class VoidReasonEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "text") val text: String,
    @ColumnInfo(name = "consumed") val consumed: String,
    @ColumnInfo(name = "requires_note") val requiresNote: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

/**
 * Cuenta de una mesa o de un cliente de barra.
 *
 * [version] suma 1 con cada cambio en la cuenta o en sus líneas; el repositorio
 * la compara antes de escribir. [label] es el nombre de pila o el apodo del
 * cliente de barra y se pone a null al cobrar o anular.
 *
 * [saleId] no tiene clave foránea: la venta apunta a la cuenta con
 * `sales.order_id`, y dos claves foráneas cruzadas obligarían a insertar en un
 * orden imposible.
 */
@Entity(
    tableName = "orders",
    foreignKeys = [
        ForeignKey(entity = TableEntity::class, parentColumns = ["id"], childColumns = ["table_id"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = DiningAreaEntity::class, parentColumns = ["id"], childColumns = ["area_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [
        Index(value = ["table_id"]),
        Index(value = ["area_id"]),
        Index(value = ["status"]),
    ],
)
data class OrderEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    /** MESA o BARRA. */
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "table_id") val tableId: String?,
    @ColumnInfo(name = "area_id") val areaId: String,
    @ColumnInfo(name = "label") val label: String?,
    @ColumnInfo(name = "guests") val guests: Int?,
    /** ABIERTA, PRECUENTA, COBRADA o ANULADA. */
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "version") val version: Long,
    @ColumnInfo(name = "opened_ts") val openedTs: Long,
    @ColumnInfo(name = "opened_by_employee_id") val openedByEmployeeId: String,
    @ColumnInfo(name = "opened_by_device_id") val openedByDeviceId: String,
    @ColumnInfo(name = "first_sent_ts") val firstSentTs: Long?,
    @ColumnInfo(name = "precheck_ts") val precheckTs: Long?,
    @ColumnInfo(name = "closed_ts") val closedTs: Long?,
    @ColumnInfo(name = "sale_id") val saleId: String?,
    @ColumnInfo(name = "void_reason_id") val voidReasonId: String?,
    @ColumnInfo(name = "void_note") val voidNote: String?,
    @ColumnInfo(name = "voided_by_employee_id") val voidedByEmployeeId: String?,
    /** Nombre de la mesa al abrir; se actualiza solo mientras la cuenta está abierta. Nulo en barra. */
    @ColumnInfo(name = "table_name") val tableName: String? = null,
)

/**
 * Línea de una cuenta. Nombre, formato, precio, coste e IVA son instantáneas:
 * si la carta cambia después, lo pedido no cambia. Por eso [productId] y
 * [formatId] no tienen clave foránea.
 *
 * Nunca se borra: una línea anulada se queda con su motivo, su nota, quién y
 * cuándo.
 */
@Entity(
    tableName = "order_lines",
    foreignKeys = [
        ForeignKey(entity = OrderEntity::class, parentColumns = ["id"], childColumns = ["order_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["order_id"]), Index(value = ["status"])],
)
data class OrderLineEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "order_id") val orderId: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "format_id") val formatId: String,
    @ColumnInfo(name = "name_snapshot") val nameSnapshot: String,
    @ColumnInfo(name = "format_name_snapshot") val formatNameSnapshot: String,
    @ColumnInfo(name = "qty") val qty: Int,
    @ColumnInfo(name = "unit_price_cents") val unitPriceCents: Long,
    @ColumnInfo(name = "unit_cost_cents") val unitCostCents: Long?,
    @ColumnInfo(name = "vat_rate") val vatRate: Int,
    @ColumnInfo(name = "notes") val notes: String?,
    @ColumnInfo(name = "course_id") val courseId: String,
    @ColumnInfo(name = "station_id") val stationId: String,
    @ColumnInfo(name = "is_invitation") val isInvitation: Boolean,
    @ColumnInfo(name = "invitation_reason") val invitationReason: String?,
    /** PENDIENTE, EN_ESPERA, MARCHADA, SERVIDA o ANULADA. */
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "created_by_employee_id") val createdByEmployeeId: String,
    @ColumnInfo(name = "created_by_device_id") val createdByDeviceId: String,
    @ColumnInfo(name = "sent_ts") val sentTs: Long?,
    @ColumnInfo(name = "fired_ts") val firedTs: Long?,
    @ColumnInfo(name = "voided_ts") val voidedTs: Long?,
    @ColumnInfo(name = "void_reason_id") val voidReasonId: String?,
    @ColumnInfo(name = "void_note") val voidNote: String?,
    @ColumnInfo(name = "voided_by_employee_id") val voidedByEmployeeId: String?,
    @ColumnInfo(name = "family_id") val familyId: String? = null,
    @ColumnInfo(name = "family_name_snapshot") val familyNameSnapshot: String? = null,
    @ColumnInfo(name = "format_name_id") val formatNameId: String? = null,
)

/**
 * Comanda, marcha o anulación para un puesto. [seq] es correlativo por puesto y
 * día. En la fase 1 se guarda sin imprimir; [printedTs] lo rellenará la fase 2.
 */
@Entity(
    tableName = "station_tickets",
    foreignKeys = [
        ForeignKey(entity = OrderEntity::class, parentColumns = ["id"], childColumns = ["order_id"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = PrepStationEntity::class, parentColumns = ["id"], childColumns = ["station_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["order_id"]), Index(value = ["station_id", "created_ts"])],
)
data class StationTicketEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "order_id") val orderId: String,
    @ColumnInfo(name = "station_id") val stationId: String,
    /** COMANDA, MARCHA o ANULACION. */
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "seq") val seq: Int,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "created_by_employee_id") val createdByEmployeeId: String,
    @ColumnInfo(name = "printed_ts") val printedTs: Long? = null,
)

@Entity(
    tableName = "station_ticket_lines",
    primaryKeys = ["station_ticket_id", "order_line_id"],
    foreignKeys = [
        ForeignKey(entity = StationTicketEntity::class, parentColumns = ["id"], childColumns = ["station_ticket_id"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = OrderLineEntity::class, parentColumns = ["id"], childColumns = ["order_line_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["order_line_id"])],
)
data class StationTicketLineEntity(
    @ColumnInfo(name = "station_ticket_id") val stationTicketId: String,
    @ColumnInfo(name = "order_line_id") val orderLineId: String,
    @ColumnInfo(name = "qty") val qty: Int,
    @ColumnInfo(name = "notes") val notes: String?,
)
