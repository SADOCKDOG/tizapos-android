package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Una impresora ESC/POS por TCP. No se borra: `is_active` a 0 es la baja. */
@Entity(tableName = "printers")
data class PrinterEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "host") val host: String,
    @ColumnInfo(name = "port") val port: Int,
    @ColumnInfo(name = "columns") val columns: Int,
    @ColumnInfo(name = "has_drawer") val hasDrawer: Boolean,
    @ColumnInfo(name = "is_active") val isActive: Boolean,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
)

/**
 * Un trabajo de la cola de impresión (§4). La tabla nace en la versión 7 para no
 * migrar dos veces; la usa la entrega 2. `kind` y `status` son los nombres de
 * los enum del dominio.
 */
@Entity(
    tableName = "print_jobs",
    indices = [Index(value = ["status", "next_attempt_ts"]), Index(value = ["source_id"])],
)
data class PrintJobEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "source_id") val sourceId: String,
    @ColumnInfo(name = "station_id") val stationId: String?,
    @ColumnInfo(name = "is_copy") val isCopy: Boolean,
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "attempts") val attempts: Int,
    @ColumnInfo(name = "next_attempt_ts") val nextAttemptTs: Long,
    @ColumnInfo(name = "last_error") val lastError: String?,
    @ColumnInfo(name = "diverted") val diverted: Boolean,
    @ColumnInfo(name = "printed_on_printer_id") val printedOnPrinterId: String?,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "printed_ts") val printedTs: Long?,
    @ColumnInfo(name = "created_by_employee_id") val createdByEmployeeId: String,
    /** Versión 12: texto fijado al crear el original (el nombre del cliente de un ticket «a cuenta»); NULL en el resto. */
    @ColumnInfo(name = "extra_text") val extraText: String? = null,
)
