package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Sala, pases, puestos y empleados. Ver la especificación de la fase 1, §3.2.

/** Zona del bar. [hasTables] es falso en Barra: sus cuentas no tienen mesa. */
@Entity(tableName = "dining_areas")
data class DiningAreaEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "has_tables") val hasTables: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

@Entity(
    tableName = "tables",
    foreignKeys = [
        ForeignKey(entity = DiningAreaEntity::class, parentColumns = ["id"], childColumns = ["area_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["area_id"])],
)
data class TableEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "area_id") val areaId: String,
    /** Lo que se ve en el plano: "I1", "T4". */
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "seats") val seats: Int,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

/** Pase. Si [fireOnSend] es falso, lo enviado espera a que el camarero lo marche. */
@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "fire_on_send") val fireOnSend: Boolean,
    /** Minutos en espera a partir de los cuales la Sala avisa; null, sin aviso. */
    @ColumnInfo(name = "hold_warning_minutes") val holdWarningMinutes: Int? = null,
    /** Nunca se borra: `is_active = 0` (versión 6). */
    @ColumnInfo(name = "is_active", defaultValue = "1") val isActive: Boolean = true,
)

/**
 * Puesto de preparación. Con [notifyBarOrders] falso, lo de este puesto en una
 * cuenta de barra no genera comanda: lo sirve el barman en el momento.
 */
@Entity(tableName = "prep_stations")
data class PrepStationEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    /** Impresora de comandas (fase 2). */
    @ColumnInfo(name = "printer_id") val printerId: String? = null,
    @ColumnInfo(name = "backup_printer_id") val backupPrinterId: String? = null,
    @ColumnInfo(name = "notify_bar_orders") val notifyBarOrders: Boolean,
    /** Sin cocina abierta, lo de este puesto no se puede pedir. */
    @ColumnInfo(name = "is_kitchen", defaultValue = "0") val isKitchen: Boolean = false,
)

/** En la fase 1 solo existe «Encargado», sin PIN. El PIN y los roles llegan en la fase 4. */
@Entity(tableName = "employees")
data class EmployeeEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "role") val role: String,
    @ColumnInfo(name = "pin_hash") val pinHash: String? = null,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
    /** Primera jornada de negocio en la que trabaja, ISO `yyyy-MM-dd` (versión 10). `''` = desde siempre. */
    @ColumnInfo(name = "valid_from", defaultValue = "''") val validFrom: String = "",
    /** Última jornada en la que trabaja, ISO `yyyy-MM-dd`; null = indefinido (versión 10). */
    @ColumnInfo(name = "valid_to") val validTo: String? = null,
)
