package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Producto de la carta.
 *
 * Todos los importes son [Long] en céntimos y el IVA es un porcentaje entero.
 * Nunca [Double]: ver `Cents` para el porqué. La conversión a los tipos del
 * dominio ([es.laterraza.tpv.domain.money.Cents], [es.laterraza.tpv.domain.money.VatRate])
 * ocurre en el mapper, nunca aquí.
 *
 * El índice sobre [barcode] permite buscar por lector de códigos en O(log n).
 * Es único porque dos productos con el mismo código es un error de captura que
 * hay que hacer visible, no resolver en silencio.
 *
 * Ver docs/diseno/2026-10-09-terraza-tpv-design.md §6.3
 */
@Entity(
    tableName = "products",
    indices = [Index(value = ["barcode"], unique = true)],
)
data class ProductEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "category")
    val category: String,

    /** Precio de venta al público, IVA incluido, en céntimos. */
    @ColumnInfo(name = "price_cents")
    val priceCents: Long,

    /** Precio de coste en céntimos. Sirve para el margen, no se muestra en el TPV. */
    @ColumnInfo(name = "cost_cents")
    val costCents: Long,

    @ColumnInfo(name = "stock")
    val stock: Int,

    /** Por debajo de esta cantidad el producto salta en el aviso de reposición. */
    @ColumnInfo(name = "min_stock_alert")
    val minStockAlert: Int,

    /** Código de barras EAN/UPC leído por el lector. */
    @ColumnInfo(name = "barcode")
    val barcode: String?,

    /** Código QR propio, si el producto lo tiene. */
    @ColumnInfo(name = "qr_code")
    val qrCode: String?,

    /** Tipo de IVA como porcentaje entero: 21, 10, 4 o 0. */
    @ColumnInfo(name = "vat_rate")
    val vatRate: Int,

    /**
     * Producto archivado. No se borra nunca: las ventas antiguas lo referencian
     * y una fila borrada rompe la integridad del histórico fiscal.
     */
    @ColumnInfo(name = "is_active")
    val isActive: Boolean = true,
)