package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

// Los escandallos van en su propio fichero porque son configuración y su DAO borra filas: es la segunda excepción
// de `SinBorradosTest`, y así el resto de los DAO de negocio (también los de stock) siguen vigilados.

/**
 * Una línea del escandallo de un formato de la carta (versión 14): una unidad del formato lleva [qtyMilli]
 * milésimas del producto de stock. Un producto no se repite en el mismo formato (clave primaria).
 *
 * [rendimientoMilli] (versión 18) es el rendimiento de la línea en milésimas: 1000 = sin merma.
 *
 * Es configuración, no un libro: guardar el escandallo de un formato borra sus filas y escribe las nuevas.
 */
@Entity(
    tableName = "recipe_lines",
    primaryKeys = ["format_id", "stock_product_id"],
    foreignKeys = [
        ForeignKey(
            entity = ProductFormatEntity::class,
            parentColumns = ["id"],
            childColumns = ["format_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
        ForeignKey(
            entity = StockProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["stock_product_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [Index(value = ["stock_product_id"])],
)
data class RecipeLineEntity(
    @ColumnInfo(name = "format_id") val formatId: String,
    @ColumnInfo(name = "stock_product_id") val stockProductId: String,
    @ColumnInfo(name = "qty_milli") val qtyMilli: Long,
    @ColumnInfo(name = "rendimiento_milli", defaultValue = "1000") val rendimientoMilli: Long = 1000,
)

/**
 * Acceso a los escandallos (versión 14). Las filas salen en el orden en que se guardaron (`rowid`), que es el que
 * eligió el encargado.
 */
@Dao
interface RecipeLineDao {
    @Query("SELECT * FROM recipe_lines WHERE format_id = :formatId ORDER BY rowid")
    suspend fun linesOf(formatId: String): List<RecipeLineEntity>

    @Query("SELECT * FROM recipe_lines ORDER BY format_id, rowid")
    suspend fun all(): List<RecipeLineEntity>

    @Query("SELECT * FROM recipe_lines ORDER BY format_id, rowid")
    fun observeAll(): Flow<List<RecipeLineEntity>>

    @Query("SELECT DISTINCT format_id FROM recipe_lines WHERE stock_product_id = :stockProductId ORDER BY format_id")
    suspend fun formatsUsing(stockProductId: String): List<String>

    @Query("DELETE FROM recipe_lines WHERE format_id = :formatId")
    suspend fun deleteOf(formatId: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(rows: List<RecipeLineEntity>)

    /** Sustituye el escandallo entero del formato, en una sola transacción. */
    @Transaction
    suspend fun replace(formatId: String, rows: List<RecipeLineEntity>) {
        deleteOf(formatId)
        if (rows.isNotEmpty()) insert(rows)
    }
}
