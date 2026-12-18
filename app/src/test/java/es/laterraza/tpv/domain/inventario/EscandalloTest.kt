package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class EscandalloTest {

    private fun linea(id: String, milesimas: Long) = LineaEscandallo(id, Milesimas(milesimas))

    private fun producto(id: String, unidad: UnidadStock, activo: Boolean = true) =
        ProductoStock(id, "Producto $id", unidad, Cents(100), null, activo, 0L)

    // ---- costeEscandallo ----

    @Test
    fun `0,2 L a 300 céntimos el litro cuestan 60 céntimos`() {
        val coste = costeEscandallo(listOf(linea("barril", 200))) { Cents(300) }
        assertEquals(Cents(60), coste)
    }

    @Test
    fun `15 gramos a 1240 el kilo son 18,6 y se redondea a 19`() {
        val coste = costeEscandallo(listOf(linea("jamon", 15))) { Cents(1240) }
        assertEquals(Cents(19), coste)
    }

    @Test
    fun `varios ingredientes se suman y se redondea una sola vez al final`() {
        // 0,015 kg × 12,40 € = 18,6 c y 0,005 kg × 12,40 € = 6,2 c: suman 24,8 c -> 25 c (0,25 €).
        val juntos = costeEscandallo(listOf(linea("a", 15), linea("b", 5))) { Cents(1240) }
        assertEquals(Cents(25), juntos)
        // Tres veces 0,001 kg × 12,40 € = 1,24 c cada una: la suma exacta es 3,72 c -> 4 c.
        // Redondear cada ingrediente por separado daría 1 + 1 + 1 = 3 c.
        val tres = costeEscandallo(listOf(linea("a", 1), linea("b", 1), linea("c", 1))) { Cents(1240) }
        assertEquals(Cents(4), tres)
    }

    @Test
    fun `la mitad exacta se redondea hacia arriba`() {
        // 0,001 kg × 5,00 € = 0,5 c -> 1 c.
        assertEquals(Cents(1), costeEscandallo(listOf(linea("a", 1))) { Cents(500) })
    }

    @Test
    fun `un ingrediente sin coste cuenta como cero`() {
        val coste = costeEscandallo(listOf(linea("a", 200), linea("b", 1000))) { if (it == "a") Cents(300) else null }
        assertEquals(Cents(60), coste)
    }

    @Test
    fun `un escandallo vacío no tiene coste`() {
        assertNull(costeEscandallo(emptyList()) { Cents(300) })
    }

    // ---- sinCoste ----

    @Test
    fun `sinCoste da los productos con coste cero o desconocido, en el orden de las líneas`() {
        val costes = mapOf("jamon" to Cents.ZERO, "queso" to Cents(900))
        val lineas = listOf(linea("pan", 100), linea("queso", 50), linea("jamon", 50))
        assertEquals(listOf("pan", "jamon"), sinCoste(lineas, costes::get))
        assertTrue(sinCoste(listOf(linea("queso", 50)), costes::get).isEmpty())
        assertTrue(sinCoste(emptyList(), costes::get).isEmpty())
    }

    // ---- margen ----

    @Test
    fun `150 con IVA al 10 por ciento y coste 24 dan margen 112 y 82 por ciento`() {
        val m = margen(Cents(150), VatRate.REDUCED, Cents(24))
        assertEquals(Margen(Cents(112), 82), m)   // sin IVA: 136
    }

    @Test
    fun `sin coste no hay margen`() {
        assertNull(margen(Cents(150), VatRate.REDUCED, null))
    }

    @Test
    fun `un coste mayor que la base da margen negativo`() {
        val m = margen(Cents(100), VatRate.EXEMPT, Cents(150))
        assertEquals(Margen(Cents(-50), -50), m)
    }

    @Test
    fun `un precio de cero no divide entre cero`() {
        assertEquals(Margen(Cents(-24), 0), margen(Cents.ZERO, VatRate.REDUCED, Cents(24)))
    }

    // ---- consumoDeVenta ----

    private val escandallos = mapOf(
        "cana" to listOf(linea("barril", 200)),
        "jarra" to listOf(linea("barril", 500)),
        "bocata" to listOf(linea("pan", 1000), linea("jamon", 80)),
    )

    private fun escandalloDe(formato: String) = escandallos[formato].orEmpty()

    @Test
    fun `dos cañas y una jarra del mismo barril suman 0,9 L`() {
        val consumo = consumoDeVenta(
            listOf(LineaVendida("cana", 2, false), LineaVendida("jarra", 1, false)), ::escandalloDe,
        )
        assertEquals(mapOf("barril" to Milesimas(900)), consumo)
    }

    @Test
    fun `un formato con varios ingredientes reparte el consumo por producto`() {
        val consumo = consumoDeVenta(listOf(LineaVendida("bocata", 3, false)), ::escandalloDe)
        assertEquals(mapOf("pan" to Milesimas(3000), "jamon" to Milesimas(240)), consumo)
    }

    @Test
    fun `las líneas anuladas no cuentan`() {
        val consumo = consumoDeVenta(
            listOf(LineaVendida("cana", 2, true), LineaVendida("cana", 1, false)), ::escandalloDe,
        )
        assertEquals(mapOf("barril" to Milesimas(200)), consumo)
    }

    @Test
    fun `un formato sin escandallo no aporta nada`() {
        val consumo = consumoDeVenta(listOf(LineaVendida("cafe", 4, false)), ::escandalloDe)
        assertTrue(consumo.isEmpty())
    }

    @Test
    fun `una invitación cuenta porque su línea no está anulada`() {
        // LineaVendida no distingue las invitaciones: una invitada llega como una línea viva más.
        val consumo = consumoDeVenta(listOf(LineaVendida("cana", 1, false)), ::escandalloDe)
        assertEquals(mapOf("barril" to Milesimas(200)), consumo)
    }

    // ---- erroresEscandallo ----

    private val productos = mapOf(
        "barril" to producto("barril", UnidadStock.L),
        "pan" to producto("pan", UnidadStock.UD),
        "viejo" to producto("viejo", UnidadStock.KG, activo = false),
    )

    @Test
    fun `un escandallo correcto no tiene errores`() {
        assertTrue(erroresEscandallo(listOf(linea("barril", 200), linea("pan", 2000)), productos).isEmpty())
    }

    @Test
    fun `rechaza una cantidad de cero o negativa`() {
        val e = erroresEscandallo(listOf(linea("barril", 0), linea("pan", -1000)), productos)
        assertEquals(listOf("barril", "pan"), e.map { (it as ErrorEscandallo.CantidadNoValida).productoStockId })
    }

    @Test
    fun `rechaza un producto repetido una sola vez`() {
        val e = erroresEscandallo(listOf(linea("barril", 200), linea("barril", 100), linea("barril", 50)), productos)
        assertEquals(listOf<ErrorEscandallo>(ErrorEscandallo.ProductoRepetido("barril", "Producto barril")), e)
    }

    @Test
    fun `rechaza un producto de baja o desconocido`() {
        val e = erroresEscandallo(listOf(linea("viejo", 100), linea("fantasma", 100)), productos)
        assertEquals(
            listOf("viejo", "fantasma"),
            e.map { (it as ErrorEscandallo.ProductoDeBaja).productoStockId },
        )
    }

    @Test
    fun `rechaza decimales en ud`() {
        val e = erroresEscandallo(listOf(linea("pan", 1500)), productos)
        assertEquals(listOf("pan"), e.map { (it as ErrorEscandallo.CantidadNoValida).productoStockId })
    }

    @Test
    fun `todos los errores tienen mensaje`() {
        val e = erroresEscandallo(listOf(linea("barril", 0), linea("viejo", 100), linea("pan", 1000)), productos)
        assertTrue(e.size == 2 && e.all { it.mensaje.isNotBlank() })
    }
}
