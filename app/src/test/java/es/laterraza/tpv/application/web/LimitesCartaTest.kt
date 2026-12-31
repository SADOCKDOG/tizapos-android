package es.laterraza.tpv.application.web

import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.DESCRIPCION_MAXIMA
import es.laterraza.tpv.domain.carta.IMPORTE_MAXIMO_CENTIMOS
import es.laterraza.tpv.domain.carta.nombre
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LimitesCartaTest {

    private fun producto(nombre: String = "Caña", descripcion: String = "", formatos: List<FormatoPublico> = listOf(FormatoPublico("Caña", 150))) =
        ProductoPublico(nombre, descripcion, formatos, null, EstadoProducto.DISPONIBLE)

    private fun carta(vararg familias: FamiliaPublica) = CartaPublica(generada = 1_798_700_000_000, bar = EstadoBar.ABIERTO, familias = familias.toList())

    private fun familia(productos: List<ProductoPublico>, nombre: String = "Bebidas") = FamiliaPublica(nombre, false, productos)

    private fun CartaPublica.productos() = familias.flatMap { it.productos }

    @Test
    fun `los límites son los del receptor`() {
        val php = File("../web/carta/recibir.php").readText()
        fun max(n: String) = Regex("""const MAX_$n = (\d+);""").find(php)!!.groupValues[1].toLong()
        assertEquals(max("FAMILIAS"), MAX_FAMILIAS.toLong())
        assertEquals(max("PRODUCTOS"), MAX_PRODUCTOS.toLong())
        assertEquals(max("FORMATOS"), MAX_FORMATOS.toLong())
        assertEquals(max("NOMBRE"), MAX_TEXTO.toLong())
        assertEquals(max("DESCRIPCION"), MAX_TEXTO.toLong())
        assertEquals(max("CENTIMOS"), MAX_CENTIMOS)
        assertEquals(MAX_CENTIMOS, IMPORTE_MAXIMO_CENTIMOS)
        assertTrue(DESCRIPCION_MAXIMA <= MAX_TEXTO)
        assertTrue("const TAMANO_MAXIMO = 256 * 1024;" in php)
        assertEquals(256 * 1024, TAMANO_MAXIMO)
        val alergenos = Regex("""const ALERGENOS = \[(.*?)];""", RegexOption.DOT_MATCHES_ALL).find(php)!!.groupValues[1]
        assertEquals(Alergeno.TODOS.map { it.nombre }.toSet(), Regex("'([^']+)'").findAll(alergenos).map { it.groupValues[1] }.toSet())
    }

    @Test
    fun `lo normal sale igual`() {
        val c = carta(familia(listOf(producto(descripcion = "Muy fría"))))
        assertEquals(c, c.dentroDeLimites())
        assertFalse(c.dentroDeLimites().recortada)
    }

    @Test
    fun `los nombres se recortan a 200 caracteres sin partir un emoji`() {
        assertEquals("a".repeat(200), recortar("a".repeat(200)))
        assertEquals("a".repeat(200), recortar("a".repeat(201)))
        // Un emoji es un carácter para el receptor y dos para Kotlin.
        assertEquals("🍺".repeat(200), recortar("🍺".repeat(201)))
        // Uno hecho de varios no se queda a medias.
        val familia = "👨‍👩‍👧"
        assertEquals("a".repeat(198), recortar("a".repeat(198) + familia))
        assertEquals("a".repeat(195) + familia, recortar("a".repeat(195) + familia + "b"))
        val c = carta(familia(listOf(producto("n".repeat(300), formatos = listOf(FormatoPublico("f".repeat(300), 100)))), "m".repeat(300))).dentroDeLimites()
        assertEquals(200, c.familias.single().nombre.length)
        assertEquals(200, c.productos().single().nombre.length)
        assertEquals(200, c.productos().single().formatos.single().nombre.length)
    }

    @Test
    fun `un nombre que recortado se queda en blanco no estropea la carta`() {
        val hueco = " ".repeat(250)
        val c = carta(familia(listOf(producto(hueco + "Caña", formatos = listOf(FormatoPublico(hueco + "Tubo", 150)))), hueco + "Bebidas")).dentroDeLimites()
        assertEquals("Bebidas", c.familias.single().nombre)
        assertEquals("Caña", c.productos().single().nombre)
        assertEquals("Tubo", c.productos().single().formatos.single().nombre)
    }

    @Test
    fun `un formato sin precio válido no sale y no estropea la carta`() {
        val c = carta(
            familia(
                listOf(
                    producto("Vino", formatos = listOf(FormatoPublico("Copa", 0), FormatoPublico("Botella", 1200))),
                    producto("Agua", formatos = listOf(FormatoPublico("Vaso", 0))),
                    producto("Oro", formatos = listOf(FormatoPublico("Pieza", 1_000_000))),
                ),
            ),
            familia(listOf(producto(" ")), "Vacía"),
        ).dentroDeLimites()
        assertEquals(listOf("Vino"), c.productos().map { it.nombre })
        assertEquals(listOf(FormatoPublico("Botella", 1200)), c.productos().single().formatos)
        assertEquals(1, c.familias.size)
        assertTrue(c.recortada)
    }

    @Test
    fun `las cantidades no pasan de los límites`() {
        val c = carta(*Array(101) { i -> familia(listOf(producto()), "Familia $i") }).dentroDeLimites()
        assertEquals(100, c.familias.size)
        assertTrue(c.recortada)
        assertEquals(500, carta(familia(List(501) { producto("P$it") })).dentroDeLimites().productos().size)
        assertEquals(50, carta(familia(listOf(producto(formatos = List(51) { FormatoPublico("F$it", 100) })))).dentroDeLimites().productos().single().formatos.size)
    }

    @Test
    fun `una carta enorme cabe - primero sin descripciones y, si no basta, sin los últimos productos`() {
        fun bytes(c: CartaPublica) = c.aJson().toByteArray().size
        val conTexto = carta(*Array(3) { f -> familia(List(400) { producto("Plato $f-$it", "🍺\"\\".repeat(66)) }, "Familia $f") })
        assertTrue(bytes(conTexto) > TAMANO_MAXIMO)
        val sinTexto = conTexto.dentroDeLimites()
        assertTrue(bytes(sinTexto) <= TAMANO_MAXIMO)
        assertEquals(conTexto.productos().map { it.nombre }, sinTexto.productos().map { it.nombre })
        assertTrue(sinTexto.productos().all { it.descripcion.isEmpty() })
        assertTrue(sinTexto.recortada)

        val nombres = carta(*Array(5) { f -> familia(List(500) { producto("$f-$it " + "🍺".repeat(190)) }, "Familia $f") })
        val corta = nombres.dentroDeLimites()
        assertTrue("${bytes(corta)}", bytes(corta) in TAMANO_MAXIMO - 5_000..TAMANO_MAXIMO)
        assertEquals(nombres.productos().take(corta.productos().size).map { it.nombre }, corta.productos().map { it.nombre })
        assertTrue(corta.familias.none { it.productos.isEmpty() })
    }

    @Test
    fun `si se ha recortado no sale en lo que se envía`() {
        assertFalse("recortada" in carta(familia(listOf(producto("Agua", formatos = listOf(FormatoPublico("Vaso", 0)))))).dentroDeLimites().aJson())
    }
}
