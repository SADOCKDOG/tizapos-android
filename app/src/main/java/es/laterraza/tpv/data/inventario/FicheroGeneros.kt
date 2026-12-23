package es.laterraza.tpv.data.inventario

import es.laterraza.tpv.domain.inventario.FicheroGenerosNoValido
import es.laterraza.tpv.domain.inventario.GeneroFichero
import es.laterraza.tpv.domain.inventario.NOMBRE_STOCK_MAXIMO
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.UnidadStock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Lee el fichero de géneros (`generos.json`, versión 1 o 2) y lo comprueba entero. Lanza
 * [FicheroGenerosNoValido] con todos los errores juntos: una unidad que no es UD, KG ni L (sin
 * distinguir mayúsculas ni espacios), un nombre vacío o de más de 60 caracteres, un nombre repetido
 * dentro del fichero o una lista vacía. En la versión 2, cada género lleva `familia` y `tipo`
 * (MATERIA_PRIMA, ELABORACION_PROPIA o MERCANCIA, sin distinguir mayúsculas ni espacios) y,
 * opcional, `ubicacion`; la versión 1 con alguno de esos campos es un error. Acepta el BOM y los
 * saltos CRLF.
 */
fun leerFicheroGeneros(texto: String): List<GeneroFichero> {
    val fichero = try {
        JSON.decodeFromString<FicheroGenerosJson>(texto.removePrefix("\uFEFF"))
    } catch (e: IllegalArgumentException) {
        // SerializationException es una IllegalArgumentException.
        throw FicheroGenerosNoValido(listOf("El fichero no se puede leer: ${e.message}"))
    }
    if (fichero.version != 1 && fichero.version != 2) {
        throw FicheroGenerosNoValido(listOf("Versión de fichero ${fichero.version} desconocida: esta aplicación lee la 1 y la 2"))
    }
    val v2 = fichero.version == 2
    if (fichero.generos.isEmpty()) throw FicheroGenerosNoValido(listOf("No hay géneros que importar"))

    val errores = mutableListOf<String>()
    val vistos = HashSet<String>()
    val generos = mutableListOf<GeneroFichero>()
    fichero.generos.forEachIndexed { i, g ->
        val nombre = g.nombre.trim()
        val quien = if (nombre.isEmpty()) "Género ${i + 1}" else nombre
        val antes = errores.size
        if (nombre.isEmpty()) errores += "$quien: el nombre está vacío"
        else if (nombre.length > NOMBRE_STOCK_MAXIMO) {
            errores += "$quien: el nombre admite como máximo $NOMBRE_STOCK_MAXIMO caracteres"
        } else if (!vistos.add(nombre.lowercase())) {
            errores += "$quien: el nombre está repetido en el fichero"
        }
        val unidad = unidadDe(g.unidad)
        if (unidad == null) errores += "$quien: unidad no válida «${g.unidad}» (usa UD, KG o L)"
        var familia: String? = null
        var tipo: TipoArticulo? = null
        var ubicacion: String? = null
        if (!v2) {
            if (g.familia != null || g.tipo != null || g.ubicacion != null) {
                errores += "$quien: la versión 1 no admite familia, tipo ni ubicación (usa la versión 2)"
            }
        } else {
            familia = g.familia?.trim()?.takeIf { it.isNotEmpty() }
            if (familia == null) errores += "$quien: falta la familia"
            if (g.tipo == null || g.tipo.isBlank()) errores += "$quien: falta el tipo"
            else {
                tipo = tipoDe(g.tipo)
                if (tipo == null) errores += "$quien: tipo no válido «${g.tipo}» (usa MATERIA_PRIMA, ELABORACION_PROPIA o MERCANCIA)"
            }
            ubicacion = g.ubicacion?.trim()?.takeIf { it.isNotEmpty() }
        }
        if (errores.size == antes && unidad != null) generos += GeneroFichero(nombre, unidad, familia, tipo, ubicacion)
    }
    if (errores.isNotEmpty()) throw FicheroGenerosNoValido(errores)
    return generos
}

private fun unidadDe(texto: String): UnidadStock? = when (texto.trim().uppercase()) {
    "UD" -> UnidadStock.UD
    "KG" -> UnidadStock.KG
    "L" -> UnidadStock.L
    else -> null
}

private fun tipoDe(texto: String): TipoArticulo? = TipoArticulo.entries.firstOrNull { it.name == texto.trim().uppercase() }

/** Estricto: un campo mal escrito es un error, no se ignora. */
private val JSON = Json { ignoreUnknownKeys = false }

@Serializable
private data class FicheroGenerosJson(val version: Int, val generos: List<GeneroJson>)

@Serializable
private data class GeneroJson(
    val nombre: String,
    val unidad: String,
    val familia: String? = null,
    val tipo: String? = null,
    val ubicacion: String? = null,
)
