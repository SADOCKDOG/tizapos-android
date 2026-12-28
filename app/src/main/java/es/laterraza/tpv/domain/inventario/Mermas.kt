package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents

/** Lo que hace falta saber de una línea anulada para apuntar su merma: si lo servido se gastó o no. */
data class LineaAnulada(val formatoId: String, val cantidad: Int, val seGasto: Boolean)

/**
 * Consumo total por producto de stock de una anulación: cantidad × cantidad bruta del ingrediente, sumado por
 * producto y solo de las líneas que se gastaron. Las cantidades salen en positivo; quien apunta la merma
 * las niega.
 */
fun consumoDeAnulacion(
    lineas: List<LineaAnulada>,
    escandalloDe: (String) -> List<LineaEscandallo>,
): Map<String, Milesimas> =
    consumo(lineas.filter { it.seGasto }.map { it.formatoId to it.cantidad }, escandalloDe)

/** Una fila del informe: su clave, el texto que se enseña, la cantidad (si tiene sentido sumarla) y el valor. */
data class TotalMerma(val clave: String, val texto: String, val cantidad: Milesimas?, val valor: Cents)

/**
 * Informe de mermas: el total, el reparto por motivo y por producto, y los productos con alguna merma sin
 * coste (su valor no está en el total).
 */
data class InformeMermas(
    val total: Cents,
    val porMotivo: List<TotalMerma>,
    val porProducto: List<TotalMerma>,
    val sinCoste: Set<String>,
)

/**
 * Informe de las mermas de `movimientos` (los de otro tipo no cuentan, y un recuento no es una merma).
 * Las manuales van por el texto de su motivo; las de anulación, como «Anulación · <motivo de anulación>».
 * Todo ordenado por valor, de mayor a menor. La cantidad por producto va en positivo; `unidadDe` está en la firma para
 * quien enseñe la cantidad, pero el informe no la usa (las cifras son milésimas).
 */
@Suppress("UNUSED_PARAMETER")
fun informeMermas(
    movimientos: List<MovimientoStock>,
    nombreProducto: (String) -> String,
    unidadDe: (String) -> UnidadStock,
    textoMotivoAnulacion: (String) -> String,
): InformeMermas {
    val mermas = movimientos.filter { it.tipo == TipoMovimientoStock.MERMA }

    fun textoMotivo(m: MovimientoStock): String {
        val anulacion = m.motivoAnulacionId
        return if (m.motivoMerma == MotivoMermaStock.ANULACION || anulacion != null) {
            val detalle = anulacion?.let(textoMotivoAnulacion)
            if (detalle.isNullOrBlank()) MotivoMermaStock.ANULACION.texto
            else "${MotivoMermaStock.ANULACION.texto} · $detalle"
        } else {
            (m.motivoMerma ?: MotivoMermaStock.OTRO).texto
        }
    }

    val porMotivo = mermas.groupBy { textoMotivo(it) }
        .map { (texto, ms) ->
            TotalMerma(texto, texto, null, Cents(ms.sumOf { valorMovimiento(it.cantidad, it.costeUnitario).value }))
        }
        .sortedByDescending { it.valor.value }

    val porProducto = mermas.groupBy { it.productoId }
        .map { (id, ms) ->
            TotalMerma(
                clave = id,
                texto = nombreProducto(id),
                cantidad = Milesimas(ms.sumOf { Math.abs(it.cantidad.value) }),
                valor = Cents(ms.sumOf { valorMovimiento(it.cantidad, it.costeUnitario).value }),
            )
        }
        .sortedByDescending { it.valor.value }

    return InformeMermas(
        total = Cents(porProducto.sumOf { it.valor.value }),
        porMotivo = porMotivo,
        porProducto = porProducto,
        sinCoste = mermas.filter { (it.costeUnitario?.value ?: 0L) <= 0L }.map { it.productoId }.toSet(),
    )
}
