package es.laterraza.tpv.domain.cart

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CartTest {

    private val cafe = "Café" to Cents(120)
    private val cerveza = "Cerveza" to Cents(250)
    private val racion = "Ración" to Cents(850)

    private fun carritoConVarios(): Cart = Cart()
        .add("1", cafe.first, cafe.second, VatRate.GENERAL, 1)
        .add("2", cerveza.first, cerveza.second, VatRate.REDUCED, 2)
        .add("3", racion.first, racion.second, VatRate.GENERAL, 1)

    @Test
    fun `anadir un producto nuevo crea la linea`() {
        val cart = Cart().add("1", "Café", Cents(120), VatRate.GENERAL)
        assertEquals(1, cart.lines.size)
        assertEquals(1, cart.itemCount)
    }

    @Test
    fun `anadir el mismo producto acumula cantidad en vez de duplicar la linea`() {
        val cart = Cart()
            .add("1", "Café", Cents(120), VatRate.GENERAL, 1)
            .add("1", "Café", Cents(120), VatRate.GENERAL, 2)
        assertEquals(1, cart.lines.size)
        assertEquals(3, cart.itemCount)
        assertEquals(Cents(360), cart.gross)
    }

    @Test
    fun `cambiar la cantidad a cero elimina la linea`() {
        val cart = Cart().add("1", "Café", Cents(120), VatRate.GENERAL, 2)
            .setQuantity("1", 0)
        assertTrue(cart.isEmpty())
    }

    @Test
    fun `el total bruto multiplica precio por cantidad`() {
        val cart = carritoConVarios()
        // 1,20 + (2 × 2,50) + 8,50 = 14,70 €
        assertEquals(Cents(1470), cart.gross)
    }

    @Test
    fun `el descuento se aplica antes de repartir el IVA`() {
        // Café 1,20 € al 21 %, con 50 % de descuento → bruto 0,60 €
        val cart = Cart().add("1", "Café", Cents(120), VatRate.GENERAL, 1)
            .let { it.copy(lines = it.lines.map { l -> l.copy(discountPercent = 50) }) }

        assertEquals(Cents(60), cart.gross)
        // base 0,60 / 1,21 = 0,50 €, IVA 0,10 €
        assertEquals(Cents(50), cart.net)
        assertEquals(Cents(10), cart.tax)
    }

    @Test
    fun `el descuento por porcentaje no pierde centimos`() {
        // 5,00 € al 21 % con 21 % de descuento:
        //   bruto = 500 - 105 = 395
        //   base  = 395 / 1,21 = 326,4 → 326
        //   IVA   = 69
        val line = CartLine("1", "Algo", Cents(500), VatRate.GENERAL, 1, discountPercent = 21)
        assertEquals(Cents(105), line.discountAmount)
        assertEquals(Cents(395), line.gross)
        assertEquals(Cents(326), line.net)
        assertEquals(Cents(69), line.tax)
    }

    @Test
    fun `los totales de una venta real cuadran al centimo`() {
        val cart = carritoConVarios()
        // Es el caso que fallaba con Double: importes con decimales que no
        // dividen de forma exacta entre 1,21 y entre 1,10.
        assertEquals(Cents(1470), cart.gross)
        assertEquals(cart.net + cart.tax, cart.gross)
    }

    @Test
    fun `los totales cuadran con muchos productos repetidos`() {
        // 50 cervezas a 2,50 € al 10 %. Con Double el error acumulado era visible.
        var cart = Cart()
        repeat(50) { cart = cart.add("2", "Cerveza", Cents(250), VatRate.REDUCED, 1) }
        assertEquals(12500L, cart.gross.value)
        assertEquals(Cents(12500), cart.gross)
        assertEquals(cart.net + cart.tax, cart.gross)
    }

    @Test
    fun `quitar y vaciar el carrito`() {
        var cart = carritoConVarios()
        cart = cart.remove("2")
        assertEquals(2, cart.lines.size)
        cart = cart.clear()
        assertTrue(cart.isEmpty())
        assertEquals(Cents.ZERO, cart.gross)
    }

    @Test
    fun `el carrito es inmutable`() {
        val original = carritoConVarios()
        val copia = original.add("9", "Agua", Cents(150), VatRate.REDUCED, 1)
        assertEquals(3, original.lines.size)
        assertEquals(4, copia.lines.size)
    }

}