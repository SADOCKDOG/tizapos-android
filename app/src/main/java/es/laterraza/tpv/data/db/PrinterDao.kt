package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PrinterDao {
    /** Las activas primero; dentro, por nombre. */
    @Query("SELECT * FROM printers ORDER BY is_active DESC, name, created_ts")
    fun observeAll(): Flow<List<PrinterEntity>>

    @Query("SELECT * FROM printers ORDER BY is_active DESC, name, created_ts")
    suspend fun all(): List<PrinterEntity>

    @Query("SELECT * FROM printers WHERE id = :id")
    suspend fun byId(id: String): PrinterEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(row: PrinterEntity)

    @Update
    suspend fun update(row: PrinterEntity)

    /** Los puestos que la tienen como principal o de respaldo. */
    @Query("SELECT name FROM prep_stations WHERE printer_id = :id OR backup_printer_id = :id ORDER BY name")
    suspend fun stationsUsing(id: String): List<String>
}
