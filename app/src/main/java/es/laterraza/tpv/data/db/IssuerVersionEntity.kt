package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Una versión de los datos fiscales del bar. Solo se insertan; la vigente es la de mayor `ts`. */
@Entity(tableName = "issuer_versions", indices = [Index(value = ["ts"])])
data class IssuerVersionEntity(
    @PrimaryKey val id: String,
    val ts: Long,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "trade_name") val tradeName: String?,
    @ColumnInfo(name = "holder_name") val holderName: String,
    val nif: String,
    @ColumnInfo(name = "address_line1") val addressLine1: String?,
    @ColumnInfo(name = "address_line2") val addressLine2: String?,
    val phone: String?,
)
