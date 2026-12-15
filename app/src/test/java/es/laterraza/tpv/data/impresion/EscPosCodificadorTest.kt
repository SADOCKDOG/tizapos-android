package es.laterraza.tpv.data.impresion

import com.google.zxing.BinaryBitmap
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.common.HybridBinarizer
import es.laterraza.tpv.domain.fiscal.QrFiscal
import es.laterraza.tpv.domain.fiscal.construirUrlVerificacion
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.Estilo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class EscPosCodificadorTest {

    private val cod = EscPosCodificador()
    private val inicio = listOf(0x1B, 0x40, 0x1B, 0x74, 0x13)
    private val qrSintetico = "https://prewww2.aeat.es/wlpl/TIKE-CONT/ValidarQR?nif=X1234567L&numserie=T-000001&fecha=09-10-2025&importe=21.00"

    private fun bytes(vararg b: Bloque, columnas: Int = 10): List<Int> =
        cod.codificar(Documento(b.toList()), columnas).map { it.toInt() and 0xFF }

    private fun ascii(s: String) = s.map { it.code }

    @Test
    fun `empieza siempre por ESC arroba y la página PC858`() {
        assertEquals(inicio, bytes())
    }

    @Test
    fun `un texto normal lleva ESC ! 0 y salto de línea`() {
        assertEquals(inicio + listOf(0x1B, 0x21, 0x00) + ascii("Hola") + 0x0A, bytes(Bloque.Texto("Hola")))
    }

    @Test
    fun `los estilos se suman en un solo ESC !`() {
        assertEquals(0x08, bytes(Bloque.Texto("A", Estilo(negrita = true)))[7])
        assertEquals(0x10, bytes(Bloque.Texto("A", Estilo(dobleAlto = true)))[7])
        assertEquals(0x20, bytes(Bloque.Texto("A", Estilo(dobleAncho = true)))[7])
        assertEquals(0x38, bytes(Bloque.Texto("A", Estilo(negrita = true, dobleAlto = true, dobleAncho = true)))[7])
    }

    @Test
    fun `centrado con espacios, y en doble ancho sobre la mitad de columnas`() {
        assertEquals(inicio + listOf(0x1B, 0x21, 0x00) + ascii("    AB") + 0x0A, bytes(Bloque.Texto("AB", Estilo(centrado = true))))
        assertEquals(inicio + listOf(0x1B, 0x21, 0x20) + ascii(" AB") + 0x0A, bytes(Bloque.Texto("AB", Estilo(dobleAncho = true, centrado = true))))
        assertEquals(inicio + listOf(0x1B, 0x21, 0x00) + ascii("ABCDEFGHIJKL") + 0x0A, bytes(Bloque.Texto("ABCDEFGHIJKL", Estilo(centrado = true))))
    }

    @Test
    fun `raya, salto, corte y cajón`() {
        assertEquals(inicio + listOf(0x1B, 0x21, 0x00) + ascii("-".repeat(10)) + 0x0A, bytes(Bloque.Raya))
        assertEquals(inicio + 0x0A, bytes(Bloque.Salto))
        assertEquals(inicio + listOf(0x1D, 0x56, 0x42, 0x00), bytes(Bloque.Corte))
        assertEquals(inicio + listOf(0x1B, 0x70, 0x00, 0x19, 0xFA), bytes(Bloque.Cajon))
    }

    @Test
    fun `con 33 columnas, papel de 58 mm, centra el texto con un margen izquierdo`() {
        // GS P 203 203 (unidad de 1/203") y GS L 92 0 (margen de 92 puntos), tras ESC @ y ESC t.
        val margen = listOf(0x1D, 0x50, 0xCB, 0xCB, 0x1D, 0x4C, 0x5C, 0x00)
        assertEquals(inicio + margen, bytes(columnas = 33))
        assertEquals(inicio + margen + listOf(0x1B, 0x21, 0x00) + ascii("Hola") + 0x0A, bytes(Bloque.Texto("Hola"), columnas = 33))
    }

    @Test
    fun `con las demás anchuras no hay margen izquierdo`() {
        listOf(48, 42, 40).forEach { assertEquals(inicio, bytes(columnas = it)) }
    }

    @Test
    fun `la tabla alta de PC858 tiene 128 caracteres distintos`() {
        assertEquals(128, TABLA_PC858_ALTA.length)
        assertEquals(128, TABLA_PC858_ALTA.toSet().size)
    }

    @Test
    fun `los caracteres del español van a su byte de PC858`() {
        mapOf(
            '€' to 0xD5, 'ñ' to 0xA4, 'Ñ' to 0xA5, '¿' to 0xA8, '¡' to 0xAD,
            'á' to 0xA0, 'é' to 0x82, 'í' to 0xA1, 'ó' to 0xA2, 'ú' to 0xA3,
            'Á' to 0xB5, 'É' to 0x90, 'Í' to 0xD6, 'Ó' to 0xE0, 'Ú' to 0xE9,
            'ü' to 0x81, 'Ü' to 0x9A, 'ç' to 0x87, 'º' to 0xA7, '·' to 0xFA,
        ).forEach { (c, b) -> assertEquals("$c", b, byteDe(c).toInt() and 0xFF) }
        assertEquals('A'.code, byteDe('A').toInt())
        assertEquals(' '.code, byteDe(' ').toInt())
    }

    @Test
    fun `el último hueco de la tabla es el espacio duro y el guion blando de 0xF0`() {
        assertEquals(0xFF, byteDe('\u00A0').toInt() and 0xFF)
        assertEquals(0xF0, byteDe('\u00AD').toInt() and 0xFF)
    }

    @Test
    fun `lo que no está en PC858 se cambia por un solo carácter`() {
        assertEquals('\'', transliterar('’'))
        assertEquals('\'', transliterar('‘'))
        assertEquals('"', transliterar('“'))
        assertEquals('"', transliterar('„'))
        assertEquals('-', transliterar('—'))
        assertEquals('-', transliterar('–'))
        assertEquals('.', transliterar('…'))
        assertEquals(' ', transliterar('\t'))
        assertEquals(' ', transliterar('\n'))
        assertEquals('z', transliterar('ź'))
        assertEquals('?', transliterar('Ł'))
        assertEquals('?', transliterar('漢'))
    }

    @Test
    fun `un texto ocupa en bytes lo mismo que en caracteres`() {
        val t = "“Café”—Łódź…\tñ"
        val b = bytes(Bloque.Texto(t), columnas = 48)
        assertEquals(inicio.size + 3 + t.length + 1, b.size)
        assertEquals(listOf('"'.code, 'C'.code, 'a'.code, 'f'.code, 0x82, '"'.code, '-'.code, '?'.code, 0xA2, 'd'.code, 'z'.code, '.'.code, ' '.code, 0xA4), b.subList(8, 8 + t.length))
    }

    /** 8 puntos por milímetro (203 ppp): el símbolo, sin su zona de silencio, va de 30 a 40 mm. */
    private val puntosDelSimbolo = 240..320

    @Test
    fun `el simbolo del QR mide de 30 a 40 mm con su zona de silencio en 58 y 80 mm`() {
        val largo = construirUrlVerificacion(
            QrFiscal("B12345678", "T-" + "Ñ".repeat(20), "09-12-2026", Cents(123_456)),
            URI("https://prewww2.aeat.es/wlpl/TIKE-CONT/ValidarQR"),
        ).toASCIIString()
        for (url in listOf("https://a.es", qrSintetico, largo)) for (columnas in listOf(33, 48)) {
            val r = raster(url, columnas)
            val caso = "$columnas columnas, URL de ${url.length}"
            assertEquals("Ancho del papel: $caso", (columnas * 12 + 7) / 8 * 8, r.ancho)
            val xs = (0 until r.ancho).filter { x -> (0 until r.alto).any { y -> r.negro(x, y) } }
            val ys = (0 until r.alto).filter { y -> (0 until r.ancho).any { x -> r.negro(x, y) } }
            val lado = xs.last() - xs.first() + 1
            assertTrue("Símbolo de $lado puntos: $caso", lado in puntosDelSimbolo)
            assertEquals("Cuadrado: $caso", lado, ys.last() - ys.first() + 1)
            // La fila de arriba empieza con el borde del patrón de posición: 7 módulos negros seguidos.
            val modulo = generateSequence(xs.first()) { it + 1 }.takeWhile { r.negro(it, ys.first()) }.count() / 7
            val silencio = modulo * 4
            assertTrue("Silencio arriba: $caso", ys.first() >= silencio)
            assertTrue("Silencio abajo: $caso", r.alto - 1 - ys.last() >= silencio)
            assertTrue("Silencio a la izquierda: $caso", xs.first() >= silencio)
            assertTrue("Silencio a la derecha: $caso", columnas * 12 - 1 - xs.last() >= silencio)
            assertTrue("Centrado: $caso", kotlin.math.abs(xs.first() - (columnas * 12 - 1 - xs.last())) <= 1)
            assertEquals(url, r.leer())
        }
    }

    /** Los puntos de `GS v 0` que salen al codificar un QR de [url]. */
    private fun raster(url: String, columnas: Int): Raster {
        val bytes = cod.codificar(Documento(listOf(Bloque.CodigoQr(url))), columnas).map { it.toInt() and 0xFF }
        val inicio = bytes.windowed(4).indexOfFirst { it == listOf(0x1D, 0x76, 0x30, 0x00) }
        assertTrue("No se encuentra GS v 0", inicio >= 0)
        val porFila = bytes[inicio + 4] or (bytes[inicio + 5] shl 8)
        val alto = bytes[inicio + 6] or (bytes[inicio + 7] shl 8)
        val puntos = BooleanArray(porFila * 8 * alto) { i ->
            bytes[inicio + 8 + i / 8] and (0x80 shr (i % 8)) != 0
        }
        return Raster(porFila * 8, alto, puntos)
    }

    private class Raster(val ancho: Int, val alto: Int, private val puntos: BooleanArray) {
        fun negro(x: Int, y: Int) = puntos[y * ancho + x]
        fun leer(): String = MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RasterSource(ancho, alto, puntos)))).text
    }
    private class RasterSource(
        private val ancho: Int,
        private val alto: Int,
        private val negro: BooleanArray,
    ) : LuminanceSource(ancho, alto) {
        override fun getRow(y: Int, row: ByteArray?): ByteArray =
            (row?.takeIf { it.size >= ancho } ?: ByteArray(ancho)).also { fila ->
                for (x in 0 until ancho) fila[x] = if (negro[y * ancho + x]) 0 else 0xFF.toByte()
            }

        override fun getMatrix(): ByteArray = ByteArray(ancho * alto) { i -> if (negro[i]) 0 else 0xFF.toByte() }
    }
}
