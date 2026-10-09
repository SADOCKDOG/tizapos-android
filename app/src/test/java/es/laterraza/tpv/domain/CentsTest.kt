package es.laterraza.tpv.domain.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas del dinero. El criterio no es «que funciona», sino que **el redondeo
 * es el que se decidió en el diseño**: a medio, en el punto donde el importe se
 * convierte a céntimos, nunca por truncamiento implícito.
 */
class CentsTest {

    @Test
    fun `formato espanol con coma decimal y punto de millares`() {
        assertEquals("0,00 €", Cents(0).format())
        assertEquals("5,00 €", Cents(500).format())
        assertEquals("4,13 €", Cents(413).format())
        assertEquals("1.234,56 €", Cents(123456).format())
        assertEquals("12.345,67 €", Cents(1234567).format())
    }

    @Test
    fun `los importes negativos llevan signo menos`() {
        assertEquals("-12,00 €", Cents(-1200).format())
        assertEquals("-1.234,56 €", Cents(-123456).format())
    }

    @Test
    fun `un céntimo no se pierde en el formato`() {
        assertEquals("0,01 €", Cents(1).format())
        assertEquals("0,09 €", Cents(9).format())
    }

    @Test
    fun `construccion desde euros y centimos`() {
        assertEquals(550L, Cents.of(5, 50).value)
        assertEquals(500L, Cents.of(5).value)
        assertEquals(5L, Cents.of(0, 5).value)
    }

    @Test
    fun `aritmetica basica exacta`() {
        assertEquals(Cents(1500), Cents(500) + Cents(1000))
        assertEquals(Cents(500), Cents(1500) - Cents(1000))
        assertEquals(Cents(1500), Cents(500) * 3)
    }

    @Test
    fun `el descuento se redondea a medio`() {
        // 333 * 10 % = 33,3  →  33
        assertEquals(Cents(33), Cents(333).percent(10))
        // 335 * 10 % = 33,5  →  34  (y no 33 por truncamiento)
        assertEquals(Cents(34), Cents(335).percent(10))
        // 5,00 € con 21 % de descuento = 1,05 €
        assertEquals(Cents(105), Cents(500).percent(21))
        // 100 % de descuento
        assertEquals(Cents(500), Cents(500).percent(100))
        // 0 %
        assertEquals(Cents.ZERO, Cents(500).percent(0))
    }

    @Test
    fun `un descuento nunca excede el importe`() {
        val gross = Cents(500)
        val discount = gross.percent(100)
        assertEquals(Cents.ZERO, gross - discount)
    }

    @Test
    fun `el reparto distribuye el resto sin perder ni crear centimos`() {
        val parts = Cents(1000).split(3)
        assertEquals(3, parts.size)
        // 10,00 € entre 3 → 3,34 + 3,33 + 3,33 = 10,00 €
        assertEquals(listOf(Cents(334), Cents(333), Cents(333)), parts)
        assertEquals(Cents(1000), parts.fold(Cents.ZERO) { a, c -> a + c })
    }

    @Test
    fun `repartir entre uno devuelve el mismo importe`() {
        assertEquals(listOf(Cents(1234)), Cents(1234).split(1))
    }

    @Test
    fun `comparacion y comprobaciones`() {
        assertTrue(Cents(500) > Cents(499))
        assertTrue(Cents.ZERO.isZero())
        assertTrue(Cents(1).isPositive())
        assertTrue(!Cents(0).isPositive())
    }
}