package es.laterraza.tpv.domain.lan

/**
 * El código para emparejar sin cámara (spec de la entrega 2, §7): 8 caracteres del alfabeto
 * Base32 de Crockford, que no tiene ni O ni I ni L para que no se confundan con 0 y 1.
 */
object CodigoEmparejamiento {
    const val ALFABETO = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val LONGITUD = 8

    /** [azar] devuelve un entero en `[0, tope)`. */
    fun nuevo(azar: (Int) -> Int): String = (1..LONGITUD).map { ALFABETO[azar(ALFABETO.length)] }.joinToString("")

    fun mostrar(codigo: String): String = codigo.chunked(4).joinToString("-")

    /** Lo que teclea el camarero, en la forma en que se guardó: mayúsculas, sin guiones ni espacios, O→0 e I/L→1. */
    fun normalizar(texto: String): String = texto.uppercase()
        .filter { it != '-' && !it.isWhitespace() }
        .map {
            when (it) {
                'O' -> '0'
                'I', 'L' -> '1'
                else -> it
            }
        }
        .joinToString("")
}

/** Los 16 primeros hexadecimales de la huella (64 bits, `XXXX-XXXX-XXXX-XXXX`), para compararla a ojo en la tablet y en el móvil. */
fun huellaCorta(huella: String): String = huella.take(16).uppercase().chunked(4).joinToString("-")
