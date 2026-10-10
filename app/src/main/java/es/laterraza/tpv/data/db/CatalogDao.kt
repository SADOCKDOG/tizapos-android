package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Carta, sala, pases, puestos y motivos de anulación.
 *
 * Las lecturas que ve la pantalla devuelven [Flow] para que se actualice sola.
 * Los inserts de la carta van con ABORT: un identificador repetido en la
 * semilla es un error y tiene que verse. Los de los datos de referencia
 * (empleados, motivos) van con IGNORE porque `Inicializador` los vuelve a
 * insertar en cada arranque. No hay `@Update` ni borrados en la fase 1: la
 * carta se edita en la fase 2.
 */
@Dao
interface CatalogDao {

    @Query("SELECT * FROM families WHERE is_active = 1 ORDER BY sort_order, name")
    fun observeFamilies(): Flow<List<FamilyEntity>>

    @Query("SELECT * FROM products WHERE is_active = 1 ORDER BY sort_order, name")
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM product_formats WHERE is_active = 1 ORDER BY product_id, sort_order")
    fun observeFormats(): Flow<List<ProductFormatEntity>>

    @Query("SELECT * FROM product_allergens")
    fun observeAllergens(): Flow<List<ProductAllergenEntity>>

    @Query("SELECT * FROM note_presets WHERE is_active = 1 ORDER BY sort_order")
    fun observeNotes(): Flow<List<NotePresetEntity>>

    @Query("SELECT * FROM dining_areas WHERE is_active = 1 ORDER BY sort_order")
    fun observeAreas(): Flow<List<DiningAreaEntity>>

    @Query("SELECT * FROM tables WHERE is_active = 1 ORDER BY sort_order, name")
    fun observeTables(): Flow<List<TableEntity>>

    @Query("SELECT * FROM products WHERE id = :id AND is_active = 1")
    suspend fun product(id: String): ProductEntity?

    @Query("SELECT * FROM product_formats WHERE product_id = :productId AND is_active = 1 ORDER BY sort_order")
    suspend fun formatsOf(productId: String): List<ProductFormatEntity>

    @Query("SELECT * FROM product_allergens WHERE product_id = :productId")
    suspend fun allergensOf(productId: String): List<ProductAllergenEntity>

    @Query("SELECT * FROM tables WHERE id = :id")
    suspend fun table(id: String): TableEntity?

    /** La zona sin mesas. Solo hay una: Barra. */
    @Query("SELECT * FROM dining_areas WHERE has_tables = 0 AND is_active = 1 ORDER BY sort_order LIMIT 1")
    suspend fun barArea(): DiningAreaEntity?

    @Query("SELECT * FROM courses ORDER BY sort_order")
    suspend fun courses(): List<CourseEntity>

    @Query("SELECT * FROM prep_stations ORDER BY name")
    suspend fun stations(): List<PrepStationEntity>

    @Query("SELECT * FROM void_reasons WHERE id = :id")
    suspend fun voidReason(id: String): VoidReasonEntity?

    @Query("SELECT * FROM void_reasons WHERE is_active = 1 ORDER BY sort_order")
    suspend fun voidReasons(): List<VoidReasonEntity>

    @Query("SELECT COUNT(*) FROM products")
    suspend fun countProducts(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFamilies(rows: List<FamilyEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProducts(rows: List<ProductEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFormats(rows: List<ProductFormatEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAllergens(rows: List<ProductAllergenEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNotes(rows: List<NotePresetEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAreas(rows: List<DiningAreaEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTables(rows: List<TableEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCourses(rows: List<CourseEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStations(rows: List<PrepStationEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEmployees(rows: List<EmployeeEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVoidReasons(rows: List<VoidReasonEntity>)
}
