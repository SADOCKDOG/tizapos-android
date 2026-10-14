package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate

/**
 * Línea de una cuenta.
 *
 * Nombre, formato, precio, coste e IVA son **instantáneas**: si la carta cambia
 * después, lo ya pedido no cambia (ver la especificación, §2.3).
 */
data class LineaCuenta(
    val id: String,
    val productoId: String,
    val formatoId: String,
    val nombre: String,
    val nombreFormato: String,
    val cantidad: Int,
    val precioUnitario: Cents,
    val costeUnitario: Cents?,
    val iva: VatRate,
    val nota: String?,
    val paseId: String,
    val puestoId: String,
    val creadaTs: Long,
    val creadaPor: Actor,
    val estado: EstadoLinea = EstadoLinea.PENDIENTE,
    val esInvitacion: Boolean = false,
    val motivoInvitacion: String? = null,
    val enviadaTs: Long? = null,
    val marchadaTs: Long? = null,
    val anulacion: Anulacion? = null,
    /** Familia y maestro del formato en el momento de pedir; null en líneas anteriores a la versión 3. */
    val familiaId: String? = null,
    val nombreFamilia: String? = null,
    val nombreFormatoId: String? = null,
) {
    init {
        require(cantidad > 0) { "La cantidad tiene que ser positiva: $cantidad" }
    }

    val viva: Boolean get() = estado != EstadoLinea.ANULADA

    /** Lo que suma a la cuenta. Una anulada no suma; una invitada suma 0 porque su precio ya es 0. */
    val importe: Cents get() = if (viva) precioUnitario * cantidad else Cents.ZERO

    companion object {
        fun nueva(
            id: String,
            producto: Producto,
            formato: Formato,
            cantidad: Int,
            nota: String?,
            ts: Long,
            actor: Actor,
            familia: Familia? = null,
        ) = LineaCuenta(
            id = id,
            productoId = producto.id,
            formatoId = formato.id,
            nombre = producto.nombre,
            nombreFormato = formato.nombre,
            cantidad = cantidad,
            precioUnitario = formato.precio,
            costeUnitario = formato.coste,
            iva = producto.iva,
            nota = nota?.trim()?.takeIf { it.isNotEmpty() },
            paseId = producto.paseId,
            puestoId = producto.puestoId,
            creadaTs = ts,
            creadaPor = actor,
            familiaId = producto.familiaId,
            nombreFamilia = familia?.nombre,
            nombreFormatoId = formato.nombreId.ifEmpty { null },
        )
    }
}
