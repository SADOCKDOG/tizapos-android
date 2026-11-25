package es.laterraza.tpv.domain.inventario

/** Un género del fichero de importación, con el nombre ya recortado. */
data class GeneroFichero(val nombre: String, val unidad: UnidadStock)

/** El fichero de géneros no se puede importar; lleva todos los motivos juntos. */
class FicheroGenerosNoValido(val errores: List<String>) : Exception(errores.joinToString("; "))

/** Un género del fichero que ya está en la tablet, activo o de baja. */
data class GeneroExistente(
    val nombre: String,
    val deBaja: Boolean,
    val unidadTablet: UnidadStock,
    val unidadFichero: UnidadStock,
) {
    val otraUnidad: Boolean get() = unidadTablet != unidadFichero
}

/** Lo que haría la importación: los géneros que se darían de alta y los que ya existen y se saltan. */
data class VistaPreviaGeneros(
    val nuevos: List<GeneroFichero>,
    val yaExisten: List<GeneroExistente>,
)

private fun claveGenero(nombre: String) = nombre.trim().lowercase()

/**
 * Compara el fichero con los productos de la tablet, activos y de baja. «Ya existe» es el mismo nombre
 * recortado y en minúsculas (sin igualar acentos). Mantiene el orden del fichero.
 */
fun vistaPreviaGeneros(fichero: List<GeneroFichero>, existentes: List<ProductoStock>): VistaPreviaGeneros {
    val porClave = HashMap<String, ProductoStock>()
    // Si hubiera repetidos en la tablet, un activo manda sobre uno de baja.
    existentes.sortedBy { it.activo }.forEach { porClave[claveGenero(it.nombre)] = it }
    val nuevos = mutableListOf<GeneroFichero>()
    val yaExisten = mutableListOf<GeneroExistente>()
    for (g in fichero) {
        val p = porClave[claveGenero(g.nombre)]
        if (p == null) nuevos += g
        else yaExisten += GeneroExistente(g.nombre, deBaja = !p.activo, unidadTablet = p.unidad, unidadFichero = g.unidad)
    }
    return VistaPreviaGeneros(nuevos, yaExisten)
}
