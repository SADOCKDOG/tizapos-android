package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Franjas, no disponibles, agotados, ofertas del día y ajustes. Nada se borra: los no
 * disponibles se desactivan y los agotados y las ofertas se cierran con hora y autor.
 */
@Dao
interface GestionDao {

    @Query("SELECT * FROM format_names ORDER BY sort_order")
    fun observeFormatNames(): Flow<List<FormatNameEntity>>

    @Query("SELECT * FROM format_names ORDER BY sort_order")
    suspend fun formatNames(): List<FormatNameEntity>

    @Upsert
    suspend fun upsertFormatName(row: FormatNameEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFormatNamesIgnore(rows: List<FormatNameEntity>)

    @Query("UPDATE format_names SET is_active = :active WHERE id = :id")
    suspend fun setFormatNameActive(id: String, active: Boolean)

    @Query("SELECT * FROM courses ORDER BY sort_order")
    fun observeCourses(): Flow<List<CourseEntity>>

    @Upsert
    suspend fun upsertCourse(row: CourseEntity)

    @Query("UPDATE courses SET is_active = :active WHERE id = :id")
    suspend fun setCourseActive(id: String, active: Boolean)

    /** Mantiene la copia `name` de los formatos al renombrar el maestro. */
    @Query("UPDATE product_formats SET name = :name WHERE format_name_id = :id")
    suspend fun renameFormatsOf(id: String, name: String)

    @Query("SELECT * FROM service_slots ORDER BY sort_order")
    fun observeSlots(): Flow<List<ServiceSlotEntity>>

    @Query("SELECT * FROM service_slots ORDER BY sort_order")
    suspend fun slots(): List<ServiceSlotEntity>

    @Query("SELECT * FROM service_slots WHERE id = :id")
    suspend fun slot(id: String): ServiceSlotEntity?

    @Upsert
    suspend fun upsertSlot(row: ServiceSlotEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSlotsIgnore(rows: List<ServiceSlotEntity>)

    @Query("SELECT * FROM slot_unavailable WHERE is_active = 1")
    fun observeUnavailable(): Flow<List<SlotUnavailableEntity>>

    @Query("SELECT * FROM slot_unavailable")
    suspend fun unavailable(): List<SlotUnavailableEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUnavailableIgnore(row: SlotUnavailableEntity)

    @Query("UPDATE slot_unavailable SET is_active = :active WHERE slot_id = :slotId AND product_id = :productId")
    suspend fun setUnavailable(slotId: String, productId: String, active: Boolean)

    @Query("SELECT * FROM sold_out WHERE cleared_ts IS NULL AND until_ts > :since")
    fun observeSoldOut(since: Long): Flow<List<SoldOutEntity>>

    @Query("SELECT * FROM sold_out WHERE product_id = :productId AND cleared_ts IS NULL AND until_ts > :now ORDER BY from_ts DESC LIMIT 1")
    suspend fun activeSoldOut(productId: String, now: Long): SoldOutEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSoldOut(row: SoldOutEntity)

    @Query("UPDATE sold_out SET cleared_ts = :ts, cleared_by = :by WHERE id = :id AND cleared_ts IS NULL")
    suspend fun clearSoldOut(id: String, ts: Long, by: String)

    @Query("SELECT * FROM daily_offers WHERE cleared_ts IS NULL AND until_ts > :since")
    fun observeOffers(since: Long): Flow<List<DailyOfferEntity>>

    @Query("SELECT * FROM daily_offers WHERE product_id = :productId AND cleared_ts IS NULL AND until_ts > :now ORDER BY from_ts DESC LIMIT 1")
    suspend fun activeOffer(productId: String, now: Long): DailyOfferEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOffer(row: DailyOfferEntity)

    @Query("UPDATE daily_offers SET cleared_ts = :ts, cleared_by = :by WHERE id = :id AND cleared_ts IS NULL")
    suspend fun clearOffer(id: String, ts: Long, by: String)

    @Query("SELECT value FROM settings WHERE `key` = :key")
    fun observeSetting(key: String): Flow<String?>

    @Query("SELECT value FROM settings WHERE `key` = :key")
    suspend fun setting(key: String): String?

    @Upsert
    suspend fun upsertSetting(row: SettingEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSettingsIgnore(rows: List<SettingEntity>)

    @Query("UPDATE prep_stations SET printer_id = :principal, backup_printer_id = :respaldo WHERE id = :id")
    suspend fun updateStationPrinters(id: String, principal: String?, respaldo: String?): Int
}
