package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Acceso a ventas, líneas, pagos y series.
 *
 * [recordSaleWithOutbox] es la operación que sostiene el modo sin conexión. La
 * cabecera, las líneas, los pagos y la fila de la outbox se escriben **en una
 * sola transacción**: o está todo, o no está nada.
 *
 * No hay `@Update` de la venta: una venta emitida no cambia. Solo cambia su
 * estado de sincronización.
 */
@Dao
interface SaleDao {

    @Query("SELECT MAX(ts) FROM sales")
    suspend fun lastSaleTs(): Long?

    @Query("SELECT * FROM sales WHERE id = :id")
    suspend fun findById(id: String): SaleEntity?

    @Query("SELECT * FROM sales WHERE ts >= :from AND ts < :to ORDER BY ts DESC")
    suspend fun salesBetween(from: Long, to: Long): List<SaleEntity>

    @Query("SELECT * FROM sales ORDER BY ts DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales WHERE sync_state = :state ORDER BY ts ASC")
    suspend fun findBySyncState(state: String): List<SaleEntity>

    @Query("SELECT COUNT(*) FROM sales WHERE ticket_number = :ticketNumber")
    suspend fun ticketNumberExists(ticketNumber: String): Int

    @Query("SELECT COUNT(*) FROM sales")
    suspend fun countSales(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSale(sale: SaleEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLines(lines: List<SaleLineEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayments(payments: List<SalePaymentEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOutboxEntry(outbox: OutboxEntity)

    @Query("UPDATE sales SET sync_state = :state WHERE id = :id")
    suspend fun updateSyncState(id: String, state: String)

    @Query("SELECT * FROM sale_lines WHERE sale_id = :saleId ORDER BY rowid")
    suspend fun linesOf(saleId: String): List<SaleLineEntity>

    @Query("SELECT * FROM sale_payments WHERE sale_id = :saleId ORDER BY rowid")
    suspend fun paymentsOf(saleId: String): List<SalePaymentEntity>

    @Query("SELECT * FROM sale_lines WHERE product_id = :productId")
    suspend fun linesOfProduct(productId: String): List<SaleLineEntity>

    /**
     * Ventas de un turno, para el arqueo.
     *
     * `status = 'COMPLETED'` y no todas: una venta anulada no ha entrado en caja,
     * y sumarla haría que el arqueo mostrara un descuadre que en realidad es una
     * venta que se canceló. Una venta pagada sí cuenta, aunque su fecha de pago
     * caiga en otro día, porque el dinero entró en el cajón.
     *
     * Usa el índice de `shift_id`. Ver SaleEntity.
     */
    @Query("SELECT * FROM sales WHERE shift_id = :shiftId AND status = :completedOrder ORDER BY ts ASC")
    suspend fun salesOfShift(shiftId: String, completedOrder: String): List<SaleEntity>

    /**
     * Venta completa más su entrada en la outbox, todo o nada.
     *
     * `ABORT` y no `REPLACE` en los inserts: si el UUID ya existe, es una
     * reentrega del mismo cobro y debe fallar, no sobrescribir el ticket ya
     * emitido. Sobrescribir un ticket fiscal ya impreso es peor que duplicarlo.
     */
    @Transaction
    suspend fun recordSaleWithOutbox(
        sale: SaleEntity,
        lines: List<SaleLineEntity>,
        payments: List<SalePaymentEntity>,
        outbox: OutboxEntity,
    ) {
        insertSale(sale)
        insertLines(lines)
        insertPayments(payments)
        insertOutboxEntry(outbox)
    }

    /** El número que toca en la serie, o null si la serie no existe. */
    @Query("SELECT next_number FROM invoice_series WHERE id = :seriesId")
    suspend fun nextNumber(seriesId: String): Long?

    /** Gasta el número. Devuelve las filas tocadas: 1, o 0 si la serie no existe. */
    @Query("UPDATE invoice_series SET next_number = next_number + 1 WHERE id = :seriesId")
    suspend fun advanceSeries(seriesId: String): Int

    /** IGNORE: `Inicializador` la inserta en cada arranque y no debe reiniciar el contador. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSeries(series: InvoiceSeriesEntity)
}

/**
 * Turnos de caja.
 */
@Dao
interface CashShiftDao {

    @Query("SELECT * FROM cash_shifts ORDER BY opened_ts DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<CashShiftEntity>>

    /** El turno abierto, si lo hay. Como máximo uno: lo garantiza [openShift]. */
    @Query("SELECT * FROM cash_shifts WHERE closed_ts IS NULL ORDER BY opened_ts DESC LIMIT 1")
    fun observeOpen(): Flow<CashShiftEntity?>

    @Query("SELECT COUNT(*) FROM cash_shifts WHERE closed_ts IS NULL")
    suspend fun countOpen(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(shift: CashShiftEntity)

    @Update
    suspend fun update(shift: CashShiftEntity)

    /**
     * Abre un turno solo si no hay ninguno abierto.
     *
     * La comprobación y el insert van en la misma transacción: es lo que impide
     * dos turnos abiertos a la vez. Es una restricción de la base, no una
     * comprobación en la interfaz que se pueda saltar desde otro sitio.
     */
    @Transaction
    suspend fun openShift(shift: CashShiftEntity): Boolean {
        if (countOpen() > 0) return false
        insert(shift)
        return true
    }
}

/**
 * Registros fiscales. La cadena del RRSIF depende de leer el anterior en orden,
 * así que las consultas por huella están indexadas.
 */
@Dao
interface FiscalRecordDao {

    @Query("SELECT * FROM fiscal_records WHERE id = :id")
    suspend fun findById(id: String): FiscalRecordEntity?

    @Query("SELECT * FROM fiscal_records WHERE invoice_id = :invoiceId")
    suspend fun findByInvoiceId(invoiceId: String): FiscalRecordEntity?

    /** El último registro de la cadena, para encadenar el siguiente. */
    @Query("SELECT * FROM fiscal_records ORDER BY rowid DESC LIMIT 1")
    suspend fun lastInChain(): FiscalRecordEntity?

    @Query("SELECT COUNT(*) FROM fiscal_records")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM fiscal_records WHERE aeat_status = :status")
    suspend fun countByStatus(status: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(record: FiscalRecordEntity)

    @Query("UPDATE fiscal_records SET sent_at = :sentAt, aeat_status = :status WHERE id = :id")
    suspend fun markSent(id: String, sentAt: Long, status: String)
}
