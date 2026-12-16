package es.laterraza.tpv.domain.venta

import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import java.util.Locale

/** `A_CUENTA` queda reservado para el fiado de la fase 4. En la fase 1 solo se usa EFECTIVO. */
enum class MetodoPago { EFECTIVO, TARJETA, TARJETA_MANUAL, A_CUENTA }

data class Pago(val metodo: MetodoPago, val importe: Cents, val entregado: Cents?, val cambio: Cents?) {
    companion object {
        fun efectivo(total: Cents, entregado: Cents): Pago {
            if (entregado < total) throw ErrorCuenta.ImporteInsuficiente(total, entregado)
            return Pago(MetodoPago.EFECTIVO, total, entregado, entregado - total)
        }

        /** El cambio que hay que dar, o null si todavía falta dinero. */
        fun cambio(total: Cents, entregado: Cents): Cents? = if (entregado >= total) entregado - total else null
    }
}

data class LineaVenta(
    val id: String,
    val productoId: String,
    val formatoId: String,
    val nombre: String,
    val nombreFormato: String,
    val cantidad: Int,
    val precioUnitario: Cents,
    val costeUnitario: Cents?,
    val iva: VatRate,
    val esInvitacion: Boolean,
    val familiaId: String? = null,
    val nombreFamilia: String? = null,
    val nombreFormatoId: String? = null,
    /** Clasificación AEAT explícita; null solo permite inferir S1 con tipo positivo. */
    val clasificacionFiscal: ClasificacionFiscalAeat? = null,
) {
    val importe: Cents get() = precioUnitario * cantidad
}

/**
 * Venta cobrada. Es inmutable: una vez emitida no se toca, se rectifica en una
 * serie aparte (RD 1619/2012, arts. 6 y 15; fase 4).
 */
data class Venta(
    val id: String,
    val serieId: String,
    val numero: Long,
    val cuentaId: String,
    val ts: Long,
    val empleadoId: String,
    val dispositivoId: String,
    val lineas: List<LineaVenta>,
    val pago: Pago,
    /** Versión de los datos del bar con que se emitió; null si aún no estaban escritos. */
    val emisorId: String? = null,
    /** Turno de caja en que se cobró; null en las ventas anteriores a la caja. */
    val turnoId: String? = null,
    /**
     * Nombre del cliente en una venta «a cuenta», solo en memoria: no se guarda en la base. El nombre impreso
     * viaja en el trabajo de impresión ([es.laterraza.tpv.domain.impresion.TrabajoImpresion.textoExtra]).
     */
    val clienteNombre: String? = null,
    /** Id de la ficha del cliente en una venta «a cuenta» (esquema 12); null en el resto y en las anteriores. */
    val clienteId: String? = null,
    /** Datos documentales elegidos para esta factura; no se deducen de la ficha de fiado. */
    val datosFactura: DatosFactura = DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA),
    /** URL QR fiscal inmutable recuperada del registro fiscal; null en tickets de ensayo/legacy. */
    val qrPayload: String? = null,
) {
    val ticket: String get() = numeroDeTicket(serieId, numero)
    val total: Cents get() = lineas.fold(Cents.ZERO) { acc, l -> acc + l.importe }
    val desglose: List<DesgloseIva> get() = desglosarIva(lineas.map { it.iva to it.importe })
    val base: Cents get() = desglose.fold(Cents.ZERO) { acc, d -> acc + d.base }
    val cuota: Cents get() = desglose.fold(Cents.ZERO) { acc, d -> acc + d.cuota }
    val superaLimiteSimplificada: Boolean get() = superaLimite(total)

    companion object {
        /**
         * Límite inclusivo de factura simplificada para operaciones elegibles de hostelería:
         * RD 1619/2012, art. 4.2.e. La emisión debe rechazar una simplificada por encima
         * de este importe y requerir factura completa.
         */
        val LIMITE_SIMPLIFICADA: Cents = Cents.of(3000)

        fun superaLimite(total: Cents): Boolean = total > LIMITE_SIMPLIFICADA

        fun numeroDeTicket(serie: String, numero: Long): String =
            String.format(Locale.ROOT, "%s-%06d", serie, numero)

        /** Crea la venta con las líneas vivas de la cuenta; las anuladas no se cobran. */
        fun deCuenta(
            cuenta: Cuenta,
            id: String,
            serieId: String,
            numero: Long,
            ts: Long,
            actor: Actor,
            pago: Pago,
            nuevoId: () -> String,
        ): Venta = deCuentaInterna(
            cuenta = cuenta,
            id = id,
            serieId = serieId,
            numero = numero,
            ts = ts,
            actor = actor,
            pago = pago,
            datosFactura = DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA),
            nuevoId = nuevoId,
            operacionFacturable = OperacionFacturable.HOSTELERIA_RESTAURACION,
            validarDatosFiscales = false,
        )

        /** Crea una venta asignando explícitamente su naturaleza documental fiscal. */
        fun deCuenta(
            cuenta: Cuenta,
            id: String,
            serieId: String,
            numero: Long,
            ts: Long,
            actor: Actor,
            pago: Pago,
            datosFactura: DatosFactura,
            nuevoId: () -> String,
            operacionFacturable: OperacionFacturable = OperacionFacturable.HOSTELERIA_RESTAURACION,
        ): Venta = deCuentaInterna(
            cuenta = cuenta,
            id = id,
            serieId = serieId,
            numero = numero,
            ts = ts,
            actor = actor,
            pago = pago,
            datosFactura = datosFactura,
            nuevoId = nuevoId,
            operacionFacturable = operacionFacturable,
            validarDatosFiscales = true,
        )

        /**
         * Compatibilidad con ventas `rehearsal` anteriores a la selección fiscal. El cobro
         * VERI*FACTU debe usar el overload que recibe [DatosFactura].
         */
        private fun deCuentaInterna(
            cuenta: Cuenta,
            id: String,
            serieId: String,
            numero: Long,
            ts: Long,
            actor: Actor,
            pago: Pago,
            datosFactura: DatosFactura,
            nuevoId: () -> String,
            operacionFacturable: OperacionFacturable,
            validarDatosFiscales: Boolean,
        ): Venta {
            val lineas = cuenta.lineasVivas.map { l ->
                LineaVenta(
                    id = nuevoId(), productoId = l.productoId, formatoId = l.formatoId,
                    nombre = l.nombre, nombreFormato = l.nombreFormato, cantidad = l.cantidad,
                    precioUnitario = l.precioUnitario, costeUnitario = l.costeUnitario,
                    iva = l.iva, esInvitacion = l.esInvitacion,
                    familiaId = l.familiaId, nombreFamilia = l.nombreFamilia, nombreFormatoId = l.nombreFormatoId,
                )
            }
            if (validarDatosFiscales) {
                val total = lineas.fold(Cents.ZERO) { acc, linea -> acc + linea.importe }
                val erroresFiscales = validarDatosFactura(datosFactura, total, operacionFacturable)
                require(erroresFiscales.isEmpty()) {
                    "Los datos fiscales no permiten emitir esta factura: $erroresFiscales"
                }
                require(serieId == serieDe(datosFactura.tipoDocumento)) {
                    "La serie $serieId no corresponde al documento ${datosFactura.tipoDocumento}."
                }
            }
            val venta = Venta(
                id, serieId, numero, cuenta.id, ts, actor.empleadoId, actor.dispositivoId, lineas, pago,
                datosFactura = datosFactura,
            )
            require(pago.importe == venta.total) {
                "El pago (${pago.importe.format()}) no cuadra con el total (${venta.total.format()})"
            }
            return venta
        }
    }
}
