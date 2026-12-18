package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.carta.normalizar

/**
 * Un género del fichero de importación, con el nombre ya recortado. En la versión 1 del fichero solo hay nombre y
 * unidad; en la 2, [familia] y [tipo] vienen siempre y [ubicacion] es opcional. La familia y la ubicación son nombres
 * de maestros, no ids.
 */
data class GeneroFichero(
    val nombre: String,
    val unidad: UnidadStock,
    val familia: String? = null,
    val tipo: TipoArticulo? = null,
    val ubicacion: String? = null,
)

/** El fichero de géneros no se puede importar; lleva todos los motivos juntos. */
class FicheroGenerosNoValido(val errores: List<String>) : Exception(errores.joinToString("; "))

/** Un valor de la tablet y el que pondría la importación. */
data class Cambio<T>(val antes: T, val despues: T)

/**
 * Un género del fichero que ya está en la tablet, activo o de baja. [familia], [tipo] y [ubicacion] solo llevan algo
 * si la importación lo cambiaría (nombres de la familia y la ubicación, «antes → después»); [fichero] es la entrada
 * del fichero que lo reclasificaría.
 */
data class GeneroExistente(
    val nombre: String,
    val deBaja: Boolean,
    val unidadTablet: UnidadStock,
    val unidadFichero: UnidadStock,
    val familia: Cambio<String?>? = null,
    val tipo: Cambio<TipoArticulo>? = null,
    val ubicacion: Cambio<String?>? = null,
    val fichero: GeneroFichero? = null,
) {
    val otraUnidad: Boolean get() = unidadTablet != unidadFichero
}

/**
 * Lo que haría la importación: los géneros que se darían de alta, los que ya existen y se saltan, los que se
 * reclasificarían (misma unidad, activos, con familia, tipo o ubicación que cambian) y las familias y ubicaciones del
 * fichero que no existen o están de baja. Con alguna desconocida no se debe importar nada.
 */
data class VistaPreviaGeneros(
    val nuevos: List<GeneroFichero>,
    val yaExisten: List<GeneroExistente>,
    val aReclasificar: List<GeneroExistente> = emptyList(),
    val familiasDesconocidas: List<String> = emptyList(),
    val ubicacionesDesconocidas: List<String> = emptyList(),
) {
    val hayDesconocidas: Boolean get() = familiasDesconocidas.isNotEmpty() || ubicacionesDesconocidas.isNotEmpty()
}

/** La clave con la que un género del fichero es el de la tablet: nombre recortado y en minúsculas. */
fun claveGenero(nombre: String) = nombre.trim().lowercase()

/** El maestro activo con ese nombre (sin distinguir mayúsculas ni acentos), o null. */
fun List<MaestroStock>.activoConNombre(nombre: String): MaestroStock? =
    firstOrNull { it.activo && normalizar(it.nombre) == normalizar(nombre) }

/**
 * Compara el fichero con los productos de la tablet, activos y de baja. «Ya existe» es el mismo nombre
 * recortado y en minúsculas (sin igualar acentos). Mantiene el orden del fichero.
 *
 * Con la versión 2, un existente activo y con la misma unidad se reclasifica: manda la familia y el tipo del fichero;
 * la ubicación del fichero solo se pone si el producto no tiene ninguna. [familias] y [ubicaciones] son todos los
 * maestros (también de baja): se emparejan por nombre solo con los activos.
 */
fun vistaPreviaGeneros(
    fichero: List<GeneroFichero>,
    existentes: List<ProductoStock>,
    familias: List<MaestroStock> = emptyList(),
    ubicaciones: List<MaestroStock> = emptyList(),
): VistaPreviaGeneros {
    val porClave = HashMap<String, ProductoStock>()
    // Si hubiera repetidos en la tablet, un activo manda sobre uno de baja.
    existentes.sortedBy { it.activo }.forEach { porClave[claveGenero(it.nombre)] = it }
    val nombreFamilia = familias.associate { it.id to it.nombre }
    val nombreUbicacion = ubicaciones.associate { it.id to it.nombre }
    val nuevos = mutableListOf<GeneroFichero>()
    val yaExisten = mutableListOf<GeneroExistente>()
    val aReclasificar = mutableListOf<GeneroExistente>()
    val familiasDesconocidas = LinkedHashMap<String, String>()
    val ubicacionesDesconocidas = LinkedHashMap<String, String>()
    for (g in fichero) {
        val familia = g.familia?.let { f -> familias.activoConNombre(f).also { if (it == null) familiasDesconocidas.putIfAbsent(normalizar(f), f) } }
        val ubicacion = g.ubicacion?.let { u -> ubicaciones.activoConNombre(u).also { if (it == null) ubicacionesDesconocidas.putIfAbsent(normalizar(u), u) } }
        val p = porClave[claveGenero(g.nombre)]
        if (p == null) {
            nuevos += g
            continue
        }
        val existente = GeneroExistente(p.nombre, deBaja = !p.activo, unidadTablet = p.unidad, unidadFichero = g.unidad)
        if (!p.activo || existente.otraUnidad || g.familia == null) {
            yaExisten += existente
            continue
        }
        val cambioFamilia = familia?.takeIf { it.id != p.familiaId }
            ?.let { Cambio(p.familiaId?.let { id -> nombreFamilia[id] ?: id }, it.nombre) }
        val cambioTipo = g.tipo?.takeIf { it != p.tipo }?.let { Cambio(p.tipo, it) }
        val cambioUbicacion = if (p.ubicacionId == null) ubicacion?.let { Cambio(null, it.nombre) } else null
        if (cambioFamilia == null && cambioTipo == null && cambioUbicacion == null) yaExisten += existente
        else aReclasificar += existente.copy(familia = cambioFamilia, tipo = cambioTipo, ubicacion = cambioUbicacion, fichero = g)
    }
    return VistaPreviaGeneros(
        nuevos, yaExisten, aReclasificar, familiasDesconocidas.values.toList(), ubicacionesDesconocidas.values.toList(),
    )
}
