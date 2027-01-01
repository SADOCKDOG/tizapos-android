package es.laterraza.tpv.application.web

import java.text.BreakIterator

/** Los límites de `web/carta/recibir.php`: si algo se pasa, la web rechaza la carta entera. */
internal const val MAX_FAMILIAS = 100
internal const val MAX_PRODUCTOS = 500
internal const val MAX_FORMATOS = 50
/** De los nombres y de la descripción, en caracteres Unicode, como los cuenta la web. */
internal const val MAX_TEXTO = 200
internal const val MAX_CENTIMOS = 999_999L
internal const val TAMANO_MAXIMO = 256 * 1024

/** Los [maximo] primeros caracteres, sin dejar a medias un emoji hecho de varios. */
internal fun recortar(texto: String, maximo: Int = MAX_TEXTO): String {
    if (texto.codePointCount(0, texto.length) <= maximo) return texto
    val tope = texto.offsetByCodePoints(0, maximo)
    val grafemas = BreakIterator.getCharacterInstance().apply { setText(texto) }
    val corte = if (grafemas.isBoundary(tope)) tope else grafemas.preceding(tope)
    return texto.substring(0, if (corte > 0) corte else tope)
}

/**
 * La misma carta, dentro de lo que acepta la web: un solo dato fuera de sus límites dejaría sin actualizar todos los
 * demás. No sale un formato sin precio válido, que la app no deja guardar, ni un producto que se quede sin formatos. Si no
 * cabe entera, primero pierde las descripciones y después los últimos productos.
 */
internal fun CartaPublica.dentroDeLimites(): CartaPublica {
    val valida = copy(
        familias = familias.mapNotNull { f ->
            nombreValido(f.nombre)?.let { n -> f.copy(nombre = n, productos = f.productos.mapNotNull { it.dentroDeLimites() }.take(MAX_PRODUCTOS)) }
        }.filter { it.productos.isNotEmpty() }.take(MAX_FAMILIAS),
    )
    val cabe = when {
        valida.cabe() -> valida
        else -> valida.sinDescripciones().let { if (it.cabe()) it else it.losPrimerosQueQuepan() }
    }
    return cabe.copy(recortada = cabe.cuenta() != cuenta() || cabe !== valida)
}

/** Recortado y, después, null si se queda en blanco, que la web no lo admite. Lo blanco es lo que quita `trim` en PHP. */
private fun nombreValido(nombre: String): String? = recortar(nombre.trim { it <= ' ' }).takeIf { n -> n.any { it > ' ' } }

private fun ProductoPublico.dentroDeLimites(): ProductoPublico? {
    val validos = formatos.filter { it.centimos in 1..MAX_CENTIMOS }
        .mapNotNull { f -> nombreValido(f.nombre)?.let { f.copy(nombre = it) } }.take(MAX_FORMATOS)
    val valido = nombreValido(nombre)
    return if (valido == null || validos.isEmpty()) null else copy(nombre = valido, descripcion = recortar(descripcion), formatos = validos)
}

private fun CartaPublica.cuenta() = Triple(familias.size, familias.sumOf { it.productos.size }, familias.sumOf { f -> f.productos.sumOf { it.formatos.size } })

/** Con margen: la hora se cambia al enviar. */
private fun CartaPublica.cabe() = aJson().toByteArray().size <= TAMANO_MAXIMO - 100

private fun CartaPublica.sinDescripciones() =
    copy(familias = familias.map { f -> f.copy(productos = f.productos.map { it.copy(descripcion = "") }) })

private fun CartaPublica.losPrimerosQueQuepan(): CartaPublica {
    var caben = 0
    var noCaben = familias.sumOf { it.productos.size }
    while (noCaben - caben > 1) {
        val n = (caben + noCaben) / 2
        if (conLosPrimeros(n).cabe()) caben = n else noCaben = n
    }
    return conLosPrimeros(caben)
}

private fun CartaPublica.conLosPrimeros(n: Int): CartaPublica {
    var quedan = n
    return copy(
        familias = familias.map { f -> f.copy(productos = f.productos.take(quedan)).also { quedan -= it.productos.size } }.filter { it.productos.isNotEmpty() },
    )
}
