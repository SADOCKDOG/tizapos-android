package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Línea de venta: un producto en una cantidad, dentro de una venta.
 *
 * **Por qué guardamos el nombre y el precio en vez de referenciar solo el
 * producto.** Es una instantánea, no una redundancia. Si mañana sube el precio
 * del café, los tickets ya emitidos deben seguir diciendo lo que el cliente pagó
 * ese día. Guardar solo `product_id` haría que el histórico se reescribiera solo,
 * y el histórico fiscal no puede cambiar porque alguien editó la carta.
 *
 * Lo mismo con [vatRate]: el tipo de IVA se congela en la línea. Un producto que
 * hoy es del 21 % y mañana del 10 % no debe alterar los tickets anteriores.
 *
 * **Por qué esto es una tabla y no un JSON.** El prototipo serializaba las líneas
 * dentro de la venta. Con eso, "¿cuánto se vendió de la cerveza X este mes?"
 * obliga a leer y parsear todas las ventas en memoria. Con la tabla es un
 * `GROUP BY` sobre un índice. Ver §6.3 del diseño.
 *
 * Los índices cubren las dos preguntas que se hacen siempre: qué se vendió de un
 * producto ([productId]) y qué pasó en una venta concreta ([saleId]).
 *
 * Ver docs/diseno/2026-10-09-terraza-tpv-design.md §6.3
 */
@Entity(
    tableName = "sale_lines",
    foreignKeys = [
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["sale_id"],
            // NO_ACTION y no CASCADE: una venta no se borra, y si alguien lo intentara la base tiene que impedirlo, no llevarse las líneas con ella.
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [
        Index(value = ["sale_id"]),
        Index(value = ["product_id"]),
    ],
)
data class SaleLineEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "sale_id")
    val saleId: String,

    /** Referencia informativa. La venta no depende de que el producto exista. */
    @ColumnInfo(name = "product_id")
    val productId: String,

    @ColumnInfo(name = "format_id")
    val formatId: String,

    /** Instantánea del nombre en el momento de la venta. */
    @ColumnInfo(name = "name_snapshot")
    val nameSnapshot: String,

    /** Instantánea del formato: "Tapa", "Ración". */
    @ColumnInfo(name = "format_name_snapshot")
    val formatNameSnapshot: String,

    @ColumnInfo(name = "qty")
    val quantity: Int,

    /** Precio unitario con IVA incluido, en céntimos, en el momento de la venta. */
    @ColumnInfo(name = "unit_price_cents")
    val unitPriceCents: Long,

    /** Coste unitario, si se conocía. Sirve para el margen; nunca sale en el ticket. */
    @ColumnInfo(name = "unit_cost_cents")
    val unitCostCents: Long?,

    /** Descuento en porcentaje entero sobre la línea. 0 si no hay. */
    @ColumnInfo(name = "discount_pct")
    val discountPercent: Int,

    /** Tipo de IVA congelado en el momento de la venta. */
    @ColumnInfo(name = "vat_rate")
    val vatRate: Int,

    /** Total de la línea con descuento e IVA incluidos, en céntimos. */
    @ColumnInfo(name = "line_total_cents")
    val lineTotalCents: Long,

    /** Línea invitada: precio 0. El precio original está en `audit_events`. */
    @ColumnInfo(name = "is_invitation")
    val isInvitation: Boolean,

    /** Familia y maestro del formato al vender; null en ventas anteriores a la versión 3. */
    @ColumnInfo(name = "family_id")
    val familyId: String? = null,

    @ColumnInfo(name = "family_name_snapshot")
    val familyNameSnapshot: String? = null,

    @ColumnInfo(name = "format_name_id")
    val formatNameId: String? = null,
)