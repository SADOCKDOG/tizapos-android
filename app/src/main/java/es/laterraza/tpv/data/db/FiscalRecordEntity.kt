package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Registro fiscal de una venta dentro de la cadena del SIF (RRSIF / VeriFactu).
 *
 * El RD 1007/2023 exige una cadena de hashes: cada registro lleva su **huella**
 * y la **huella del registro anterior**. Para calcularla hace falta acceder al
 * registro previo de forma fiable y en orden. Por eso tiene tabla propia en vez
 * de vivir dentro del JSON de la venta: aquí el índice es lo que garantiza el
 * encadenamiento, no el orden de lectura de un TEXT.
 *
 * **La columna `huella` ([ownHuella]) es la huella propia de este registro, y
 * `prev_huella` ([prevHuella]) la del registro anterior** (vacía en el primero).
 * Los dos campos están separados a propósito: así no se confunde una con otra al
 * encadenar.
 *
 * **Por qué [payloadJson] es texto y no un converter a una estructura Kotlin.**
 * Es la representación exacta que se firmará y, en su día, se enviará a la AEAT.
 * Si el tipo que usamos internamente cambia, el payload firmado no debe cambiar
 * con él. Guardarlo como texto lo blinda. Se valida al escribir y al enviar, no
 * al leer.
 *
 * Ver docs/diseno/2026-10-09-terraza-tpv-design.md §6.3 y §6.5
 */
@Entity(
    tableName = "fiscal_records",
    indices = [
        Index(value = ["invoice_id"], unique = true),
        Index(value = ["aeat_status"]),
    ],
)
data class FiscalRecordEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    /** Identificador del registro según el modelo de la AEAT. */
    @ColumnInfo(name = "invoice_id")
    val invoiceId: String,

    /** Hash calculado sobre ESTE registro. */
    @ColumnInfo(name = "huella")
    val ownHuella: String,

    /** Hash del registro ANTERIOR en la cadena. Vacío en el primero. */
    @ColumnInfo(name = "prev_huella")
    val prevHuella: String,

    /**
     * Contenido exacto que se firma y se envía, en JSON. Inmutable una vez
     * escrito: si hay que corregirlo se anula y se rehace, no se edita.
     */
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,

    /** Fragmento RegistroFactura exacto e inmutable para reintentos; vacío solo en histórico. */
    @ColumnInfo(name = "xml_payload", defaultValue = "''")
    val xmlPayload: String = "",

    /** Contenido del QR de verificación que debe imprimirse en el ticket. */
    @ColumnInfo(name = "qr_payload")
    val qrPayload: String,

    /** Firma del registro. */
    @ColumnInfo(name = "signature")
    val signature: String,

    /** Instante de envío a la AEAT. Nulo mientras no se ha enviado. */
    @ColumnInfo(name = "sent_at")
    val sentAt: Long?,

    /** Respuesta de la AEAT. Nulo hasta entonces. Ver `AeatStatus`. */
    @ColumnInfo(name = "aeat_status")
    val aeatStatus: String,
)
