package es.laterraza.tpv.domain.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas del IVA.
 *
 * El caso que importa es la última clase de pruebas: `Double` devolvía
 * 4,132231... para 5,00 €, y al multiplicar por 20 cervezas el error acumulado
 * era visible en el ticket. Con enteros, la misma operación da 413 exacto.
 */
class VatRateTest {

    @Test
    fun `precio con IVA al 21 por ciento`() {
        // 5,00 € al 21 %  →  base 4,13 €, IVA 0,87 €
        val r = VatRate.GENERAL.splitIncludingVat(Cents(500))
        assertEquals(Cents(413), r.net)
        assertEquals(Cents(87), r.tax)
        assertEquals(Cents(500), r.gross)
    }

    @Test
    fun `precio con IVA al 10 por ciento`() {
        // 3,50 € al 10 %  →  base 3,18 €, IVA 0,32 €
        val r = VatRate.REDUCED.splitIncludingVat(Cents(350))
        assertEquals(Cents(318), r.net)
        assertEquals(Cents(32), r.tax)
    }

    @Test
    fun `precio con IVA al 4 por ciento`() {
        // 2,00 € al 4 %  →  base 1,92 €, IVA 0,08 €
        val r = VatRate.SUPER_REDUCED.splitIncludingVat(Cents(200))
        assertEquals(Cents(192), r.net)
        assertEquals(Cents(8), r.tax)
    }

    @Test
    fun `un tipo de cero es el propio importe`() {
        val r = VatRate.EXEMPT.splitIncludingVat(Cents(500))
        assertEquals(Cents(500), r.net)
        assertEquals(Cents.ZERO, r.tax)
    }

    @Test
    fun `la base mas el IVA es siempre igual al precio`() {
        // Esta es la invariante que se audita. Se comprueba sobre muchos
        // importes para que un redondeo mal hecho no se escape por casualidad.
        val rates = listOf(VatRate.GENERAL, VatRate.REDUCED, VatRate.SUPER_REDUCED)
        for (rate in rates) {
            for (cents in 1..3000) {
                val r = rate.splitIncludingVat(Cents(cents.toLong()))
                assertTrue(
                    "Cuadra a $cents céntimos al ${rate.percent}%: ${r.net} + ${r.tax}",
                    r.net + r.tax == r.gross,
                )
            }
        }
    }

    @Test
    fun `el redondeo a medio es el que se aplica`() {
        // Con truncamiento, 1,00 € al 21 % daría base 0,82 € (82,64 -> 82).
        // Con redondeo a medio, la base real es 0,83 € y el IVA 0,17 €.
        val r = VatRate.GENERAL.splitIncludingVat(Cents(100))
        assertEquals(Cents(83), r.net)
        assertEquals(Cents(17), r.tax)
    }

    @Test
    fun `la base nunca supera el precio`() {
        // Un cálculo mal hecho con signo invertido devolvería una base mayor
        // que el bruto, que es el error clásico del 21 % en hacia atrás.
        for (cents in 1..2000) {
            val r = VatRate.GENERAL.splitIncludingVat(Cents(cents.toLong()))
            assertTrue("Base mayor que bruto en $cents", r.net <= r.gross)
        }
    }

    @Test
    fun `un importe cero no falla`() {
        val r = VatRate.GENERAL.splitIncludingVat(Cents.ZERO)
        assertEquals(Cents.ZERO, r.net)
        assertEquals(Cents.ZERO, r.tax)
    }
}