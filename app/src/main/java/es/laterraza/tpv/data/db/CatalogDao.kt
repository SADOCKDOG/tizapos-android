package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Carta, sala, pases, puestos y motivos de anulación.
 *
 * Las lecturas que ve la pantalla devuelven [Flow] para que se actualice sola.
 * Los inserts de la carta van con ABORT: un identificador repetido en la
 * semilla es un error y tiene que verse. Los de los datos de referencia
 * (empleados, motivos) van con IGNORE porque `Inicializador` los vuelve a
 * insertar en cada arranque. La carta se edita con `@Update` y las bajas
 * son `is_active = 0`: aquí no se borra nada.
 */
@Dao
interface CatalogDao {

    @Query("SELECT * FROM families WHERE is_active = 1 ORDER BY sort_order, name")
    fun observeFamilies(): Flow<List<FamilyEntity>>

    @Query(
        "SELECT p.* FROM products p JOIN families f ON f.id = p.family_id " +
            "WHERE p.is_active = 1 AND f.is_active = 1 ORDER BY p.sort_order, p.name",
    )
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM product_formats WHERE is_active = 1 ORDER BY product_id, sort_order")
    fun observeFormats(): Flow<List<ProductFormatEntity>>

    @Query("SELECT * FROM product_allergens WHERE is_active = 1")
    fun observeAllergens(): Flow<List<ProductAllergenEntity>>

    @Query("SELECT * FROM note_presets WHERE is_active = 1 ORDER BY sort_order")
    fun observeNotes(): Flow<List<NotePresetEntity>>

    @Query("SELECT * FROM dining_areas WHERE is_active = 1 ORDER BY sort_order")
    fun observeAreas(): Flow<List<DiningAreaEntity>>

    @Query("SELECT * FROM tables WHERE is_active = 1 ORDER BY sort_order, name")
    fun observeTables(): Flow<List<TableEntity>>

    @Query("SELECT p.* FROM products p JOIN families f ON f.id = p.family_id WHERE p.id = :id AND p.is_active = 1 AND f.is_active = 1")
    suspend fun product(id: String): ProductEntity?

    @Query("SELECT * FROM product_formats WHERE product_id = :productId AND is_active = 1 ORDER BY sort_order")
    suspend fun formatsOf(productId: String): List<ProductFormatEntity>

    @Query("SELECT * FROM product_allergens WHERE product_id = :productId AND is_active = 1")
    suspend fun allergensOf(productId: String): List<ProductAllergenEntity>

    @Query("SELECT * FROM tables WHERE id = :id")
    suspend fun table(id: String): TableEntity?

    /** La zona sin mesas. Solo hay una: Barra. */
    @Query("SELECT * FROM dining_areas WHERE has_tables = 0 AND is_active = 1 ORDER BY sort_order LIMIT 1")
    suspend fun barArea(): DiningAreaEntity?

    @Query("SELECT * FROM courses ORDER BY sort_order")
    suspend fun courses(): List<CourseEntity>

    @Query("SELECT * FROM courses ORDER BY sort_order")
    fun observeCourses(): Flow<List<CourseEntity>>

    @Query("SELECT * FROM prep_stations ORDER BY name")
    fun observeStations(): Flow<List<PrepStationEntity>>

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

    // Gestión: también lo dado de baja.

    @Query("SELECT * FROM families ORDER BY sort_order, name")
    fun observeAllFamilies(): Flow<List<FamilyEntity>>

    @Query("SELECT * FROM products ORDER BY sort_order, name")
    fun observeAllProducts(): Flow<List<ProductEntity>>

    // Todos los formatos, también los dados de baja: la gestión decide cuáles enseña.
    @Query("SELECT * FROM product_formats ORDER BY product_id, sort_order")
    fun observeAllFormats(): Flow<List<ProductFormatEntity>>

    @Query("SELECT * FROM product_allergens WHERE is_active = 1")
    fun observeActiveAllergens(): Flow<List<ProductAllergenEntity>>

    @Query("SELECT * FROM families ORDER BY sort_order, name")
    suspend fun allFamilies(): List<FamilyEntity>

    @Query("SELECT * FROM products ORDER BY sort_order, name")
    suspend fun allProducts(): List<ProductEntity>

    // Todos los formatos, también los dados de baja.
    @Query("SELECT * FROM product_formats ORDER BY product_id, sort_order")
    suspend fun allFormats(): List<ProductFormatEntity>

    @Query("SELECT * FROM product_allergens WHERE is_active = 1")
    suspend fun allAllergens(): List<ProductAllergenEntity>

    @Query("SELECT * FROM families WHERE id = :id")
    suspend fun familyAny(id: String): FamilyEntity?

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun productAny(id: String): ProductEntity?

    @Query("SELECT * FROM product_formats WHERE id = :id")
    suspend fun formatAny(id: String): ProductFormatEntity?

    @Update
    suspend fun updateFamily(row: FamilyEntity)

    @Update
    suspend fun updateProduct(row: ProductEntity)

    @Update
    suspend fun updateFormat(row: ProductFormatEntity)

    @Query("UPDATE families SET is_active = :active WHERE id = :id")
    suspend fun setFamilyActive(id: String, active: Boolean)

    @Query("UPDATE products SET is_active = :active WHERE id = :id")
    suspend fun setProductActive(id: String, active: Boolean)

    @Query("SELECT * FROM dining_areas ORDER BY sort_order, name")
    fun observeAllAreas(): Flow<List<DiningAreaEntity>>

    @Query("SELECT * FROM dining_areas ORDER BY sort_order, name")
    suspend fun allAreas(): List<DiningAreaEntity>

    @Query("SELECT * FROM dining_areas WHERE id = :id")
    suspend fun areaAny(id: String): DiningAreaEntity?

    @Query("SELECT * FROM tables ORDER BY sort_order, name")
    fun observeAllTables(): Flow<List<TableEntity>>

    @Query("SELECT * FROM tables ORDER BY sort_order, name")
    suspend fun allTables(): List<TableEntity>

    @Query("SELECT COALESCE(MAX(sort_order), 0) FROM dining_areas")
    suspend fun maxAreaOrder(): Int

    @Update
    suspend fun updateArea(row: DiningAreaEntity)

    @Update
    suspend fun updateTable(row: TableEntity)

    @Query("UPDATE dining_areas SET is_active = :active WHERE id = :id")
    suspend fun setAreaActive(id: String, active: Boolean)

    @Query("UPDATE tables SET is_active = :active WHERE id = :id")
    suspend fun setTableActive(id: String, active: Boolean)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllergensIgnore(rows: List<ProductAllergenEntity>)

    @Query("UPDATE product_allergens SET is_active = CASE WHEN allergen IN (:codes) THEN 1 ELSE 0 END WHERE product_id = :productId")
    suspend fun setAllergensActive(productId: String, codes: List<String>)
}
