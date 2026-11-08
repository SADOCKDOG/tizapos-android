package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PersonalDao {
    @Query("SELECT * FROM employees ORDER BY is_active DESC, name")
    fun observeEmployees(): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees ORDER BY is_active DESC, name")
    suspend fun employees(): List<EmployeeEntity>

    @Query("SELECT * FROM employees WHERE id = :id")
    suspend fun employee(id: String): EmployeeEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEmployee(row: EmployeeEntity)

    @Query(
        "UPDATE employees SET name = :name, role = :role, is_active = :active, valid_from = :validFrom, valid_to = :validTo " +
            "WHERE id = :id",
    )
    suspend fun updateEmployee(id: String, name: String, role: String, active: Boolean, validFrom: String, validTo: String?)

    @Query("UPDATE employees SET pin_hash = :hash WHERE id = :id")
    suspend fun updatePin(id: String, hash: String)

    @Query("SELECT * FROM devices ORDER BY (revoked_ts IS NOT NULL), created_ts")
    fun observeDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE id = :id")
    suspend fun device(id: String): DeviceEntity?

    @Query("SELECT * FROM devices WHERE token_hash = :hash")
    suspend fun deviceByToken(hash: String): DeviceEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDevice(row: DeviceEntity)

    @Query("UPDATE devices SET name = :name, default_employee_id = :employeeId, revoked_ts = :revokedTs WHERE id = :id")
    suspend fun updateDevice(id: String, name: String, employeeId: String, revokedTs: Long?)

    @Query("UPDATE devices SET last_seen_ts = :ts WHERE id = :id")
    suspend fun touchDevice(id: String, ts: Long)

    // Tramos de trabajo (versión 10). Solo se escribe en una fila para cerrarla o marcarla sustituida.

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertWorkPeriod(row: WorkPeriodEntity)

    @Query(
        "UPDATE work_periods SET clock_out = :clockOut, clock_suspect = (clock_suspect OR :suspect) " +
            "WHERE id = :id AND clock_out IS NULL AND superseded = 0 AND status = 'VIGENTE'",
    )
    suspend fun closeWorkPeriod(id: String, clockOut: Long, suspect: Boolean): Int

    @Query("UPDATE work_periods SET superseded = 1 WHERE id = :id AND superseded = 0")
    suspend fun supersedeWorkPeriod(id: String): Int

    @Query("SELECT * FROM work_periods WHERE id = :id")
    suspend fun workPeriod(id: String): WorkPeriodEntity?

    /** La versión que sustituye a [id], si la hay. */
    @Query("SELECT * FROM work_periods WHERE replaces_id = :id")
    suspend fun workPeriodReplacing(id: String): WorkPeriodEntity?

    @Query(
        "SELECT * FROM work_periods WHERE employee_id = :employeeId AND clock_out IS NULL AND superseded = 0 " +
            "AND status = 'VIGENTE' ORDER BY clock_in DESC, id DESC LIMIT 1",
    )
    suspend fun openWorkPeriod(employeeId: String): WorkPeriodEntity?

    @Query(
        "SELECT * FROM work_periods WHERE superseded = 0 AND business_date BETWEEN :from AND :to " +
            "AND (:employeeId IS NULL OR employee_id = :employeeId) ORDER BY clock_in, id",
    )
    suspend fun currentWorkPeriods(employeeId: String?, from: String, to: String): List<WorkPeriodEntity>

    @Query(
        "SELECT * FROM work_periods WHERE superseded = 0 AND business_date BETWEEN :from AND :to " +
            "AND (:employeeId IS NULL OR employee_id = :employeeId) ORDER BY clock_in, id",
    )
    fun observeCurrentWorkPeriods(employeeId: String?, from: String, to: String): Flow<List<WorkPeriodEntity>>

    /** La hora más tardía apuntada en un tramo: entrada, salida o corrección. */
    @Query("SELECT MAX(MAX(clock_in, COALESCE(clock_out, clock_in), COALESCE(corrected_ts, clock_in))) FROM work_periods")
    suspend fun lastWorkPeriodTs(): Long?
}
