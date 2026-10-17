package es.laterraza.tpv.domain.impresion

/** Texto a la izquierda e importe a la derecha; el texto se corta si no cabe. */
fun fila(izq: String, der: String, ancho: Int): String {
    val hueco = ancho - der.length - 1
    val texto = if (izq.length > hueco) izq.take(hueco - 1) + "…" else izq
    return texto.padEnd(ancho - der.length) + der
}

/** El texto entero si cabe; si no, cortado con «…» para que mida justo [ancho]. */
fun cortar(texto: String, ancho: Int): String = if (texto.length <= ancho) texto else texto.take(ancho - 1) + "…"
