package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Los maestros de la clasificación del stock y el detalle del consumo (versión 18). Ninguno se borra: la baja es
// lógica (`is_active = 0`). Los productos de stock los referencian por id sin clave foránea (ver `StockProductEntity`).

/** Familia de un producto de stock (Cervezas, Vinos, Huerta…). Distinta de las familias de la carta. */
@Entity(tableName = "stock_families")
data class StockFamilyEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

/** Proveedor habitual de un producto de stock. Sin sembrar: lo da de alta el encargado. */
@Entity(tableName = "suppliers")
data class SupplierEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

/** Ubicación de un producto de stock (Almacén, Cámara, Congelador, Barra). */
@Entity(tableName = "locations")
data class LocationEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

/**
 * Lo que un movimiento consumió, producto a producto (versión 18): de qué venta o línea de pedido, de qué formato
 * y cuánto, con el coste unitario de ese momento. Solo se inserta.
 */
@Entity(
    tableName = "stock_movement_details",
    foreignKeys = [
        ForeignKey(
            entity = StockMovementEntity::class,
            parentColumns = ["id"],
            childColumns = ["movement_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
        ForeignKey(
            entity = StockProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["stock_product_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [
        Index(value = ["movement_id"]),
        Index(value = ["sale_line_id"]),
        Index(value = ["order_line_id"]),
        Index(value = ["stock_product_id"]),
    ],
)
data class StockMovementDetailEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "movement_id") val movementId: String,
    @ColumnInfo(name = "sale_line_id") val saleLineId: String?,
    @ColumnInfo(name = "order_line_id") val orderLineId: String?,
    @ColumnInfo(name = "format_id") val formatId: String?,
    @ColumnInfo(name = "stock_product_id") val stockProductId: String,
    @ColumnInfo(name = "qty_milli") val qtyMilli: Long,
    @ColumnInfo(name = "unit_cost_cents") val unitCostCents: Long?,
)
