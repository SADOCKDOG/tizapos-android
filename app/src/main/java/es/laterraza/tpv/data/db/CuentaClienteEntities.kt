package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * La ficha de un cliente «a cuenta» (versión 11). Es persistente: vive de unos
 * días a otros y no se cierra nunca; su saldo baja al saldar. La baja es lógica
 * ([active] = 0): la ficha y sus movimientos no se borran nunca.
 *
 * [nickname] es el apodo opcional; [createdTs] es el instante del alta y
 * [createdBy] el empleado que lo dio de alta.
 */
@Entity(tableName = "client_accounts")
data class ClientAccountEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "nickname") val nickname: String?,
    @ColumnInfo(name = "active") val active: Boolean,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "created_by") val createdBy: String,
)

/**
 * Un movimiento de la cuenta de cliente (versión 11): el alta de una deuda
 * (cobro «a cuenta») o un pago posterior que la liquida. Es inmutable: un error
 * se corrige con otro movimiento, no editando.
 *
 * [type] lleva el `name` de `TipoMovimientoFiado` (`ALTA` o `PAGO`) como texto;
 * el importe ([amountCents]) es siempre mayor que cero: el signo lo da el tipo,
 * no el número. [saleId] es nulo en el alta de cliente sin venta, si la hubiese;
 * con venta para el `ALTA` y el `PAGO` de deuda. [deviceId] es nulo si el
 * movimiento no lo aporta el dispositivo.
 *
 * Versión 12: el `PAGO` guarda [paymentMethod] (`EFECTIVO` o `TARJETA_MANUAL`,
 * el `name` de `MetodoPago`), [shiftId] (el turno de caja en que entró el
 * dinero, sin clave foránea, como `sales.order_id`) y [receiptNumber] (el número
 * del justificante, único). Las tres son NULL en las altas y en los pagos
 * anteriores a la versión 12.
 */
@Entity(
    tableName = "account_movements",
    foreignKeys = [
        ForeignKey(
            entity = ClientAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["client_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["sale_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [
        Index(value = ["client_id"]),
        Index(value = ["sale_id"]),
        // El resumen de caja buscará los cobros de fiado de un turno.
        Index(value = ["shift_id"]),
        // Dos pagos no pueden compartir justificante; los NULL no chocan entre sí.
        Index(value = ["receipt_number"], unique = true),
    ],
)
data class AccountMovementEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "client_id") val clientId: String,
    @ColumnInfo(name = "type") val type: String,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    @ColumnInfo(name = "sale_id") val saleId: String?,
    @ColumnInfo(name = "ts") val ts: Long,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "device_id") val deviceId: String?,
    @ColumnInfo(name = "payment_method") val paymentMethod: String? = null,
    @ColumnInfo(name = "shift_id") val shiftId: String? = null,
    @ColumnInfo(name = "receipt_number") val receiptNumber: Long? = null,
)

/**
 * Acceso a las fichas de cliente y a sus movimientos (versión 11).
 *
 * Los movimientos salen por hora y, con la misma hora, en el orden en que se
 * guardaron (`rowid`): el saldo ya no depende del orden, pero la ficha sí lo
 * enseña.
 */
@Dao
interface CuentaClienteDao {
    @Query("SELECT * FROM client_accounts ORDER BY active DESC, name")
    fun observeClientAccounts(): Flow<List<ClientAccountEntity>>

    @Query("SELECT * FROM client_accounts ORDER BY active DESC, name")
    suspend fun clientAccounts(): List<ClientAccountEntity>

    @Query("SELECT * FROM client_accounts WHERE id = :id")
    suspend fun clientAccount(id: String): ClientAccountEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertClientAccount(row: ClientAccountEntity)

    @Query("UPDATE client_accounts SET name = :name, nickname = :nickname, active = :active WHERE id = :id")
    suspend fun updateClientAccount(id: String, name: String, nickname: String?, active: Boolean)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAccountMovement(row: AccountMovementEntity)

    @Query("SELECT * FROM account_movements WHERE client_id = :clientId ORDER BY ts, rowid")
    suspend fun accountMovements(clientId: String): List<AccountMovementEntity>

    @Query("SELECT * FROM account_movements WHERE client_id = :clientId ORDER BY ts, rowid")
    fun observeAccountMovements(clientId: String): Flow<List<AccountMovementEntity>>

    /** El libro entero, de todos los clientes: las listas con saldo cambian al fiar o saldar. */
    @Query("SELECT * FROM account_movements ORDER BY ts, rowid")
    fun observeAllAccountMovements(): Flow<List<AccountMovementEntity>>

    /** Los pagos que entraron en el turno de caja [shiftId], de todos los clientes, en el orden en que se dieron. */
    @Query("SELECT * FROM account_movements WHERE shift_id = :shiftId AND type = 'PAGO' ORDER BY ts, rowid")
    suspend fun paymentsOfShift(shiftId: String): List<AccountMovementEntity>

    /** El justificante más alto guardado en el libro; null si aún no hay ninguno. */
    @Query("SELECT MAX(receipt_number) FROM account_movements")
    suspend fun maxReceiptNumber(): Long?

    @Query("SELECT * FROM account_movements WHERE id = :id")
    suspend fun accountMovement(id: String): AccountMovementEntity?
}
