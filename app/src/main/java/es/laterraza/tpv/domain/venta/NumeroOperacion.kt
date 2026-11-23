package es.laterraza.tpv.domain.venta

/** De dónde viene un cobro con tarjeta manual. Se guarda por nombre en `card_op_refs.origin`. */
enum class OrigenCobroTarjeta { SALE, FIADO_PAYMENT }

private const val MAX_DIGITOS_OPERACION = 20

/** «12 34 56» → "123456"; null si queda vacío, pasa de 20 o tiene algo que no sea dígito. */
fun normalizarNumeroOperacion(texto: String): String? {
    val sinEspacios = texto.filterNot { it == ' ' }
    if (sinEspacios.isEmpty() || sinEspacios.length > MAX_DIGITOS_OPERACION) return null
    return sinEspacios.takeIf { s -> s.all { it in '0'..'9' } }
}

/**
 * Una anotación del número de operación del recibo de un cobro con tarjeta manual. [numero] null es «Sin recibo».
 * La venta o el movimiento de fiado no cambian: el número se añade aparte, y solo se añade.
 */
data class ReferenciaOperacion(
    val id: String,
    val origen: OrigenCobroTarjeta,
    val origenId: String,
    val numero: String?,
    val ts: Long,
    val empleadoId: String,
)

/** El número vigente: el de la última fila (por ts) con número; null = «Sin recibo». */
fun numeroVigente(refs: List<ReferenciaOperacion>): String? =
    refs.filter { it.numero != null }.maxByOrNull { it.ts }?.numero
