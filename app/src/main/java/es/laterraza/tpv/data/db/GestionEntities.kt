package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Gestión de la carta. Ver la especificación de la gestión de la carta, §6.3.

/** Franja del calendario. [daysMask]: lunes en el bit 0. [isDefault]: Fuera de servicio. */
@Entity(tableName = "service_slots")
data class ServiceSlotEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "days_mask") val daysMask: Int,
    @ColumnInfo(name = "start_min") val startMin: Int,
    @ColumnInfo(name = "end_min") val endMin: Int,
    @ColumnInfo(name = "has_kitchen") val hasKitchen: Boolean,
    @ColumnInfo(name = "is_default") val isDefault: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
)

/** Plato no disponible en una franja. Con [isActive] falso ya vuelve a estarlo: la fila no se borra. */
@Entity(tableName = "slot_unavailable", primaryKeys = ["slot_id", "product_id"])
data class SlotUnavailableEntity(
    @ColumnInfo(name = "slot_id") val slotId: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "is_active") val isActive: Boolean,
)

/** Plato agotado hasta [untilTs]. Al desmarcarlo se rellenan [clearedTs] y [clearedBy]. */
@Entity(
    tableName = "sold_out",
    indices = [Index(value = ["product_id"]), Index(value = ["until_ts"])],
)
data class SoldOutEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "from_ts") val fromTs: Long,
    @ColumnInfo(name = "until_ts") val untilTs: Long,
    @ColumnInfo(name = "marked_by") val markedBy: String,
    @ColumnInfo(name = "cleared_ts") val clearedTs: Long? = null,
    @ColumnInfo(name = "cleared_by") val clearedBy: String? = null,
)

/** Plato fuera de carta que se ofrece hasta [untilTs]. Al retirarlo se rellenan [clearedTs] y [clearedBy]. */
@Entity(
    tableName = "daily_offers",
    indices = [Index(value = ["product_id"]), Index(value = ["until_ts"])],
)
data class DailyOfferEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "from_ts") val fromTs: Long,
    @ColumnInfo(name = "until_ts") val untilTs: Long,
    @ColumnInfo(name = "marked_by") val markedBy: String,
    @ColumnInfo(name = "cleared_ts") val clearedTs: Long? = null,
    @ColumnInfo(name = "cleared_by") val clearedBy: String? = null,
)

@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey @ColumnInfo(name = "key") val key: String,
    @ColumnInfo(name = "value") val value: String,
)
