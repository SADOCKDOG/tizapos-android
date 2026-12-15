package es.laterraza.tpv.data.impresion

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import es.laterraza.tpv.application.impresion.CodificadorImpresion
import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.Estilo
import java.io.ByteArrayOutputStream
import java.text.Normalizer
import javax.inject.Inject

private const val ESC: Byte = 0x1B
private const val LF: Int = 0x0A
private val INICIO = byteArrayOf(ESC, 0x40, ESC, 0x74, 19)
private val CORTE = byteArrayOf(0x1D, 0x56, 0x42, 0x00)
private val CAJON = byteArrayOf(ESC, 0x70, 0x00, 0x19, 0xFA.toByte())

/** Con 33 columnas el papel es el de 58 mm, más estrecho que el cabezal de 80 mm. */
private const val COLUMNAS_58_MM = 33

/** La fuente A de la TM-m30III: 12 puntos por carácter (576 puntos en 48 columnas). */
private const val PUNTOS_POR_COLUMNA = 12

/** De 30 a 40 mm a 203 puntos por pulgada (8 por milímetro). */
private const val LADO_MINIMO_QR = 240
private const val LADO_MAXIMO_QR = 320
private const val MODULOS_DE_SILENCIO = 4

/**
 * `GS P 203 203` (unidad de 1/203") y `GS L 92 0`: el texto empieza 92 puntos más a la
 * derecha para quedar centrado en el rollo de 58 mm. Medido con la TM-m30III y su adaptador.
 */
private val MARGEN_58_MM = byteArrayOf(0x1D, 0x50, 0xCB.toByte(), 0xCB.toByte(), 0x1D, 0x4C, 0x5C, 0x00)

/** Los caracteres de 0x80 a 0xFF de la página 858 (la 850 con € en 0xD5), fila a fila. */
internal val TABLA_PC858_ALTA: String =
    "ÇüéâäàåçêëèïîìÄÅ" +
        "ÉæÆôöòûùÿÖÜø£Ø×ƒ" +
        "áíóúñÑªº¿®¬½¼¡«»" +
        "░▒▓│┤ÁÂÀ©╣║╗╝¢¥┐" +
        "└┴┬├─┼ãÃ╚╔╩╦╠═╬¤" +
        "ðÐÊËÈ€ÍÎÏ┘┌█▄¦Ì▀" +
        "ÓßÔÒõÕµþÞÚÛÙýÝ¯´" +
                "\u00AD±‗¾¶§÷¸°¨·¹³²■\u00A0"

/**
 * ESC/POS para la TM-m30III y la TM-U220IIB (§6.1): `ESC @`, `ESC t 19`,
 * estilos solo con `ESC !` (lo entienden las dos), corte parcial con avance y
 * pulso de cajón. Cada carácter es un byte: lo que no está en PC858 se cambia por
 * otro, uno por uno, para no descuadrar las columnas de las maquetas.
 */
class EscPosCodificador @Inject constructor() : CodificadorImpresion {

    override fun codificar(documento: Documento, columnas: Int): ByteArray {
        val salida = ByteArrayOutputStream()
        salida.write(INICIO)
        if (columnas == COLUMNAS_58_MM) salida.write(MARGEN_58_MM)
        documento.bloques.forEach { b ->
            when (b) {
                is Bloque.Texto -> linea(salida, modo(b.estilo), colocar(b.texto, b.estilo, columnas))
                is Bloque.CodigoQr -> rasterQr(salida, b.url, columnas)
                Bloque.Raya -> linea(salida, 0, "-".repeat(columnas))
                Bloque.Salto -> salida.write(LF)
                Bloque.Corte -> salida.write(CORTE)
                Bloque.Cajon -> salida.write(CAJON)
            }
        }
        return salida.toByteArray()
    }

    /**
     * `GS v 0 m xL xH yL yH` con una fila de bits por línea. ZXing da la matriz con corrección M, un punto por
     * módulo; aquí se amplía con el menor módulo entero que deja el símbolo en 30 mm o más (la AEAT pide de 30 a
     * 40, sin contar la zona de silencio de cuatro módulos) y se centra en el ancho del papel.
     */
    private fun rasterQr(salida: ByteArrayOutputStream, url: String, columnas: Int) {
        require(url.isNotBlank()) { "El QR fiscal no puede estar vacío." }
        val matriz = QRCodeWriter().encode(
            url,
            BarcodeFormat.QR_CODE,
            0,
            0,
            mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 0,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            ),
        )
        val modulo = (LADO_MINIMO_QR + matriz.width - 1) / matriz.width
        val lado = matriz.width * modulo
        val silencio = MODULOS_DE_SILENCIO * modulo
        val papel = columnas * PUNTOS_POR_COLUMNA
        check(lado <= LADO_MAXIMO_QR && lado + 2 * silencio <= papel) { "El QR fiscal no cabe en el papel." }
        val izquierda = (papel - lado) / 2
        val alto = lado + 2 * silencio
        val bytesPorFila = (papel + 7) / 8
        salida.write(
            byteArrayOf(
                0x1D,
                0x76,
                0x30,
                0x00,
                (bytesPorFila and 0xFF).toByte(),
                ((bytesPorFila shr 8) and 0xFF).toByte(),
                (alto and 0xFF).toByte(),
                ((alto shr 8) and 0xFF).toByte(),
            ),
        )
        for (y in 0 until alto) {
            val fila = ByteArray(bytesPorFila)
            val my = y - silencio
            if (my in 0 until lado) {
                for (x in 0 until lado) {
                    if (matriz.get(x / modulo, my / modulo)) {
                        val punto = izquierda + x
                        fila[punto / 8] = (fila[punto / 8].toInt() or (0x80 shr (punto % 8))).toByte()
                    }
                }
            }
            salida.write(fila)
        }
        salida.write(LF)
    }
    private fun linea(salida: ByteArrayOutputStream, modo: Int, texto: String) {
        salida.write(byteArrayOf(ESC, 0x21, modo.toByte()))
        salida.write(ByteArray(texto.length) { byteDe(texto[it]) })
        salida.write(LF)
    }

    private fun modo(e: Estilo): Int =
        (if (e.negrita) 0x08 else 0) or (if (e.dobleAlto) 0x10 else 0) or (if (e.dobleAncho) 0x20 else 0)

    /** En doble ancho cada carácter ocupa dos columnas, así que se centra sobre la mitad. */
    private fun colocar(texto: String, e: Estilo, columnas: Int): String {
        if (!e.centrado) return texto
        val ancho = if (e.dobleAncho) columnas / 2 else columnas
        return if (texto.length >= ancho) texto else " ".repeat((ancho - texto.length) / 2) + texto
    }
}

/** El byte de PC858 de [c]; si no tiene, el de su sustituto. */
internal fun byteDe(c: Char): Byte {
    if (c.code in 0x20..0x7E) return c.code.toByte()
    val i = TABLA_PC858_ALTA.indexOf(c)
    if (i >= 0) return (0x80 + i).toByte()
    return transliterar(c).code.toByte()
}

/** Un carácter ASCII que ocupa el sitio de [c]: comillas rectas, guion, punto, la letra sin tilde o «?». */
internal fun transliterar(c: Char): Char = when (c) {
    '‘', '’', '‚', '‛' -> '\''
    '“', '”', '„' -> '"'
    '–', '—' -> '-'
    '…' -> '.'
    else -> if (c.code < 0x20 || c.code == 0x7F) {
        ' '
    } else {
        Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull { it.code in 0x20..0x7E } ?: '?'
    }
}
