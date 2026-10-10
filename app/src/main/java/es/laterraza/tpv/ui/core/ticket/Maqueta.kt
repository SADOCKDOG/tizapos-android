package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DesgloseIva
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.venta.desgloseIva
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Columnas de papel. 42 es lo habitual en una térmica de 80 mm con la letra
 * pequeña; la fase 2 lo ajustará a la impresora que se compre.
 */
const val ANCHO_PAPEL = 42

/** Aviso de la venta simplificada por encima del límite: largo para pantalla, corto para caber en el papel. */
const val AVISO_LIMITE_PANTALLA = "Más de 3.000 €: conviene hacer factura completa."
const val AVISO_LIMITE_PAPEL = "Más de 3.000 €: conviene factura completa."

data class Emisor(val nombre: String, val nif: String)

/**
 * Datos de ejemplo hasta que el asesor confirme los fiscales (decisión abierta 3
 * de la especificación). Los reales no van en el código: están en PRIVATE/ y
 * llegarán por configuración.
 */
val EMISOR_EJEMPLO = Emisor("Bar La Terraza", "NIF pendiente")

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/** Factura simplificada, tal como saldrá por la impresora en la fase 2. */
fun maquetaTicket(venta: Venta, emisor: Emisor, zona: ZoneId, ancho: Int = ANCHO_PAPEL): List<String> = buildList {
    cabecera(emisor, ancho)
    add(fila("Factura simplificada", venta.ticket, ancho))
    add(fecha(venta.ts, zona))
    add(raya(ancho))
    venta.lineas.forEach { l ->
        add(filaProducto(l.cantidad, l.nombre, l.nombreFormato, l.esInvitacion, l.importe, ancho))
    }
    pie(venta.total, venta.desglose, ancho)
    add(raya(ancho))
    venta.pago.entregado?.let { add(fila("Entregado", it.format(), ancho)) }
    venta.pago.cambio?.let { add(fila("Cambio", it.format(), ancho)) }
    if (venta.superaLimiteSimplificada) {
        add("")
        add(AVISO_LIMITE_PAPEL)
    }
    add("")
    add(centrado("Gracias por su visita", ancho))
}

/** Precuenta: sin número y con «NO ES FACTURA» arriba y abajo. */
fun maquetaPrecuenta(
    cuenta: Cuenta,
    titulo: String,
    ts: Long,
    emisor: Emisor,
    zona: ZoneId,
    ancho: Int = ANCHO_PAPEL,
): List<String> = buildList {
    cabecera(emisor, ancho)
    add(centrado(NO_ES_FACTURA, ancho))
    add(fila("Precuenta", titulo, ancho))
    add(fecha(ts, zona))
    add(raya(ancho))
    cuenta.lineasVivas.forEach { l ->
        add(filaProducto(l.cantidad, l.nombre, l.nombreFormato, l.esInvitacion, l.importe, ancho))
    }
    pie(cuenta.total(), cuenta.desgloseIva(), ancho)
    add("")
    add(centrado(NO_ES_FACTURA, ancho))
}

/** Texto a la izquierda e importe a la derecha; el texto se corta si no cabe. */
internal fun fila(izq: String, der: String, ancho: Int): String {
    val hueco = ancho - der.length - 1
    val texto = if (izq.length > hueco) izq.take(hueco - 1) + "…" else izq
    return texto.padEnd(ancho - der.length) + der
}

private const val NO_ES_FACTURA = "*** NO ES FACTURA ***"

private fun MutableList<String>.cabecera(emisor: Emisor, ancho: Int) {
    add(centrado(emisor.nombre, ancho))
    add(centrado(emisor.nif, ancho))
    add(raya(ancho))
}

private fun MutableList<String>.pie(total: Cents, desglose: List<DesgloseIva>, ancho: Int) {
    add(raya(ancho))
    add(fila("TOTAL", total.format(), ancho))
    add(columnas("IVA", "Base", "Cuota", ancho))
    desglose.forEach { d -> add(columnas("${d.iva.percent} %", d.base.format(), d.cuota.format(), ancho)) }
}

private fun filaProducto(
    cantidad: Int,
    nombre: String,
    formato: String,
    invitacion: Boolean,
    importe: Cents,
    ancho: Int,
): String {
    val texto = buildString {
        append("$cantidad x $nombre")
        if (formato != nombre) append(" ($formato)")
        if (invitacion) append(" (invitación)")
    }
    return fila(texto, importe.format(), ancho)
}

private fun columnas(a: String, b: String, c: String, ancho: Int): String {
    val col = ancho / 3
    return a.padEnd(ancho - 2 * col) + b.padStart(col) + c.padStart(col)
}

private fun centrado(texto: String, ancho: Int): String =
    " ".repeat(((ancho - texto.length) / 2).coerceAtLeast(0)) + texto

private fun raya(ancho: Int): String = "-".repeat(ancho)

private fun fecha(ts: Long, zona: ZoneId): String = FECHA.format(Instant.ofEpochMilli(ts).atZone(zona))
