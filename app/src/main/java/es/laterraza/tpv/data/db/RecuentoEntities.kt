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
import androidx.room.Transaction

/**
 * Un recuento del almacén (versión 15). [state] lleva el `name` de `EstadoRecuento`: nace `ABIERTO` y pasa una sola
 * vez a `CONFIRMADO` o `DESCARTADO`; desde entonces no cambia. [businessDate] es la jornada en que se empezó, ISO
 * `yyyy-MM-dd`. [closedTs] y [closedBy] van vacíos mientras está abierto. Nunca se borra.
 */
@Entity(tableName = "stock_counts")
data class StockCountEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "state") val state: String,
    @ColumnInfo(name = "started_ts") val startedTs: Long,
    @ColumnInfo(name = "started_by") val startedBy: String,
    @ColumnInfo(name = "closed_ts") val closedTs: Long?,
    @ColumnInfo(name = "closed_by") val closedBy: String?,
    @ColumnInfo(name = "business_date") val businessDate: String,
)

/**
 * Lo contado de un producto en un recuento (versión 15). [countedMilli] null es «sin contar». [expectedMilli] (el
 * teórico) y [unitCostCents] solo se rellenan al confirmar. Solo se escribe mientras el recuento está abierto.
 */
@Entity(
    tableName = "stock_count_lines",
    primaryKeys = ["count_id", "product_id"],
    foreignKeys = [
        ForeignKey(
            entity = StockCountEntity::class,
            parentColumns = ["id"],
            childColumns = ["count_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
        ForeignKey(
            entity = StockProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["product_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [Index(value = ["product_id"])],
)
data class StockCountLineEntity(
    @ColumnInfo(name = "count_id") val countId: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "counted_milli") val countedMilli: Long?,
    @ColumnInfo(name = "counted_ts") val countedTs: Long?,
    @ColumnInfo(name = "expected_milli") val expectedMilli: Long?,
    @ColumnInfo(name = "unit_cost_cents") val unitCostCents: Long?,
)

/**
 * Acceso a los recuentos (versión 15). Un recuento solo se cierra estando abierto y sus líneas solo se escriben
 * mientras lo está: las dos condiciones van en el propio SQL, para que ni dos escrituras a la vez las salten.
 */
@Dao
interface StockCountDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCount(row: StockCountEntity)

    @Query("SELECT * FROM stock_counts WHERE state = 'ABIERTO' ORDER BY started_ts DESC, id DESC LIMIT 1")
    suspend fun open(): StockCountEntity?

    @Query("SELECT * FROM stock_counts WHERE id = :id")
    suspend fun count(id: String): StockCountEntity?

    /** Los confirmados, del cerrado más reciente al más antiguo. */
    @Query("SELECT * FROM stock_counts WHERE state = 'CONFIRMADO' ORDER BY closed_ts DESC, id DESC")
    suspend fun confirmed(): List<StockCountEntity>

    /** Cierra un recuento que sigue abierto; devuelve las filas cambiadas (1, o 0 si ya no estaba abierto). */
    @Query("UPDATE stock_counts SET state = :state, closed_ts = :ts, closed_by = :byId WHERE id = :id AND state = 'ABIERTO'")
    suspend fun close(id: String, state: String, ts: Long, byId: String): Int

    @Query("SELECT * FROM stock_count_lines WHERE count_id = :countId ORDER BY product_id")
    suspend fun lines(countId: String): List<StockCountLineEntity>

    @Query(
        "UPDATE stock_count_lines SET counted_milli = :countedMilli, counted_ts = :countedTs, expected_milli = :expectedMilli, " +
            "unit_cost_cents = :unitCostCents WHERE count_id = :countId AND product_id = :productId " +
            "AND EXISTS (SELECT 1 FROM stock_counts WHERE id = :countId AND state = 'ABIERTO')",
    )
    suspend fun updateLineIfOpen(
        countId: String,
        productId: String,
        countedMilli: Long?,
        countedTs: Long?,
        expectedMilli: Long?,
        unitCostCents: Long?,
    ): Int

    @Query(
        "INSERT OR IGNORE INTO stock_count_lines (count_id, product_id, counted_milli, counted_ts, expected_milli, unit_cost_cents) " +
            "SELECT :countId, :productId, :countedMilli, :countedTs, :expectedMilli, :unitCostCents " +
            "WHERE EXISTS (SELECT 1 FROM stock_counts WHERE id = :countId AND state = 'ABIERTO')",
    )
    suspend fun insertLineIfOpen(
        countId: String,
        productId: String,
        countedMilli: Long?,
        countedTs: Long?,
        expectedMilli: Long?,
        unitCostCents: Long?,
    )

    /** Guarda la línea (alta o sobrescritura) solo si su recuento está abierto; si no, no hace nada. */
    @Transaction
    suspend fun upsertLineIfOpen(l: StockCountLineEntity) {
        val cambiadas = updateLineIfOpen(l.countId, l.productId, l.countedMilli, l.countedTs, l.expectedMilli, l.unitCostCents)
        if (cambiadas == 0) insertLineIfOpen(l.countId, l.productId, l.countedMilli, l.countedTs, l.expectedMilli, l.unitCostCents)
    }
}
