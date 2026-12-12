package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "aeat_submissions")
data class AeatSubmissionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "request_xml") val requestXml: String?,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "received_ts") val receivedTs: Long?,
    @ColumnInfo(name = "id_peticion") val idPeticion: String?,
    val csv: String?,
    @ColumnInfo(name = "resultado_global") val resultadoGlobal: String?,
    @ColumnInfo(name = "tiempo_espera_envio") val tiempoEsperaEnvio: Int?,
    @ColumnInfo(name = "estado_transporte") val estadoTransporte: String,
    @ColumnInfo(name = "summary_json") val summaryJson: String?,
    @ColumnInfo(name = "lease_token") val leaseToken: String?,
    @ColumnInfo(name = "lease_until_ts") val leaseUntilTs: Long?,
)

@Entity(
    tableName = "aeat_submission_records",
    primaryKeys = ["submission_id", "record_id"],
    foreignKeys = [
        ForeignKey(
            entity = AeatSubmissionEntity::class,
            parentColumns = ["id"],
            childColumns = ["submission_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
        ForeignKey(
            entity = FiscalRecordEntity::class,
            parentColumns = ["id"],
            childColumns = ["record_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [Index("record_id")],
)
data class AeatSubmissionRecordEntity(
    @ColumnInfo(name = "submission_id") val submissionId: String,
    @ColumnInfo(name = "record_id") val recordId: String,
    val estado: String?,
    @ColumnInfo(name = "codigos_error") val codigosError: String?,
    @ColumnInfo(name = "mensajes_minimizados") val mensajesMinimizados: String?,
)
