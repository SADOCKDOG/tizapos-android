package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Acceso a la carta.
 *
 * Las consultas de solo lectura devuelven [Flow] para que la interfaz se
 * actualice sola cuando cambia el stock. La lista de la carta es lo que el
 * camarero mira constantemente; recargarla a mano sería una espera visible.
 */
@Dao
interface ProductDao {

    @Query("SELECT * FROM products WHERE is_active = 1 ORDER BY category, name")
    fun observeActive(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE barcode = :barcode LIMIT 1")
    suspend fun findByBarcode(barcode: String): ProductEntity?

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun findById(id: String): ProductEntity?

    @Query("SELECT * FROM products WHERE is_active = 1 AND name LIKE '%' || :text || '%' ORDER BY name LIMIT :limit")
    suspend fun search(text: String, limit: Int = 20): List<ProductEntity>

    /** Productos por debajo del umbral de aviso, para la pantalla de reposición. */
    @Query("SELECT * FROM products WHERE is_active = 1 AND stock <= min_stock_alert ORDER BY stock ASC")
    fun observeLowStock(): Flow<List<ProductEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(products: List<ProductEntity>)

    @Update
    suspend fun update(product: ProductEntity)

    /**
     * Resta stock de forma atómica: `UPDATE ... WHERE stock >= :qty`.
     *
     * La comprobación va en el propio `WHERE` y no en un `if` de Kotlin, porque
     * la base decide. Dos cajas abiertas cobrando a la vez no pueden dejar el
     * stock en negativo; si el `UPDATE` no encuentra fila, no había stock y se
     * devuelve 0.
     */
    @Query("UPDATE products SET stock = stock - :qty WHERE id = :id AND stock >= :qty")
    suspend fun decrementStock(id: String, qty: Int): Int

    @Query("UPDATE products SET stock = stock + :qty WHERE id = :id")
    suspend fun incrementStock(id: String, qty: Int)
}

/**
 * Acceso a ventas y sus líneas.
 *
 * [recordSaleWithOutbox] es la operación que sostiene el modo sin conexión. La
 * cabecera, las líneas y la fila de la outbox se escriben **en una sola
 * transacción**: o está todo, o no está nada.
 */
@Dao
interface SaleDao {

    @Query("SELECT * FROM sales WHERE id = :id")
    suspend fun findById(id: String): SaleEntity?

    @Query("SELECT * FROM sales ORDER BY ts DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales WHERE sync_state = :state ORDER BY ts ASC")
    suspend fun findBySyncState(state: String): List<SaleEntity>

    @Query("SELECT COUNT(*) FROM sales WHERE ticket_number = :ticketNumber")
    suspend fun ticketNumberExists(ticketNumber: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSale(sale: SaleEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLines(lines: List<SaleLineEntity>)

    @Update
    suspend fun updateSale(sale: SaleEntity)

    @Query("UPDATE sales SET sync_state = :state WHERE id = :id")
    suspend fun updateSyncState(id: String, state: String)

    @Query("SELECT * FROM sale_lines WHERE sale_id = :saleId")
    suspend fun linesOf(saleId: String): List<SaleLineEntity>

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
    suspend fun recordSaleWithOutbox(sale: SaleEntity, lines: List<SaleLineEntity>, outbox: OutboxEntity) {
        insertSale(sale)
        insertLines(lines)
        insertOutboxEntry(outbox)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOutboxEntry(outbox: OutboxEntity)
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

/**
 * Cola de salida.
 */
@Dao
interface OutboxDao {

    /**
     * Lo que toca reintentar ahora, en orden de creación.
     *
     * `next_attempt_ts <= :now` es lo que hace funcionar el retroceso exponencial:
     * una fila que falló queda fechada en el futuro y el worker no la mira hasta
     * que le toca, sin ningún temporizador en memoria.
     */
    @Query("SELECT * FROM outbox WHERE next_attempt_ts <= :now ORDER BY created_ts ASC")
    suspend fun dueForSync(now: Long): List<OutboxEntity>

    @Query("SELECT COUNT(*) FROM outbox")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM outbox WHERE entity_type = :type")
    suspend fun countByType(type: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: OutboxEntity)

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE outbox SET attempts = attempts + 1, next_attempt_ts = :nextAttempt, last_error = :error WHERE id = :id")
    suspend fun markFailed(id: String, nextAttempt: Long, error: String?)

    /** Filas oldest-first para no acumular indefinidamente. */
    @Query("DELETE FROM outbox WHERE id IN (SELECT id FROM outbox ORDER BY created_ts ASC LIMIT :limit)")
    suspend fun deleteOldest(limit: Int)
}