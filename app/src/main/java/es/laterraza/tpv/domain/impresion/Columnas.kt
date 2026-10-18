package es.laterraza.tpv.domain.impresion

/** Texto a la izquierda e importe a la derecha; el texto se corta si no cabe. */
fun fila(izq: String, der: String, ancho: Int): String {
    val hueco = ancho - der.length - 1
    val texto = if (izq.length > hueco) izq.take(hueco - 1) + "…" else izq
    return texto.padEnd(ancho - der.length) + der
}

/** El texto entero si cabe; si no, cortado con «…» para que mida justo [ancho]. */
fun cortar(texto: String, ancho: Int): String = if (texto.length <= ancho) texto else texto.take(ancho - 1) + "…"

/** Parte el texto en líneas de [ancho] sin cortar palabras; solo corta la que no cabe entera en una línea. */
fun partir(texto: String, ancho: Int): List<String> {
    require(ancho > 0)
    val lineas = mutableListOf<String>()
    var actual = ""
    for (palabra in texto.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }) {
        var resto = palabra
        while (resto.isNotEmpty()) {
            val hueco = if (actual.isEmpty()) ancho else ancho - actual.length - 1
            when {
                resto.length <= hueco -> {
                    actual = if (actual.isEmpty()) resto else "$actual $resto"
                    resto = ""
                }
                actual.isNotEmpty() -> {
                    lineas += actual
                    actual = ""
                }
                else -> {
                    lineas += resto.take(ancho)
                    resto = resto.drop(ancho)
                }
            }
        }
    }
    if (actual.isNotEmpty() || lineas.isEmpty()) lineas += actual
    return lineas
}

/** Como [partir], pero las líneas de continuación van sangradas [sangria] espacios. */
fun partirSangrado(texto: String, ancho: Int, sangria: Int): List<String> {
    require(ancho > sangria)
    val limpio = texto.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    val l = partir(limpio, ancho)
    if (l.size == 1) return l
    return listOf(l[0]) + partir(limpio.removePrefix(l[0]).trim(), ancho - sangria).map { " ".repeat(sangria) + it }
}
