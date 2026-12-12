package es.laterraza.tpv.data.db

/**
 * Estados de una venta. Se guardan como `String`, no como `enum` de Room.
 *
 * **Por qué no un `enum`.** Room mapea un `enum` por su `name` y **falla la
 * compilación** si el valor guardado ya no existe en el código, porque no puede
 * deserializarlo. Añadir un estado obligaría entonces a una migración que reescriba
 * filas ya guardadas. Con un `value class` sobre `String`, añadir un valor es
 * añadir una constante y nada más; los estados antiguos siguen leyéndose bien.
 *
 * Es el mismo motivo por el que los tipos de IVA son configurables (§6.2).
 *
 * Ver docs/diseno/2026-10-09-terraza-tpv-design.md §6.2
 */
@JvmInline
value class SaleStatus(val value: String) {
    companion object {
        /** Cobrada y pendiente de imprimir. */
        val COMPLETED = SaleStatus("completed")

        /** Anulada por el worker. Se conserva la fila, no se borra. */
        val VOIDED = SaleStatus("voided")

        /** Devolución. */
        val REFUNDED = SaleStatus("refunded")
    }
}

@JvmInline
value class SyncState(val value: String) {
    companion object {
        /** En la outbox, sin enviar. */
        val PENDING = SyncState("pending")

        /** Enviada y confirmada por el servidor. */
        val SYNCED = SyncState("synced")

        /** Reintentos agotados. Requiere intervención. Ver OutboxEntity.attempts. */
        val FAILED = SyncState("failed")
    }
}

@JvmInline
value class AeatStatus(val value: String) {
    companion object {
        /** Generado y encadenado, aún no enviado. */
        val PENDING = AeatStatus("pending")

        /** Enviado y aceptado por la AEAT. */
        val ACCEPTED = AeatStatus("accepted")

        /** Enviado y rechazado. Hay que corregir y reenviar. */
        val REJECTED = AeatStatus("rejected")

        /** AEAT aceptó el registro con errores/avisos que requieren atención. */
        val ACCEPTED_WITH_ERRORS = AeatStatus("accepted_with_errors")

        /** AEAT rechazó el registro; no se crea otra factura automáticamente. */
        val INCORRECT = AeatStatus("incorrect")

        /** El transporte falló y el mismo XML puede reintentarse según la respuesta. */
        val RETRYABLE = AeatStatus("retryable")

        /** Anulado por el SIF según el modelo de la AEAT. */
        val VOIDED = AeatStatus("voided")

        /** Cadena de ensayo (fase 8, entrega 1): se genera y se encadena, pero nada la envía. */
        val REHEARSAL = AeatStatus("rehearsal")
    }
}

@JvmInline
value class FiscalOutboxState(val value: String) {
    companion object {
        val PENDING = FiscalOutboxState("pending")
        val RESERVED = FiscalOutboxState("reserved")
        val SENT = FiscalOutboxState("sent")
        val ATTENTION = FiscalOutboxState("attention")
        val FAILED = FiscalOutboxState("failed")
    }
}
