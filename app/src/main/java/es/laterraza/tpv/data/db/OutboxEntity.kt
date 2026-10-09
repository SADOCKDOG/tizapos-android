package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Cola de salida: lo que aún no ha llegado al servidor.
 *
 * **El patrón es transaccional y es la clave del diseño offline-first.** Cuando el
 * cobra cierra una venta, la venta y su fila en esta tabla se escriben **en la
 * misma transacción de Room**. O las dos cosas existen, o ninguna. No existe el
 * estado intermedio en el que se ha cobrado y no queda rastro de que hay que
 * subirlo, ni el contrario en el que hay que subirlo y no se cobró.
 *
 * El `id` lo genera el cliente, con UUID, antes de insertar. Es también el
 * identificador de idempotencia que viaja al servidor: si el subidón responde
 * mal y se reintenta, el servidor reconoce el UUID y no duplica la venta.
 *
 * [nextAttemptTs] implementa el retroceso exponencial sin una dependencia de
 * más: cada fallo lo aleja en el tiempo y el worker solo mira lo que ya toca.
 *
 * Ver docs/diseno/2026-10-09-terraza-tpv-design.md §6.4
 */
@Entity(
    tableName = "outbox",
    indices = [
        Index(value = ["next_attempt_ts"]),
        Index(value = ["entity_type", "entity_id"]),
    ],
)
data class OutboxEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    /** Tipo de entidad afectada: `sale`, `cash_shift`, `fiscal_record`. */
    @ColumnInfo(name = "entity_type")
    val entityType: String,

    @ColumnInfo(name = "entity_id")
    val entityId: String,

    /** Cuerpo a enviar. */
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,

    @ColumnInfo(name = "created_ts")
    val createdTs: Long,

    @ColumnInfo(name = "attempts")
    val attempts: Int = 0,

    /** Instante a partir del cual se reintenta. El worker ignora lo que no ha tocado. */
    @ColumnInfo(name = "next_attempt_ts")
    val nextAttemptTs: Long,

    /** Último error, para diagnóstico en la pantalla de estado. */
    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
)