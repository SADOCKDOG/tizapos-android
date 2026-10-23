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

    @Query("UPDATE employees SET name = :name, role = :role, is_active = :active WHERE id = :id")
    suspend fun updateEmployee(id: String, name: String, role: String, active: Boolean)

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
}
