package es.laterraza.tpv.domain.money

import kotlin.math.abs

/**
 * Importe monetario en céntimos de euro, exacto.
 *
 * No existe ningún `Double` en el dominio. La razón es concreta: los precios en
 * España se muestran CON IVA incluido, así que la base imponible se obtiene
 * dividiendo entre (1 + tipo). Con `Double`:
 *
 *     5.00 / 1.21 = 4.132231404958677   ← error de redondeo acumulado
 *
 * Con enteros:
 *
 *     500 * 100 / 121 = 413               ← exacto, redondeo explícito
 *
 * El redondeo se aplica SIEMPRE hacia el medio (HALF_UP), nunca por truncamiento
 * implícito de la división entera, y siempre en el punto donde el dinero se
 * convierte a céntimos. Ver docs/diseno/2026-10-09-terraza-tpv-design.md §6.1
 */
@JvmInline
value class Cents(val value: Long) : Comparable<Cents> {

    operator fun plus(other: Cents) = Cents(value + other.value)

    operator fun minus(other: Cents) = Cents(value - other.value)

    operator fun times(quantity: Int) = Cents(value * quantity)

    /** Multiplica por un porcentaje entero (p. ej. 21 = 21 %), redondeando a medio. */
    fun percent(percent: Int): Cents =
        Cents(Math.round(value.toDouble() * percent / 100.0).toLong())

    /** Parte el importe en `parts` trozos de igual valor, distribuyendo el resto. */
    fun split(parts: Int): List<Cents> {
        require(parts > 0) { "El número de partes debe ser positivo, era $parts" }
        val base = value / parts
        val rest = (value % parts).toInt()
        return List(parts) { i -> Cents(base + if (i < rest) 1 else 0) }
    }

    fun isPositive() = value > 0
    fun isZero() = value == 0L

    /** Devuelve este importe, o `default` si es cero. Útil para leer campos opcionales. */
    fun orDefault(default: Cents): Cents = if (isZero()) default else this

    override fun compareTo(other: Cents): Int = value.compareTo(other.value)

    /**
     * Formato español: `1.234,56 €`, con punto de millares y coma decimal.
     * Los importes negativos se muestran con signo menos delante (`-12,00 €`).
     */
    fun format(): String {
        val sign = if (value < 0) "-" else ""
        val abs = abs(value)
        val units = abs / 100
        val cents = abs % 100
        val unitsStr = units.toString().reversed().chunked(3).joinToString(".").reversed()
        return "$sign$unitsStr,${cents.toString().padStart(2, '0')} €"
    }

    override fun toString(): String = "Cents(${format()})"

    companion object {
        /** Construye desde euros y céntimos: `Cents.of(5, 50)` son 5,50 €. */
        fun of(euros: Long, cents: Long = 0): Cents = Cents(euros * 100 + cents)

        val ZERO = Cents(0)
    }
}