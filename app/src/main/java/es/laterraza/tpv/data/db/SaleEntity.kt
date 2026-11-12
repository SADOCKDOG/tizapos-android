package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Cabecera de una venta: los totales, no el detalle.
 *
 * Las líneas viven en [SaleLineEntity] y los pagos en [SalePaymentEntity]. El prototipo las guardaba como una cadena
 * JSON dentro de esta tabla, lo que obligaba a parsear todas las ventas en
 * memoria para responder a una pregunta de reporting. Ver §6.3 del diseño.
 *
 * Los totales se guardan **ya calculados** además de poder reconstruirse desde
 * las líneas. Es denormalización deliberada: el ticket emitido no debe cambiar
 * aunque alguien corrija un cálculo del dominio mañana. El histórico fiscal es
 * inmutable por definición, y esto lo blinda a nivel de dato, no solo de código.
 *
 * La FK hacia `sale_lines` va en [SaleLineEntity], no aquí: la relación la
 * declara la tabla hija, que es la que tiene la columna `sale_id`.
 *
 * Ver docs/diseno/2026-10-09-terraza-tpv-design.md §6.3
 */
@Entity(
    tableName = "sales",
    foreignKeys = [
        // La declara ESTA tabla porque es la que tiene la columna: la relación la
        // define siempre la tabla hija, la que guarda la clave foránea.
        ForeignKey(
            entity = CashShiftEntity::class,
            parentColumns = ["id"],
            childColumns = ["shift_id"],
            // Sin acción en el borrado (NO ACTION, el valor por defecto) a
            // propósito: no se puede eliminar un turno que ya tiene ventas. El
            // arqueo de la fase 4 compara contra esas ventas, y borrarlas dejaría
            // el turno con un descuadre imposible de explicar.
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [
        Index(value = ["ticket_number"], unique = true),
        // La pareja serie y número es la identidad fiscal del ticket: única.
        Index(value = ["series_id", "number"], unique = true),
        Index(value = ["order_id"]),
        Index(value = ["ts"]),
        Index(value = ["sync_state"]),
        // El arqueo lista las ventas de un turno; sin este índice sería un
        // escaneo completo de la tabla en cada cierre.
        Index(value = ["shift_id"]),
        Index(value = ["issuer_id"]),
    ],
)
data class SaleEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    /** Número de ticket correlativo y único. */
    @ColumnInfo(name = "ticket_number")
    val ticketNumber: String,

    /** Instante de la venta en epoch millis UTC. */
    @ColumnInfo(name = "ts")
    val timestamp: Long,

    /** Cuenta cobrada. Sin clave foránea; ver OrderEntity.saleId. */
    @ColumnInfo(name = "order_id")
    val orderId: String,

    @ColumnInfo(name = "series_id")
    val seriesId: String,

    @ColumnInfo(name = "number")
    val number: Long,

    @ColumnInfo(name = "subtotal_cents")
    val subtotalCents: Long,

    /** Suma de todas las cuotas de IVA de las líneas. */
    @ColumnInfo(name = "vat_cents")
    val vatCents: Long,

    @ColumnInfo(name = "total_cents")
    val totalCents: Long,

    @ColumnInfo(name = "status")
    val status: String,

    /** Quién cobró. Sustituye a `operator_id`. */
    @ColumnInfo(name = "employee_id")
    val employeeId: String,

    @ColumnInfo(name = "device_id")
    val deviceId: String,

    /**
     * Turno de caja al que pertenece la venta.
     *
     * **Nullable a propósito.** Se puede cobrar sin turno abierto, y esa venta
     * es válida: el bar no puede dejar de aceptar a un cliente porque nadie abrió
     * caja. Lo que ocurre es que queda fuera de todo arqueo posterior, y por eso
     * `funciones.md` obliga a avisar de ello al cerrar.
     *
     * Existe porque el arqueo necesita saber a qué turno pertenece cada venta. Sin
     * esta columna no hay forma de comparar el efectivo contado con el esperado,
     * y el descuadre —que es justo lo que el arqueo sirve para detectar— sería
     * imposible de calcular.
     *
     * En la fase 1 siempre es nulo; los turnos llegan en la fase 4.
     */
    @ColumnInfo(name = "shift_id")
    val shiftId: String?,

    /** Referencia al registro fiscal si esta venta ya tiene uno. */
    @ColumnInfo(name = "fiscal_record_id")
    val fiscalRecordId: String?,

    /** Estado de la sincronización con el servidor. Ver `SyncState`. */
    @ColumnInfo(name = "sync_state")
    val syncState: String,

    /** Versión del emisor vigente al cobrar (`issuer_versions.id`); NULL en las ventas anteriores a la versión 5. */
    @ColumnInfo(name = "issuer_id") val issuerId: String? = null,

    /**
     * Ficha del cliente (`client_accounts.id`) en una venta «a cuenta»; NULL en el resto y en las ventas anteriores
     * a la versión 12. Solo el id: el nombre vive en la ficha y en el papel.
     */
    @ColumnInfo(name = "client_id") val clientId: String? = null,
)