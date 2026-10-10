package es.laterraza.tpv.domain.venta

import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate

data class DesgloseIva(val iva: VatRate, val base: Cents, val cuota: Cents, val total: Cents)

/**
 * Agrupa los importes (con IVA incluido) por tipo y descompone cada grupo.
 *
 * Se suma primero y se descompone después, no línea a línea: así el redondeo
 * se hace una vez por tipo y base + cuota cuadran con el total del ticket.
 * Los tipos cuyo importe es cero (todo invitado) no se desglosan.
 */
fun desglosarIva(importes: List<Pair<VatRate, Cents>>): List<DesgloseIva> =
    importes
        .groupBy({ it.first }, { it.second })
        .map { (iva, cantidades) -> iva to cantidades.fold(Cents.ZERO) { acc, c -> acc + c } }
        .filter { (_, suma) -> !suma.isZero() }
        .map { (iva, suma) ->
            val d = iva.splitIncludingVat(suma)
            DesgloseIva(iva, d.net, d.tax, d.gross)
        }
        .sortedByDescending { it.iva.percent }

fun Cuenta.desgloseIva(): List<DesgloseIva> = desglosarIva(lineasVivas.map { it.iva to it.importe })
