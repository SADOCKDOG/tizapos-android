package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Entrada o salida de efectivo de un turno, ajena a las ventas (versión 9).
 *
 * [kind] es el nombre de `TipoMovimiento` y [reason] el de `MotivoMovimiento`.
 * No hay `@Update` ni borrado: un movimiento apuntado no se corrige, se contrarresta con otro.
 */
@Entity(
    tableName = "cash_movements",
    foreignKeys = [
        ForeignKey(
            entity = CashShiftEntity::class,
            parentColumns = ["id"],
            childColumns = ["shift_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [Index(value = ["shift_id"])],
)
data class CashMovementEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "shift_id")
    val shiftId: String,

    @ColumnInfo(name = "ts")
    val ts: Long,

    @ColumnInfo(name = "kind")
    val kind: String,

    @ColumnInfo(name = "reason")
    val reason: String,

    @ColumnInfo(name = "amount_cents")
    val amountCents: Long,

    @ColumnInfo(name = "note")
    val note: String?,

    @ColumnInfo(name = "by_id")
    val byId: String,
)

/** Piezas contadas de una denominación al cerrar el turno (versión 9). Un recuento solo por total no tiene filas. */
@Entity(
    tableName = "cash_counts",
    primaryKeys = ["shift_id", "denomination_cents"],
    foreignKeys = [
        ForeignKey(
            entity = CashShiftEntity::class,
            parentColumns = ["id"],
            childColumns = ["shift_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
)
data class CashCountEntity(
    @ColumnInfo(name = "shift_id")
    val shiftId: String,

    @ColumnInfo(name = "denomination_cents")
    val denominationCents: Long,

    @ColumnInfo(name = "quantity")
    val quantity: Int,
)

/** El Z de un turno cerrado: su contenido tal cual se imprimió, para reimprimirlo igual (versión 9). */
@Entity(
    tableName = "z_reports",
    foreignKeys = [
        ForeignKey(
            entity = CashShiftEntity::class,
            parentColumns = ["id"],
            childColumns = ["shift_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [Index(value = ["number"], unique = true)],
)
data class ZReportEntity(
    @PrimaryKey
    @ColumnInfo(name = "shift_id")
    val shiftId: String,

    @ColumnInfo(name = "number")
    val number: Int,

    @ColumnInfo(name = "created_ts")
    val createdTs: Long,

    @ColumnInfo(name = "content_json")
    val contentJson: String,
)
