package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Una versión de un tramo de trabajo (versión 10). Corregir o anular inserta una fila nueva que apunta a la
 * anterior con [replacesId] y marca la anterior [superseded]. Las únicas escrituras sobre una fila son
 * rellenar [clockOut] de un tramo abierto y marcar [superseded]. Nada se borra.
 *
 * [businessDate] es la jornada de negocio de la entrada, ISO `yyyy-MM-dd`; [origin], [status] y [reason]
 * son los nombres de `OrigenTramo`, `EstadoTramo` y `MotivoCorreccion`.
 */
@Entity(
    tableName = "work_periods",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["id"],
            childColumns = ["employee_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [Index(value = ["employee_id"]), Index(value = ["business_date"])],
)
data class WorkPeriodEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "employee_id")
    val employeeId: String,

    @ColumnInfo(name = "business_date")
    val businessDate: String,

    @ColumnInfo(name = "clock_in")
    val clockIn: Long,

    /** null mientras está abierto. */
    @ColumnInfo(name = "clock_out")
    val clockOut: Long?,

    @ColumnInfo(name = "origin")
    val origin: String,

    /** La hora del dispositivo iba por detrás de lo último guardado al fichar. */
    @ColumnInfo(name = "clock_suspect")
    val clockSuspect: Boolean,

    @ColumnInfo(name = "replaces_id")
    val replacesId: String?,

    @ColumnInfo(name = "superseded")
    val superseded: Boolean,

    @ColumnInfo(name = "status")
    val status: String,

    @ColumnInfo(name = "reason")
    val reason: String?,

    @ColumnInfo(name = "note")
    val note: String?,

    @ColumnInfo(name = "corrected_by")
    val correctedBy: String?,

    @ColumnInfo(name = "corrected_ts")
    val correctedTs: Long?,
)
