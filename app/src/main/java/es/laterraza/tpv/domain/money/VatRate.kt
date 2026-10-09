package es.laterraza.tpv.domain.money

/**
 * Tipo de IVA aplicable a un producto.
 *
 * En España el precio de venta al público se muestra **con IVA incluido**, así que
 * la base imponible nunca es el precio: es el precio dividido entre (1 + tipo).
 *
 * No es un `enum` fijo a propósito. Los tipos de IVA pueden cambiar por normativa,
 * y un TPV que obliga a recompilar para subirlos no es operable en un bar. Se
 * persiste como porcentaje entero en la tabla de productos.
 *
 * Ver docs/diseno/2026-10-09-terraza-tpv-design.md §6.2
 */
@JvmInline
value class VatRate(val percent: Int) {

    init {
        require(percent >= 0) { "El tipo de IVA no puede ser negativo: $percent" }
    }

    /**
     * Descompone un importe **con IVA incluido** en base imponible y cuota.
     *
     *     precio 5,00 € al 21 %  →  base 4,13 €, IVA 0,87 €
     *
     * Entero puro: `500 * 100 / 121 = 413`. El redondeo es a medio y la cuota se
     * calcula como diferencia, de modo que `base + cuota == precio` siempre. Esa
     * igualdad es la que se audita: si no cuadra, el ticket es incorrecto.
     */
    fun splitIncludingVat(gross: Cents): VatBreakdown {
        if (percent == 0 || gross.isZero()) {
            return VatBreakdown(net = gross, tax = Cents.ZERO, gross = gross)
        }
        // base = gross * 100 / (100 + percent), redondeado a medio.
        val netValue = Math.round(gross.value.toDouble() * 100.0 / (100 + percent))
        val net = Cents(netValue)
        // La cuota es la diferencia: garantiza que base + cuota == precio.
        return VatBreakdown(net = net, tax = gross - net, gross = gross)
    }

    companion object {
        val GENERAL = VatRate(21)
        val REDUCED = VatRate(10)
        val SUPER_REDUCED = VatRate(4)
        val EXEMPT = VatRate(0)
    }
}

/**
 * Descomposición de un importe con IVA incluido.
 *
 * Invariante: `net + tax == gross`, sin excepciones ni arrastres.
 */
data class VatBreakdown(
    val net: Cents,
    val tax: Cents,
    val gross: Cents,
) {
    init {
        require(net + tax == gross) {
            "Descomposición incoherente: base $net + IVA $tax != bruto $gross"
        }
    }
}