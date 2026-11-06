package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Cuentas, líneas y comandas por puesto.
 *
 * La comprobación de versión no está aquí sino en `RoomOrderRepository`, dentro
 * de una transacción: este DAO solo lee y escribe filas.
 *
 * Las líneas se guardan con [Upsert] y no con `REPLACE`: `REPLACE` borra la
 * fila antes de volver a insertarla, y ese borrado chocaría con la clave
 * foránea de `station_ticket_lines`.
 */
@Dao
interface OrderDao {

    @Query("SELECT * FROM orders WHERE status IN ('ABIERTA', 'PRECUENTA') ORDER BY opened_ts")
    fun observeOpen(): Flow<List<OrderEntity>>

    @Query(
        """
        SELECT order_lines.* FROM order_lines
        INNER JOIN orders ON orders.id = order_lines.order_id
        WHERE orders.status IN ('ABIERTA', 'PRECUENTA')
        ORDER BY order_lines.created_ts, order_lines.rowid
        """,
    )
    fun observeOpenLines(): Flow<List<OrderLineEntity>>

    @Query("SELECT * FROM orders WHERE status IN ('ABIERTA', 'PRECUENTA') ORDER BY opened_ts")
    suspend fun openOrders(): List<OrderEntity>

    @Query(
        """
        SELECT order_lines.* FROM order_lines
        INNER JOIN orders ON orders.id = order_lines.order_id
        WHERE orders.status IN ('ABIERTA', 'PRECUENTA')
        ORDER BY order_lines.created_ts, order_lines.rowid
        """,
    )
    suspend fun openLines(): List<OrderLineEntity>

    @Query("SELECT * FROM orders WHERE id = :id")
    fun observeOrder(id: String): Flow<OrderEntity?>

    @Query("SELECT * FROM order_lines WHERE order_id = :orderId ORDER BY created_ts, rowid")
    fun observeLines(orderId: String): Flow<List<OrderLineEntity>>

    @Query("SELECT * FROM orders WHERE id = :id")
    suspend fun order(id: String): OrderEntity?

    @Query("SELECT order_id FROM order_lines WHERE id = :lineId")
    suspend fun orderOfLine(lineId: String): String?

    /** Quién abrió cada cuenta de [ids]; solo las dos columnas, sin las líneas. */
    @Query("SELECT id, opened_by_employee_id FROM orders WHERE id IN (:ids)")
    suspend fun openedBy(ids: List<String>): List<QuienAbrioFila>

    @Query("SELECT * FROM order_lines WHERE order_id = :orderId ORDER BY created_ts, rowid")
    suspend fun lines(orderId: String): List<OrderLineEntity>

    @Query("SELECT * FROM orders WHERE table_id = :tableId AND status IN ('ABIERTA', 'PRECUENTA') LIMIT 1")
    suspend fun openOfTable(tableId: String): OrderEntity?

    /** Al renombrar o mover una mesa: solo sus cuentas abiertas; las cobradas y anuladas no se tocan. */
    @Query(
        "UPDATE orders SET table_name = :nombre, area_id = :zonaId, version = version + 1 " +
            "WHERE table_id = :mesaId AND status IN ('ABIERTA', 'PRECUENTA')",
    )
    suspend fun updateOpenOfTable(mesaId: String, nombre: String, zonaId: String)

    @Query("SELECT version FROM orders WHERE id = :id")
    suspend fun version(id: String): Long?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrder(order: OrderEntity)

    @Update
    suspend fun updateOrder(order: OrderEntity)

    @Upsert
    suspend fun upsertLines(lines: List<OrderLineEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTickets(tickets: List<StationTicketEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTicketLines(lines: List<StationTicketLineEntity>)

    /** Último número de comanda de un puesto desde [since] (el inicio del día). */
    @Query("SELECT COALESCE(MAX(seq), 0) FROM station_tickets WHERE station_id = :stationId AND created_ts >= :since")
    suspend fun lastSeq(stationId: String, since: Long): Int

    @Query("SELECT * FROM station_tickets WHERE order_id = :orderId ORDER BY created_ts, rowid")
    suspend fun ticketsOf(orderId: String): List<StationTicketEntity>

    @Query("SELECT * FROM station_ticket_lines WHERE station_ticket_id = :ticketId")
    suspend fun ticketLinesOf(ticketId: String): List<StationTicketLineEntity>
}

/** Una fila de [OrderDao.openedBy]. */
data class QuienAbrioFila(
    @androidx.room.ColumnInfo(name = "id") val id: String,
    @androidx.room.ColumnInfo(name = "opened_by_employee_id") val empleadoId: String,
)
