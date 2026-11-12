package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Turno de caja: lo que había en la gaveta al abrir y al cerrar.
 *
 * Se abre al empezar el turno y se cierra al acabarlo. Sirve para el arqueo: el
 * sistema dice cuánto debería haber según las ventas, y el worker cuenta cuánto
 * hay. La diferencia es [discrepancyCents], y un descuadre tiene que ser visible
 * y explicable, no normalizado en silencio.
 *
 * Un turno abierto ([closedTs] nulo) bloquea la apertura de otro. Lo garantiza el
 * DAO, no un `if` perdido en la interfaz.
 *
 * Ver docs/diseno/2026-10-09-terraza-tpv-design.md §6.3
 */
@Entity(
    tableName = "cash_shifts",
    indices = [
        Index(value = ["opened_ts"]),
        // El Z es correlativo y no se repite; los turnos sin cerrar (nulo) no cuentan.
        Index(value = ["z_number"], unique = true),
    ],
)
data class CashShiftEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "opened_ts")
    val openedTs: Long,

    /** Nulo mientras el turno sigue abierto. */
    @ColumnInfo(name = "closed_ts")
    val closedTs: Long?,

    /** Efectivo con el que se abrió la gaveta. */
    @ColumnInfo(name = "initial_cents")
    val initialCents: Long,

    /** Acumulado de ventas en efectivo del turno. */
    @ColumnInfo(name = "cash_sales_cents")
    val cashSalesCents: Long = 0,

    @ColumnInfo(name = "card_sales_cents")
    val cardSalesCents: Long = 0,

    @ColumnInfo(name = "qr_sales_cents")
    val qrSalesCents: Long = 0,

    /** Entradas de efectivo ajenas a ventas: cambio, reposición. */
    @ColumnInfo(name = "cash_in_cents")
    val cashInCents: Long = 0,

    @ColumnInfo(name = "cash_out_cents")
    val cashOutCents: Long = 0,

    /** Lo que el worker contó al cerrar. */
    @ColumnInfo(name = "counted_cents")
    val countedCents: Long?,

    /**
     * `counted - (initial + cashSales + efectivo de los cobros de fiado + cashIn - cashOut)`. Negativo, faltó
     * dinero. El efectivo de los cobros de fiado no tiene columna propia: entra en el esperado del arqueo.
     */
    @ColumnInfo(name = "discrepancy_cents")
    val discrepancyCents: Long?,

    @ColumnInfo(name = "notes")
    val notes: String?,

    // --- Versión 9: turno y arqueo (fase 4). Las columnas de totales de arriba guardan la foto del cierre. ---

    /** Jornada de negocio (ISO, `2026-11-05`); vacía en los turnos anteriores a la versión 9. */
    @ColumnInfo(name = "business_date", defaultValue = "''")
    val businessDate: String = "",

    @ColumnInfo(name = "opened_by", defaultValue = "''")
    val openedBy: String = "",

    @ColumnInfo(name = "closed_by")
    val closedBy: String? = null,

    /** El fondo fijo que tocaba al abrir, si el contado fue otro. */
    @ColumnInfo(name = "expected_float_cents")
    val expectedFloatCents: Long? = null,

    @ColumnInfo(name = "float_reason")
    val floatReason: String? = null,

    /** Lo que debía haber al cerrar: fondo + ventas en efectivo + entradas - salidas. */
    @ColumnInfo(name = "expected_cents")
    val expectedCents: Long? = null,

    /** Nombre del `MotivoDescuadre`. */
    @ColumnInfo(name = "discrepancy_reason")
    val discrepancyReason: String? = null,

    @ColumnInfo(name = "discrepancy_note")
    val discrepancyNote: String? = null,

    /** Número correlativo del Z; nulo mientras el turno está abierto. */
    @ColumnInfo(name = "z_number")
    val zNumber: Int? = null,
)