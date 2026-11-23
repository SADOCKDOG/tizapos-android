package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * Número de operación del recibo de un cobro con tarjeta manual (versión 16). [origin] lleva el `name` de
 * `OrigenCobroTarjeta` y [originId] el id de la venta o del movimiento de fiado; [opRef] null es «Sin recibo».
 * Sin claves foráneas, como `sold_out`. Solo se inserta: el número vigente es el de la última fila con número.
 */
@Entity(
    tableName = "card_op_refs",
    indices = [Index(value = ["origin", "origin_id"])],
)
data class CardOpRefEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "origin") val origin: String,
    @ColumnInfo(name = "origin_id") val originId: String,
    @ColumnInfo(name = "op_ref") val opRef: String?,
    @ColumnInfo(name = "ts") val ts: Long,
    @ColumnInfo(name = "employee_id") val employeeId: String,
)

/** Acceso a los números de operación (versión 16). Solo `INSERT` y consultas. */
@Dao
interface CardOpRefDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(row: CardOpRefEntity)

    @Query("SELECT * FROM card_op_refs WHERE origin = :origin AND origin_id = :originId ORDER BY ts, id")
    suspend fun of(origin: String, originId: String): List<CardOpRefEntity>

    @Query("SELECT * FROM card_op_refs WHERE origin = :origin AND origin_id IN (:originIds) ORDER BY ts, id")
    suspend fun ofMany(origin: String, originIds: List<String>): List<CardOpRefEntity>
}
