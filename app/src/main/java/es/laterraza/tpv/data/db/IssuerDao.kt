package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IssuerDao {
    @Query("SELECT * FROM issuer_versions ORDER BY ts DESC, rowid DESC LIMIT 1")
    fun observeCurrent(): Flow<IssuerVersionEntity?>

    @Query("SELECT * FROM issuer_versions ORDER BY ts DESC, rowid DESC LIMIT 1")
    suspend fun current(): IssuerVersionEntity?

    @Query("SELECT * FROM issuer_versions WHERE id = :id")
    suspend fun byId(id: String): IssuerVersionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(row: IssuerVersionEntity)
}
