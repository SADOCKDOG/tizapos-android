package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Un producto del almacén (versión 13). La baja es lógica ([isActive] = 0): el producto y su libro no se
 * borran nunca.
 *
 * [unit] lleva el `name` de `UnidadStock` (`UD`, `KG` o `L`) y no cambia tras el alta. [costCents] es el
 * coste por unidad (€/ud, €/kg o €/L) y [minMilli] el mínimo opcional, en milésimas. No hay columna de
 * existencias: son la suma de `stock_movements`.
 *
 * Versión 18: [familyId], [supplierId] y [locationId] apuntan a `stock_families`, `suppliers` y `locations` sin clave
 * foránea (null en los anteriores) y [kind] es el `name` del tipo de artículo (`MATERIA_PRIMA`, `ELABORACION_PROPIA`
 * o `MERCANCIA`).
 */
@Entity(
    tableName = "stock_products",
    indices = [Index(value = ["family_id"]), Index(value = ["supplier_id"]), Index(value = ["location_id"])],
)
data class StockProductEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "unit") val unit: String,
    @ColumnInfo(name = "cost_cents") val costCents: Long,
    @ColumnInfo(name = "min_milli") val minMilli: Long?,
    @ColumnInfo(name = "is_active") val isActive: Boolean,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "family_id") val familyId: String? = null,
    @ColumnInfo(name = "kind", defaultValue = "'MATERIA_PRIMA'") val kind: String = "MATERIA_PRIMA",
    @ColumnInfo(name = "supplier_id") val supplierId: String? = null,
    @ColumnInfo(name = "location_id") val locationId: String? = null,
)

/**
 * Un apunte del libro de un producto (versión 13). Solo se inserta: nada se edita ni se borra.
 *
 * [businessDate] es la jornada de negocio, ISO `yyyy-MM-dd`. [kind] y [reason] llevan los `name` de
 * `TipoMovimientoStock` y `MotivoCorreccionStock`; [kind] queda abierto a los tipos de entregas siguientes.
 * [qtyMilli] lleva signo. [unitCostCents] va en todos los movimientos nuevos (0 si no se sabe); en las ventas y
 * correcciones anteriores al coste medio (0.6.0) es null. [reason] y [note], en las correcciones. [byId] es el empleado
 * que lo apuntó. [saleId] (versión 14) es la venta de un movimiento `VENTA`; en los demás, null.
 *
 * Versión 15: [kind] admite también `MERMA` y `RECUENTO`. [reason] lleva el `name` de `MotivoCorreccionStock` en
 * `CORRECCION` y el de `MotivoMermaStock` en `MERMA`. [countId] es el recuento de un `RECUENTO`; [voidReasonId], el
 * motivo de anulación y [orderId], la cuenta, en una merma automática. Los tres, null en el resto.
 */
@Entity(
    tableName = "stock_movements",
    foreignKeys = [
        ForeignKey(
            entity = StockProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["product_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [Index(value = ["product_id"]), Index(value = ["business_date"]), Index(value = ["sale_id"])],
)
data class StockMovementEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "ts") val ts: Long,
    @ColumnInfo(name = "business_date") val businessDate: String,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "qty_milli") val qtyMilli: Long,
    @ColumnInfo(name = "unit_cost_cents") val unitCostCents: Long?,
    @ColumnInfo(name = "reason") val reason: String?,
    @ColumnInfo(name = "note") val note: String?,
    @ColumnInfo(name = "by_id") val byId: String,
    @ColumnInfo(name = "sale_id") val saleId: String? = null,
    @ColumnInfo(name = "count_id") val countId: String? = null,
    @ColumnInfo(name = "void_reason_id") val voidReasonId: String? = null,
    @ColumnInfo(name = "order_id") val orderId: String? = null,
)

/** Último apunte de un producto: la fila de [StockMovementDao.lastTsOf]. */
data class StockLastTs(
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "last_ts") val lastTs: Long,
)

/**
 * Un movimiento de los que hay que recorrer para saber el coste medio de su producto: su tipo, cantidad y coste, las
 * existencias que había antes de él ([beforeMilli]) y las de ahora, con todo el libro ([stockMilli]).
 */
data class StockCostStep(
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "qty_milli") val qtyMilli: Long,
    @ColumnInfo(name = "unit_cost_cents") val unitCostCents: Long?,
    @ColumnInfo(name = "before_milli") val beforeMilli: Long,
    @ColumnInfo(name = "stock_milli") val stockMilli: Long,
)

/** Acceso a los productos de stock (versión 13). Cambiar un producto no toca su unidad. */
@Dao
interface StockDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProduct(row: StockProductEntity)

    @Query(
        "UPDATE stock_products SET name = :name, cost_cents = :costCents, min_milli = :minMilli, is_active = :isActive, " +
            "family_id = :familyId, kind = :kind, supplier_id = :supplierId, location_id = :locationId WHERE id = :id",
    )
    suspend fun updateProduct(
        id: String, name: String, costCents: Long, minMilli: Long?, isActive: Boolean,
        familyId: String?, kind: String, supplierId: String?, locationId: String?,
    )

    @Query("SELECT * FROM stock_products WHERE id = :id")
    suspend fun product(id: String): StockProductEntity?

    @Query("SELECT * FROM stock_products ORDER BY name")
    suspend fun products(): List<StockProductEntity>

    /**
     * Lo que hay que recorrer del libro de cada producto para saber su coste medio, del más antiguo al más reciente. Se
     * empieza en la hora de su último `COSTE` o salida con coste (mayor que 0), que deja ese coste como media sea cual
     * sea la anterior. Sin ninguno, en la de su primer coste mayor que 0, porque hasta ahí la media no se sabe; y si
     * tampoco lo hay, en la última. Una salida sin coste solo mueve las existencias, que ya van en
     * [StockCostStep.beforeMilli]: no se lee, salvo la última. Un producto con movimientos trae al menos uno.
     *
     * `NOT INDEXED` y `CROSS JOIN`, porque leer la tabla seguida cuesta menos que ir otra vez a cada fila por el índice.
     */
    @Query(
        "SELECT product_id, kind, qty_milli, unit_cost_cents, before_milli, stock_milli FROM (" +
            "SELECT m.product_id, m.kind, m.qty_milli, m.unit_cost_cents, m.ts, m.id, r.stock_milli, " +
            "r.stock_milli - SUM(m.qty_milli) OVER (PARTITION BY m.product_id ORDER BY m.ts DESC, m.id DESC) AS before_milli " +
            "FROM stock_movements m NOT INDEXED CROSS JOIN (SELECT product_id, SUM(qty_milli) AS stock_milli, " +
            "COALESCE(MAX(CASE WHEN qty_milli < 0 THEN CASE WHEN unit_cost_cents > 0 THEN ts END WHEN kind = 'COSTE' THEN ts END), " +
            "MIN(CASE WHEN unit_cost_cents > 0 THEN ts END), MAX(ts)) AS from_ts " +
            "FROM stock_movements GROUP BY product_id) r WHERE r.product_id = m.product_id " +
            "AND m.ts >= r.from_ts) " +
            "WHERE qty_milli >= 0 OR unit_cost_cents > 0 OR before_milli + qty_milli = stock_milli ORDER BY product_id, ts, id",
    )
    suspend fun costSteps(): List<StockCostStep>

    /** Lo mismo que [costSteps], de un solo producto. */
    @Query(
        "SELECT product_id, kind, qty_milli, unit_cost_cents, before_milli, stock_milli FROM (" +
            "SELECT m.product_id, m.kind, m.qty_milli, m.unit_cost_cents, m.ts, m.id, r.stock_milli, " +
            "r.stock_milli - SUM(m.qty_milli) OVER (ORDER BY m.ts DESC, m.id DESC) AS before_milli " +
            "FROM (SELECT SUM(qty_milli) AS stock_milli, " +
            "COALESCE(MAX(CASE WHEN qty_milli < 0 THEN CASE WHEN unit_cost_cents > 0 THEN ts END WHEN kind = 'COSTE' THEN ts END), " +
            "MIN(CASE WHEN unit_cost_cents > 0 THEN ts END), MAX(ts)) AS from_ts " +
            "FROM stock_movements WHERE product_id = :productId) r CROSS JOIN stock_movements m WHERE m.product_id = :productId " +
            "AND m.ts >= r.from_ts) " +
            "WHERE qty_milli >= 0 OR unit_cost_cents > 0 OR before_milli + qty_milli = stock_milli ORDER BY ts, id",
    )
    suspend fun costStepsOf(productId: String): List<StockCostStep>
}

/**
 * El libro de movimientos de stock (versión 13): solo inserta y lee. Va al final del fichero, con el de sus detalles,
 * porque `RoomStockRepositoryTest` mira su código hasta el final.
 */
@Dao
interface StockMovementDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMovement(row: StockMovementEntity)

    /**
     * La primera página del libro (versión 14): los [limit] más recientes, por `ts` y, con la misma hora, por `id`,
     * los dos de mayor a menor. Las siguientes, con [pageBefore].
     */
    @Query("SELECT * FROM stock_movements WHERE product_id = :productId ORDER BY ts DESC, id DESC LIMIT :limit")
    suspend fun firstPage(productId: String, limit: Int): List<StockMovementEntity>

    /** La página que sigue al movimiento (`ts`, `id`) [beforeTs] y [beforeId], con el mismo orden que [firstPage]. */
    @Query(
        "SELECT * FROM stock_movements WHERE product_id = :productId AND (ts < :beforeTs OR (ts = :beforeTs AND id < :beforeId)) " +
            "ORDER BY ts DESC, id DESC LIMIT :limit",
    )
    suspend fun pageBefore(productId: String, beforeTs: Long, beforeId: String, limit: Int): List<StockMovementEntity>

    /** Las existencias: la suma, con signo, del libro del producto; 0 si no tiene movimientos. */
    @Query("SELECT COALESCE(SUM(qty_milli), 0) FROM stock_movements WHERE product_id = :productId")
    suspend fun stockOf(productId: String): Long

    /**
     * Las mermas (versión 15) de las jornadas [from] a [to], las dos incluidas (ISO `yyyy-MM-dd`, que ordena como
     * texto), de la más antigua a la más reciente.
     */
    @Query(
        "SELECT * FROM stock_movements WHERE kind = 'MERMA' AND business_date >= :from AND business_date <= :to " +
            "ORDER BY ts, id",
    )
    suspend fun wasteBetween(from: String, to: String): List<StockMovementEntity>

    /** La hora del último apunte de cada uno de los [productIds] que tiene alguno (versión 15), sin contar los `COSTE`. */
    @Query(
        "SELECT product_id, MAX(ts) AS last_ts FROM stock_movements WHERE product_id IN (:productIds) AND kind <> 'COSTE' " +
            "GROUP BY product_id",
    )
    suspend fun lastTsOf(productIds: List<String>): List<StockLastTs>
}

/** Los detalles de los movimientos (versión 18): como el libro, solo inserta y lee. */
@Dao
interface StockMovementDetailDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDetails(rows: List<StockMovementDetailEntity>)

    /** Los de los [movementIds], en el orden en que se guardaron (`rowid`): los de un lote comparten hora. */
    @Query("SELECT * FROM stock_movement_details WHERE movement_id IN (:movementIds) ORDER BY rowid")
    suspend fun detailsOf(movementIds: List<String>): List<StockMovementDetailEntity>

    /** El último lote elaborado del producto que tiene detalles, con el mismo orden que [StockMovementDao.firstPage]. */
    @Query(
        "SELECT * FROM stock_movements WHERE product_id = :productId AND kind = 'PRODUCCION' AND qty_milli > 0 " +
            "AND EXISTS (SELECT 1 FROM stock_movement_details d WHERE d.movement_id = stock_movements.id) " +
            "ORDER BY ts DESC, id DESC LIMIT 1",
    )
    suspend fun lastBatch(productId: String): StockMovementEntity?
}
