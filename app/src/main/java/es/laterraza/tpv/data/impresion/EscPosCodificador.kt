package es.laterraza.tpv.data.impresion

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

/**
 * `GS P 203 203` (unidad de 1/203") y `GS L 104 0`: el texto empieza 104 puntos más a la
 * derecha para quedar centrado en el rollo de 58 mm. Medido con la TM-m30III y su adaptador.
 */
private val MARGEN_58_MM = byteArrayOf(0x1D, 0x50, 0xCB.toByte(), 0xCB.toByte(), 0x1D, 0x4C, 0x68, 0x00)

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
                Bloque.Raya -> linea(salida, 0, "-".repeat(columnas))
                Bloque.Salto -> salida.write(LF)
                Bloque.Corte -> salida.write(CORTE)
                Bloque.Cajon -> salida.write(CAJON)
            }
        }
        return salida.toByteArray()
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
