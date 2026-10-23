package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class CabeceraComandaFila(
    val kind: String,
    val station: String,
    val seq: Int,
    val ts: Long,
    val tableName: String?,
    val label: String?,
    val guests: Int?,
    val employee: String?,
)

data class LineaComandaFila(
    val course: String,
    val courseOrder: Int,
    val name: String,
    val format: String,
    val qty: Int,
    val notes: String?,
    val firedTs: Long?,
)

@Dao
interface PrintJobDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(rows: List<PrintJobEntity>)

    @Update
    suspend fun update(row: PrintJobEntity)

    @Query("SELECT * FROM print_jobs WHERE status = 'PENDIENTE' ORDER BY created_ts, rowid")
    fun observePending(): Flow<List<PrintJobEntity>>

    @Query("SELECT * FROM print_jobs WHERE status = 'PENDIENTE' ORDER BY created_ts, rowid")
    suspend fun pending(): List<PrintJobEntity>

    @Query("SELECT * FROM print_jobs WHERE source_id = :origenId ORDER BY created_ts, rowid")
    fun observeBySource(origenId: String): Flow<List<PrintJobEntity>>

    @Query("SELECT * FROM print_jobs WHERE id = :id")
    suspend fun byId(id: String): PrintJobEntity?

    @Query("SELECT * FROM print_jobs WHERE status = 'FALLIDO' AND created_ts >= :desde AND created_ts < :hasta ORDER BY created_ts, rowid")
    suspend fun failedBetween(desde: Long, hasta: Long): List<PrintJobEntity>

    @Query("SELECT * FROM print_jobs WHERE status = 'FALLIDO' AND created_ts >= :desde ORDER BY created_ts, rowid")
    fun observeFailedSince(desde: Long): Flow<List<PrintJobEntity>>

    @Query("UPDATE station_tickets SET printed_ts = :ts WHERE id = :id AND printed_ts IS NULL")
    suspend fun markPrinted(id: String, ts: Long)

    @Query(
        """
        SELECT st.kind AS kind, ps.name AS station, st.seq AS seq, st.created_ts AS ts,
               COALESCE(o.table_name, t.name) AS tableName, o.label AS label, o.guests AS guests, e.name AS employee
        FROM station_tickets st
        JOIN prep_stations ps ON ps.id = st.station_id
        JOIN orders o ON o.id = st.order_id
        LEFT JOIN tables t ON t.id = o.table_id
        LEFT JOIN employees e ON e.id = st.created_by_employee_id
        WHERE st.id = :id
        """,
    )
    suspend fun cabeceraComanda(id: String): CabeceraComandaFila?

    @Query(
        """
        SELECT c.name AS course, c.sort_order AS courseOrder, ol.name_snapshot AS name,
               ol.format_name_snapshot AS format, stl.qty AS qty, stl.notes AS notes, ol.fired_ts AS firedTs
        FROM station_ticket_lines stl
        JOIN order_lines ol ON ol.id = stl.order_line_id
        JOIN courses c ON c.id = ol.course_id
        WHERE stl.station_ticket_id = :id
        ORDER BY c.sort_order, ol.created_ts, ol.id
        """,
    )
    suspend fun lineasComanda(id: String): List<LineaComandaFila>
}
