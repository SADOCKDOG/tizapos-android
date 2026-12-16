package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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

    /** Como [salesBetween], solo en un estado: el mismo filtro que [salesOfShift]. */
    @Query("SELECT * FROM sales WHERE ts >= :from AND ts < :to AND status = :status ORDER BY ts DESC")
    suspend fun salesBetweenWithStatus(from: Long, to: Long, status: String): List<SaleEntity>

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

    /** El turno abierto ahora mismo (no observable). */
    @Query("SELECT * FROM cash_shifts WHERE closed_ts IS NULL ORDER BY opened_ts DESC LIMIT 1")
    suspend fun openNow(): CashShiftEntity?

    @Query("SELECT * FROM cash_shifts WHERE id = :id")
    suspend fun byId(id: String): CashShiftEntity?

    /** Los cerrados, del más reciente al más antiguo. */
    @Query("SELECT * FROM cash_shifts WHERE closed_ts IS NOT NULL ORDER BY closed_ts DESC, opened_ts DESC LIMIT :limit")
    fun observeClosed(limit: Int): Flow<List<CashShiftEntity>>

    @Query("SELECT * FROM cash_movements WHERE shift_id = :shiftId ORDER BY ts ASC, id ASC")
    suspend fun movements(shiftId: String): List<CashMovementEntity>

    /** Fila suelta, sin comprobar el turno: solo para [insertMovement]. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMovementRow(m: CashMovementEntity)

    @Query("SELECT COUNT(*) FROM cash_shifts WHERE id = :id AND closed_ts IS NULL")
    suspend fun isOpen(id: String): Int

    /** Apunta un movimiento solo en un turno abierto; si está cerrado o no existe, lanza y no escribe nada. */
    @Transaction
    suspend fun insertMovement(m: CashMovementEntity) {
        if (isOpen(m.shiftId) == 0) throw IllegalStateException("El turno no está abierto")
        insertMovementRow(m)
    }

    @Query("SELECT * FROM cash_counts WHERE shift_id = :shiftId ORDER BY denomination_cents DESC")
    suspend fun counts(shiftId: String): List<CashCountEntity>

    /** Filas sueltas, sin comprobar el turno: solo para [insertCounts]. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCountRows(counts: List<CashCountEntity>)

    /** Guarda el recuento solo de turnos abiertos; si alguno está cerrado o no existe, lanza y no escribe nada. */
    @Transaction
    suspend fun insertCounts(counts: List<CashCountEntity>) {
        counts.map { it.shiftId }.distinct().forEach { if (isOpen(it) == 0) throw IllegalStateException("El turno no está abierto") }
        insertCountRows(counts)
    }

    /** Solo lo llama [closeShift]. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertZ(z: ZReportEntity)

    @Query("SELECT content_json FROM z_reports WHERE shift_id = :shiftId")
    suspend fun zContent(shiftId: String): String?

    @Query("SELECT MAX(number) FROM z_reports")
    suspend fun maxZ(): Int?

    /**
     * Cierra el turno solo si sigue abierto (`closed_ts IS NULL`). Devuelve las filas tocadas:
     * 0 si ya estaba cerrado o no existe. Un turno cerrado no se vuelve a escribir.
     */
    @Query(
        "UPDATE cash_shifts SET closed_ts = :ts, closed_by = :closedBy, cash_sales_cents = :cashSales, card_sales_cents = :cardSales, " +
            "qr_sales_cents = :qrSales, cash_in_cents = :cashIn, cash_out_cents = :cashOut, counted_cents = :counted, " +
            "expected_cents = :expected, discrepancy_cents = :discrepancy, discrepancy_reason = :reason, discrepancy_note = :note, " +
            "z_number = :zNumber WHERE id = :id AND closed_ts IS NULL",
    )
    suspend fun markClosed(
        id: String,
        ts: Long,
        closedBy: String,
        cashSales: Long,
        cardSales: Long,
        qrSales: Long,
        cashIn: Long,
        cashOut: Long,
        counted: Long,
        expected: Long,
        discrepancy: Long,
        reason: String?,
        note: String?,
        zNumber: Int,
    ): Int

    /**
     * Cierre atómico: turno, recuento y Z, todo o nada. Si el turno ya estaba cerrado lanza
     * [IllegalStateException] y no escribe nada; si falla cualquier insert (por ejemplo un Z repetido),
     * la transacción deshace también la marca de cierre.
     */
    @Transaction
    suspend fun closeShift(
        id: String,
        ts: Long,
        closedBy: String,
        cashSales: Long,
        cardSales: Long,
        qrSales: Long,
        cashIn: Long,
        cashOut: Long,
        counted: Long,
        expected: Long,
        discrepancy: Long,
        reason: String?,
        note: String?,
        zNumber: Int,
        counts: List<CashCountEntity>,
        z: ZReportEntity,
    ) {
        val turno = byId(id) ?: throw IllegalStateException("El turno no existe")
        if (turno.closedTs != null) throw IllegalStateException("El turno ya está cerrado")
        // El recuento va antes de la marca de cierre: [insertCounts] solo escribe en turnos abiertos.
        if (counts.isNotEmpty()) insertCounts(counts)
        insertZ(z)
        val tocadas = markClosed(
            id, ts, closedBy, cashSales, cardSales, qrSales, cashIn, cashOut, counted, expected, discrepancy, reason, note, zNumber,
        )
        if (tocadas == 0) throw IllegalStateException("El turno ya está cerrado")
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

    /**
     * El último registro de la cadena, para encadenar el siguiente.
     * El orden de la cadena es el `rowid` implícito: nunca ejecutar VACUUM ni copiar filas sin conservar el orden
     * (el enlace `prev_huella` permite reconstruirlo).
     */
    @Query("SELECT * FROM fiscal_records ORDER BY rowid DESC LIMIT 1")
    suspend fun lastInChain(): FiscalRecordEntity?

    /** La cadena VERI*FACTU de pruebas no se inicia sobre el histórico `rehearsal`. */
    @Query("SELECT * FROM fiscal_records WHERE aeat_status != :estadoEnsayo ORDER BY rowid DESC LIMIT 1")
    suspend fun lastInFiscalChain(estadoEnsayo: String): FiscalRecordEntity?

    @Query("SELECT * FROM fiscal_records WHERE aeat_status != :estadoEnsayo ORDER BY rowid ASC")
    suspend fun allInFiscalChain(estadoEnsayo: String): List<FiscalRecordEntity>

    /** El primer registro de la cadena. */
    @Query("SELECT * FROM fiscal_records ORDER BY rowid ASC LIMIT 1")
    suspend fun firstInChain(): FiscalRecordEntity?

    /** Toda la cadena, en el orden en que se escribió (el `rowid`). */
    @Query("SELECT * FROM fiscal_records ORDER BY rowid ASC")
    suspend fun allInChain(): List<FiscalRecordEntity>

    /**
     * Ventas sin registro desde que empezó la cadena: las que tienen un `ts` igual o posterior al de la venta
     * del primer registro y ningún registro con su id en `invoice_id`. Las ventas anteriores a la cadena no
     * cuentan. Sin registros da 0.
     */
    @Query(
        "SELECT COUNT(*) FROM sales s WHERE s.ts >= (" +
            "SELECT v.ts FROM fiscal_records f JOIN sales v ON v.id = f.invoice_id ORDER BY f.rowid ASC LIMIT 1" +
            ") AND NOT EXISTS (SELECT 1 FROM fiscal_records r WHERE r.invoice_id = s.id)",
    )
    suspend fun salesWithoutRecord(): Int

    @Query("SELECT COUNT(*) FROM fiscal_records")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM fiscal_records WHERE aeat_status = :status")
    suspend fun countByStatus(status: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(record: FiscalRecordEntity)

    @Query("UPDATE fiscal_records SET sent_at = :sentAt, aeat_status = :status WHERE id = :id")
    suspend fun markSent(id: String, sentAt: Long, status: String)
}

/** Una fila de [FiscalOutboxDao.observarAvisos]. */
data class AvisoFiscalFila(val payload: String, val estado: String, val codigos: String?)

@Dao
interface FiscalOutboxDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: FiscalOutboxEntity)

    @Query("SELECT COUNT(*) FROM fiscal_outbox")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM fiscal_outbox WHERE state = :state")
    suspend fun countByState(state: String): Int

    /** Lo que falta por enviar; lo que pide atención ya tuvo respuesta y va en [observarAvisos]. */
    @Query("SELECT COUNT(*) FROM fiscal_outbox WHERE state IN ('pending','reserved')")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT MIN(next_attempt_ts) FROM fiscal_outbox WHERE state IN ('pending','reserved')")
    fun observeNextAttempt(): Flow<Long?>

    @Query("SELECT MIN(next_attempt_ts) FROM fiscal_outbox WHERE state IN ('pending','reserved')")
    suspend fun nextAttemptTs(): Long?

    @Query(
        "SELECT COALESCE(MAX(o.attempts), 0) FROM fiscal_outbox o JOIN aeat_submission_records r ON r.record_id = o.record_id " +
            "WHERE r.submission_id = :submissionId",
    )
    suspend fun intentosDe(submissionId: String): Int

    /** El fallo del último intento de lo que sigue pendiente, o null. */
    @Query(
        "SELECT last_error FROM fiscal_outbox WHERE state IN ('pending','reserved') AND last_error IS NOT NULL " +
            "ORDER BY next_attempt_ts DESC LIMIT 1",
    )
    suspend fun ultimoError(): String?

    @Query(
        "SELECT f.payload_json AS payload, f.aeat_status AS estado, r.codigos_error AS codigos FROM fiscal_outbox o " +
            "JOIN fiscal_records f ON f.id = o.record_id JOIN aeat_submission_records r ON r.record_id = o.record_id " +
            "WHERE o.state = 'attention' AND r.estado IS NOT NULL ORDER BY f.rowid DESC LIMIT 20",
    )
    fun observarAvisos(): Flow<List<AvisoFiscalFila>>

    /** El error del lote en el que está detenida la cola, o null. */
    @Query(
        "SELECT o.last_error FROM fiscal_outbox o JOIN aeat_submission_records r ON r.record_id = o.record_id " +
            "JOIN aeat_submissions s ON s.id = r.submission_id WHERE s.estado_transporte = 'ERROR_FINAL' LIMIT 1",
    )
    suspend fun motivoDeLaParada(): String?

    @Query("UPDATE fiscal_outbox SET state = 'pending', next_attempt_ts = :ahora, attempts = 0, last_error = NULL WHERE record_id IN (:ids)")
    suspend fun reanudar(ids: List<String>, ahora: Long)

    /** Cuándo toca (re)intentar el lote [submissionId]: la hora más tardía de sus registros. */
    @Query(
        "SELECT MAX(o.next_attempt_ts) FROM fiscal_outbox o JOIN aeat_submission_records r ON r.record_id = o.record_id " +
            "WHERE r.submission_id = :submissionId",
    )
    suspend fun proximoIntentoDe(submissionId: String): Long?

    @Query("SELECT COUNT(*) FROM fiscal_outbox WHERE lease_until_ts IS NOT NULL AND lease_until_ts > :ahora")
    suspend fun hasReservados(ahora: Long): Boolean

    @Query(
        "SELECT o.record_id FROM fiscal_outbox o JOIN fiscal_records f ON f.id = o.record_id " +
            "WHERE o.state IN ('pending', 'reserved') AND o.next_attempt_ts <= :ahora " +
            "AND (o.lease_until_ts IS NULL OR o.lease_until_ts <= :ahora) " +
            "AND NOT EXISTS (SELECT 1 FROM aeat_submission_records sr JOIN aeat_submissions s ON s.id = sr.submission_id " +
            "WHERE sr.record_id = o.record_id AND s.estado_transporte = 'RESPUESTA_RECIBIDA') " +
            "ORDER BY f.rowid LIMIT :limite",
    )
    suspend fun readyRecordIds(ahora: Long, limite: Int): List<String>

    @Query("UPDATE fiscal_outbox SET state = :state, lease_token = :token, lease_until_ts = :hasta WHERE record_id IN (:ids) AND (lease_until_ts IS NULL OR lease_until_ts <= :ahora)")
    suspend fun lease(ids: List<String>, state: String, token: String, hasta: Long, ahora: Long): Int

    @Query("UPDATE fiscal_outbox SET state = :state, next_attempt_ts = :proximo, attempts = attempts + 1, last_error = :error, lease_token = NULL, lease_until_ts = NULL WHERE record_id IN (:ids)")
    suspend fun reprogram(ids: List<String>, state: String, proximo: Long, error: String)

    @Query("UPDATE fiscal_outbox SET state = :state, lease_token = NULL, lease_until_ts = NULL WHERE record_id IN (:ids)")
    suspend fun finish(ids: List<String>, state: String)
}

@Dao
interface AeatSubmissionDao {
    @Query("SELECT * FROM aeat_submissions WHERE id = :id")
    suspend fun findById(id: String): AeatSubmissionEntity?


    @Query("SELECT * FROM aeat_submissions ORDER BY created_ts DESC LIMIT 1")
    fun observeLatest(): Flow<AeatSubmissionEntity?>

    /** El lote aún sin respuesta: en vuelo, a la espera de reintento o detenido. Mientras exista, no sale ninguno posterior. */
    @Query(
        "SELECT * FROM aeat_submissions WHERE estado_transporte IN " +
            "('PENDIENTE','EN_CURSO','ERROR_REINTENTABLE','TIMEOUT_INDETERMINADO','ERROR_FINAL') ORDER BY created_ts LIMIT 1",
    )
    suspend fun abierto(): AeatSubmissionEntity?

    @Query("SELECT * FROM aeat_submissions WHERE received_ts IS NOT NULL ORDER BY received_ts DESC LIMIT 1")
    suspend fun ultimaRespuesta(): AeatSubmissionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(submission: AeatSubmissionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRecords(records: List<AeatSubmissionRecordEntity>)

    @Query("SELECT * FROM aeat_submission_records WHERE submission_id = :submissionId ORDER BY rowid")
    suspend fun records(submissionId: String): List<AeatSubmissionRecordEntity>

    @Query("SELECT DISTINCT s.* FROM aeat_submissions s JOIN aeat_submission_records r ON r.submission_id = s.id WHERE r.record_id IN (:recordIds)")
    suspend fun allForRecords(recordIds: List<String>): List<AeatSubmissionEntity>

    @Query("UPDATE aeat_submissions SET lease_token = :token, lease_until_ts = :hasta WHERE id = :id AND (lease_until_ts IS NULL OR lease_until_ts <= :ahora)")
    suspend fun lease(id: String, token: String, hasta: Long, ahora: Long): Int

    @Query("UPDATE aeat_submissions SET request_xml = :xml WHERE id = :id AND request_xml IS NULL")
    suspend fun setRequestXmlIfAbsent(id: String, xml: String): Int

    @Query(
        "UPDATE aeat_submissions SET received_ts = :receivedTs, id_peticion = :idPeticion, csv = :csv, " +
            "resultado_global = :global, tiempo_espera_envio = :wait, estado_transporte = :transport, " +
            "summary_json = :summary, lease_token = NULL, lease_until_ts = NULL WHERE id = :id",
    )
    suspend fun saveResponse(
        id: String,
        receivedTs: Long,
        idPeticion: String?,
        csv: String?,
        global: String,
        wait: Int?,
        transport: String,
        summary: String,
    )

    @Query("UPDATE aeat_submissions SET estado_transporte = :transport, lease_token = NULL, lease_until_ts = NULL WHERE id = :id")
    suspend fun updateTransport(id: String, transport: String)

    @Query("UPDATE aeat_submission_records SET estado = :state, codigos_error = :codes, mensajes_minimizados = :messages WHERE submission_id = :submissionId AND record_id = :recordId")
    suspend fun updateRecord(submissionId: String, recordId: String, state: String, codes: String, messages: String): Int

    @Query("SELECT id_peticion FROM aeat_submissions WHERE id_peticion IS NOT NULL ORDER BY received_ts DESC LIMIT 1")
    suspend fun latestRequestId(): String?

    @Query("SELECT csv FROM aeat_submissions WHERE csv IS NOT NULL ORDER BY received_ts DESC LIMIT 1")
    suspend fun latestCsv(): String?

    @Query(
        "SELECT MIN(o.next_attempt_ts) FROM fiscal_outbox o WHERE o.state IN ('pending','reserved')",
    )
    suspend fun nextAttemptTs(): Long?
}
