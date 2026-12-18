package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Acceso a los maestros de la clasificación del stock (versión 18). Nada se borra: la baja es `is_active = 0`. */
@Dao
interface StockMasterDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFamily(row: StockFamilyEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSupplier(row: SupplierEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLocation(row: LocationEntity)

    @Query("UPDATE stock_families SET name = :name, sort_order = :sortOrder, is_active = :isActive WHERE id = :id")
    suspend fun updateFamily(id: String, name: String, sortOrder: Int, isActive: Boolean)

    @Query("UPDATE suppliers SET name = :name, sort_order = :sortOrder, is_active = :isActive WHERE id = :id")
    suspend fun updateSupplier(id: String, name: String, sortOrder: Int, isActive: Boolean)

    @Query("UPDATE locations SET name = :name, sort_order = :sortOrder, is_active = :isActive WHERE id = :id")
    suspend fun updateLocation(id: String, name: String, sortOrder: Int, isActive: Boolean)

    @Query("SELECT * FROM stock_families ORDER BY sort_order, name, id")
    suspend fun families(): List<StockFamilyEntity>

    @Query("SELECT * FROM suppliers ORDER BY sort_order, name, id")
    suspend fun suppliers(): List<SupplierEntity>

    @Query("SELECT * FROM locations ORDER BY sort_order, name, id")
    suspend fun locations(): List<LocationEntity>

    @Query("SELECT * FROM stock_families ORDER BY sort_order, name, id")
    fun observeFamilies(): Flow<List<StockFamilyEntity>>

    @Query("SELECT * FROM suppliers ORDER BY sort_order, name, id")
    fun observeSuppliers(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM locations ORDER BY sort_order, name, id")
    fun observeLocations(): Flow<List<LocationEntity>>

    @Query("SELECT * FROM stock_families WHERE id = :id")
    suspend fun family(id: String): StockFamilyEntity?

    @Query("SELECT * FROM suppliers WHERE id = :id")
    suspend fun supplier(id: String): SupplierEntity?

    @Query("SELECT * FROM locations WHERE id = :id")
    suspend fun location(id: String): LocationEntity?
}
