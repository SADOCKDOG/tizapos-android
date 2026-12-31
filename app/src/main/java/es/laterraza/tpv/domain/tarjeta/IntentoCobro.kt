package es.laterraza.tpv.domain.tarjeta

import es.laterraza.tpv.domain.money.Cents

/** Estado de un cobro con tarjeta integrado. Se guarda por nombre en `card_payment_attempts.status`. */
enum class EstadoIntento { IN_PROGRESS, APPROVED, DECLINED, CANCELLED, UNKNOWN, FAILED }

/** Cómo se resolvió un intento: solo por el datáfono (AUTO) o con la palabra de un empleado (MANUAL). */
enum class ResolucionIntento { AUTO, MANUAL }

/** Quién cobra. Se guarda por nombre en `card_payment_attempts.provider`. */
enum class ProveedorTarjeta(
    /**
     * Lo que puede seguir vivo un cobro en el terminal aunque se pierda la comunicación (el cliente metiendo el PIN):
     * hasta entonces no se puede decir a mano que no se cobró.
     */
    val vidaCobroMs: Long,
) {
    SUMUP(0), FAKE(0), COMERCIA(180_000)
}

/**
 * Un intento de cobro con tarjeta contra una cuenta. Se guarda antes de llamar al proveedor y su estado solo
 * avanza (ver [pasarA]). Sin datos de tarjeta: ni número, ni caducidad, ni últimos dígitos.
 */
data class IntentoCobroTarjeta(
    val id: String,
    val cuentaId: String,
    val versionCuenta: Long,
    val importe: Cents,
    val proveedor: ProveedorTarjeta,
    /** El id que mandamos al proveedor; único. */
    val referenciaCliente: String,
    /** Nulo hasta que el proveedor la da. */
    val referenciaProveedor: String?,
    val estado: EstadoIntento,
    val codigoTransaccion: String?,
    val motivoDenegacion: String?,
    /** Nulo mientras no se resuelve. */
    val resolucion: ResolucionIntento?,
    val ventaId: String?,
    val creadoTs: Long,
    val actualizadoTs: Long,
    val empleadoId: String,
    val resueltoPor: String?,
) {
    /** Sin resolver: bloquea la cuenta (no se empieza otro cobro ni se cambia la cuenta). */
    val pendiente: Boolean
        get() = estado == EstadoIntento.IN_PROGRESS || estado == EstadoIntento.UNKNOWN

    /** El encargado lo resolvió a mano como «No se cobró». */
    val noCobradoAMano: Boolean
        get() = estado == EstadoIntento.FAILED && resolucion == ResolucionIntento.MANUAL
}

private fun transicionPermitida(desde: EstadoIntento, hasta: EstadoIntento): Boolean = when (desde) {
    EstadoIntento.IN_PROGRESS -> hasta != EstadoIntento.IN_PROGRESS
    EstadoIntento.UNKNOWN ->
        hasta == EstadoIntento.APPROVED || hasta == EstadoIntento.DECLINED ||
            hasta == EstadoIntento.CANCELLED || hasta == EstadoIntento.FAILED
    else -> false
}

/**
 * El intento en su nuevo [estado], con la hora [ts]. IN_PROGRESS pasa a cualquiera salvo a sí mismo; UNKNOWN pasa a
 * APPROVED, DECLINED, CANCELLED o FAILED; los demás son finales. Otra transición lanza [IllegalStateException].
 * Los datos que no se pasan (null) se conservan como estaban.
 */
fun IntentoCobroTarjeta.pasarA(
    estado: EstadoIntento,
    ts: Long,
    referenciaProveedor: String? = null,
    codigoTransaccion: String? = null,
    motivoDenegacion: String? = null,
    resolucion: ResolucionIntento? = null,
    ventaId: String? = null,
    resueltoPor: String? = null,
): IntentoCobroTarjeta {
    check(transicionPermitida(this.estado, estado)) { "Un intento ${this.estado} no puede pasar a $estado" }
    return copy(
        estado = estado,
        actualizadoTs = ts,
        referenciaProveedor = referenciaProveedor ?: this.referenciaProveedor,
        codigoTransaccion = codigoTransaccion ?: this.codigoTransaccion,
        motivoDenegacion = motivoDenegacion ?: this.motivoDenegacion,
        resolucion = resolucion ?: this.resolucion,
        ventaId = ventaId ?: this.ventaId,
        resueltoPor = resueltoPor ?: this.resueltoPor,
    )
}
