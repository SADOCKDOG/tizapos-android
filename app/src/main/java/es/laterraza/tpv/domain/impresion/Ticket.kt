package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.emisor.cabeceraTicket
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DesgloseIva
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.venta.desgloseIva
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Columnas con las que se enseña el papel en pantalla; el papel real usa las de la impresora. */
const val COLUMNAS_PANTALLA = 48

/** Aviso de la venta simplificada por encima del límite: largo para pantalla, corto para caber en el papel. */
const val AVISO_LIMITE_PANTALLA = "Más de 3.000 €: conviene hacer factura completa."
const val AVISO_LIMITE_PAPEL = "Más de 3.000 €: conviene factura completa."

private const val NO_ES_FACTURA = "*** NO ES FACTURA ***"
const val ANCHO_QR_FISCAL_DOTS = 240
const val LEYENDA_QR_FISCAL = "Factura verificable en la sede electronica de la AEAT · VERI*FACTU"
private const val PAGADO_CON_TARJETA = "Pagado con tarjeta"
private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
private val GRANDE = Estilo(negrita = true, dobleAlto = true, dobleAncho = true, centrado = true)
private val CENTRADO = Estilo(centrado = true)

/** Cómo se llama la cuenta en la precuenta y en las listas: «Mesa I1», el nombre de la barra o «Barra». */
fun tituloCuenta(cuenta: Cuenta): String =
    if (cuenta.mesaId != null) "Mesa " + (cuenta.mesaNombre ?: "") else cuenta.nombre ?: "Barra"

/**
 * Factura simplificada; con [copia] lleva «COPIA» arriba (reimpresión). [numeroOperacion] es el número vigente de un
 * cobro con tarjeta manual, o el código de la operación de uno integrado: «Pagado con tarjeta · Op. <n>» (si no cabe
 * en una línea, «Op. <n>» va debajo).
 */
fun maquetaTicket(
    venta: Venta,
    emisor: Emisor?,
    zona: ZoneId,
    columnas: Int,
    copia: Boolean = false,
    numeroOperacion: String? = null,
    datosFactura: DatosFactura? = null,
    qrPayload: String? = null,
): Documento {
    val b = mutableListOf<Bloque>()
    val fiscal = datosFactura != null && !qrPayload.isNullOrBlank()
    if (fiscal) {
        require(venta.total > Cents.ZERO) { "La impresión fiscal no admite una factura de total cero." }
        require(venta.lineas.none { it.esInvitacion || it.importe == Cents.ZERO }) {
            "La impresión fiscal no admite invitaciones ni líneas de importe cero."
        }
    }
    if (copia) {
        b += Bloque.Texto("COPIA", GRANDE)
        b += Bloque.Salto
    }
    cabecera(b, emisor, columnas)
    val titulo = if (fiscal && datosFactura!!.tipoDocumento == TipoDocumentoFactura.COMPLETA_ART_6) {
        "Factura completa"
    } else {
        "Factura simplificada"
    }
    b += Bloque.Texto(fila(titulo, venta.ticket, columnas))
    b += Bloque.Texto(fecha(venta.ts, zona))
    if (fiscal) {
        val destinatario = datosFactura!!.destinatario
        if (destinatario != null) {
            partir("Destinatario: ${destinatario.nombreRazon}", columnas).forEach { b += Bloque.Texto(it) }
            partir(destinatario.domicilio, columnas).forEach { b += Bloque.Texto(it) }
            destinatario.identificacion?.let { identificacion ->
                val id = identificacion.nif ?: identificacion.idFiscalAlternativo
                id?.let { valor ->
                    partir("ID fiscal: $valor", columnas).forEach { b += Bloque.Texto(it) }
                }
            }
        }
    }
    b += Bloque.Raya
    venta.lineas.forEach { b += filaProducto(it.cantidad, it.nombre, it.nombreFormato, it.esInvitacion, it.importe, columnas) }
    pie(b, venta.total, venta.desglose, columnas)
    b += Bloque.Raya
    if (venta.pago.metodo == MetodoPago.A_CUENTA) {
        // «A cuenta» no lleva entregado ni cambio, aunque los trajera: se cobra después. El nombre, partido si no cabe.
        val texto = venta.clienteNombre?.trim()?.takeIf { it.isNotEmpty() }?.let { "A cuenta: $it" } ?: "A cuenta"
        partir(texto, columnas).forEach { b += Bloque.Texto(it) }
    } else if (venta.pago.metodo == MetodoPago.TARJETA_MANUAL || venta.pago.metodo == MetodoPago.TARJETA) {
        if (numeroOperacion == null) {
            b += Bloque.Texto(PAGADO_CON_TARJETA)
        } else {
            val operacion = "Op. $numeroOperacion"
            val junto = "$PAGADO_CON_TARJETA · $operacion"
            if (junto.length <= columnas) {
                b += Bloque.Texto(junto)
            } else {
                b += Bloque.Texto(PAGADO_CON_TARJETA)
                partir(operacion, columnas).forEach { b += Bloque.Texto(it) }
            }
        }
    } else {
        venta.pago.entregado?.let { b += Bloque.Texto(fila("Entregado", it.format(), columnas)) }
        venta.pago.cambio?.let { b += Bloque.Texto(fila("Cambio", it.format(), columnas)) }
    }
    if (!fiscal && venta.superaLimiteSimplificada) {
        b += Bloque.Salto
        b += Bloque.Texto(AVISO_LIMITE_PAPEL)
    }
    if (fiscal) {
        b += Bloque.Salto
        b += Bloque.Texto("QR tributario:", CENTRADO)
        b += Bloque.CodigoQr(qrPayload!!, ANCHO_QR_FISCAL_DOTS)
        partir(LEYENDA_QR_FISCAL, columnas).forEach { b += Bloque.Texto(it, CENTRADO) }
    }
    b += Bloque.Salto
    b += Bloque.Texto("Gracias por su visita", CENTRADO)
    b += Bloque.Raya
    b += Bloque.Salto
    b += Bloque.Corte
    return Documento(b)
}

/** Precuenta: sin número y con «NO ES FACTURA» arriba y abajo. */
fun maquetaPrecuenta(cuenta: Cuenta, titulo: String, ts: Long, emisor: Emisor?, zona: ZoneId, columnas: Int): Documento {
    val b = mutableListOf<Bloque>()
    cabecera(b, emisor, columnas)
    b += Bloque.Texto(NO_ES_FACTURA, CENTRADO)
    b += Bloque.Texto(fila("Precuenta", titulo, columnas))
    b += Bloque.Texto(fecha(ts, zona))
    b += Bloque.Raya
    cuenta.lineasVivas.forEach { b += filaProducto(it.cantidad, it.nombre, it.nombreFormato, it.esInvitacion, it.importe, columnas) }
    pie(b, cuenta.total(), cuenta.desgloseIva(), columnas)
    b += Bloque.Salto
    b += Bloque.Texto(NO_ES_FACTURA, CENTRADO)
    b += Bloque.Raya
    b += Bloque.Salto
    b += Bloque.Corte
    return Documento(b)
}

/** Lo que se ve en pantalla: lo mismo que sale en papel, sin estilos. */
fun Documento.lineas(columnas: Int): List<String> = bloques.mapNotNull { bl ->
    when (bl) {
        is Bloque.Texto -> {
            // El doble ancho ocupa dos columnas por carácter: se centra con lo que mide de verdad.
            val ocupa = bl.texto.length * if (bl.estilo.dobleAncho) 2 else 1
            if (bl.estilo.centrado) " ".repeat(((columnas - ocupa) / 2).coerceAtLeast(0)) + bl.texto else bl.texto
        }
        is Bloque.CodigoQr -> null
        Bloque.Raya -> "-".repeat(columnas)
        Bloque.Salto -> ""
        Bloque.Corte, Bloque.Cajon -> null
    }
}

internal fun cabecera(b: MutableList<Bloque>, emisor: Emisor?, columnas: Int) {
    cabeceraTicket(emisor, columnas).forEach { b += Bloque.Texto(it) }
    b += Bloque.Raya
}

private fun pie(b: MutableList<Bloque>, total: Cents, desglose: List<DesgloseIva>, columnas: Int) {
    b += Bloque.Raya
    b += Bloque.Texto(fila("TOTAL", total.format(), columnas))
    b += Bloque.Texto(tresColumnas("IVA", "Base", "Cuota", columnas))
    desglose.forEach { d -> b += Bloque.Texto(tresColumnas("${d.iva.percent} %", d.base.format(), d.cuota.format(), columnas)) }
}

private fun filaProducto(cantidad: Int, nombre: String, formato: String, invitacion: Boolean, importe: Cents, columnas: Int): Bloque {
    val texto = buildString {
        append("$cantidad x $nombre")
        if (formato != nombre) append(" ($formato)")
        if (invitacion) append(" (invitación)")
    }
    return Bloque.Texto(fila(texto, importe.format(), columnas))
}

private fun tresColumnas(a: String, b: String, c: String, columnas: Int): String {
    val col = columnas / 3
    return a.padEnd(columnas - 2 * col) + b.padStart(col) + c.padStart(col)
}

private fun fecha(ts: Long, zona: ZoneId): String = FECHA.format(Instant.ofEpochMilli(ts).atZone(zona))
