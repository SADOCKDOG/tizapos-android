package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate

/**
 * Las reglas de un plato, las mismas para el fichero de carta y para la
 * edición en Gestión. Los textos son cortos porque van junto al campo;
 * `CargaCarta` les pone delante de quién son.
 */
/** Tope de negocio de un precio o un coste: 9.999,99 €. */
const val IMPORTE_MAXIMO_CENTIMOS = 999_999L

const val DESCRIPCION_MAXIMA = 200

fun erroresProducto(
    p: Producto,
    familiaIds: Set<String>,
    puestoIds: Set<String>,
    paseIds: Set<String>,
): List<ErrorCampo> = buildList {
    if (p.nombre.isBlank()) add(ErrorCampo("nombre", "falta el nombre"))
    if (p.familiaId !in familiaIds) add(ErrorCampo("familia", "no existe la familia ${p.familiaId}"))
    if (p.puestoId !in puestoIds) add(ErrorCampo("puesto", "no existe el puesto ${p.puestoId}"))
    if (p.paseId !in paseIds) add(ErrorCampo("pase", "no existe el pase ${p.paseId}"))
    if (p.iva.percent !in CargaCarta.IVA_ADMITIDOS) {
        add(ErrorCampo("iva", "el IVA ${p.iva.percent} % no es un tipo admitido (${CargaCarta.IVA_ADMITIDOS.joinToString()})"))
    }
    (p.alergenos - Alergeno.TODOS.toSet()).forEach { add(ErrorCampo("alergenos", "alérgeno desconocido ${it.codigo}")) }
    if (p.descripcion.length > DESCRIPCION_MAXIMA) {
        add(ErrorCampo("descripcion", "la descripción no puede pasar de $DESCRIPCION_MAXIMA caracteres"))
    }
    p.formatos.forEachIndexed { i, f ->
        // Desde la edición no salta nunca (el nombre se copia del maestro); sí en el fichero de carta.
        if (f.nombre.isBlank()) add(ErrorCampo("formato.$i.nombre", "un formato no tiene nombre"))
        if (!f.precio.isPositive()) add(ErrorCampo("formato.$i.precio", "el precio tiene que ser mayor que 0"))
        else if (f.precio.value > IMPORTE_MAXIMO_CENTIMOS) add(ErrorCampo("formato.$i.precio", "el precio es demasiado alto"))
        if (f.coste != null && f.coste.value < 0) add(ErrorCampo("formato.$i.coste", "el coste no puede ser negativo"))
        else if (f.coste != null && f.coste.value > IMPORTE_MAXIMO_CENTIMOS) add(ErrorCampo("formato.$i.coste", "el coste es demasiado alto"))
    }
}

fun erroresFamilia(nombre: String, otrasActivas: List<String> = emptyList()): List<ErrorCampo> = when {
    nombre.isBlank() -> listOf(ErrorCampo("nombre", "falta el nombre"))
    otrasActivas.any { normalizar(it) == normalizar(nombre) } -> listOf(ErrorCampo("nombre", "ya hay una familia con ese nombre"))
    else -> emptyList()
}

/**
 * Un formato tal como está en el formulario: el precio y el coste, como texto en euros. [referencia] son las líneas
 * de su referencia a inventario; `null` es «no se ha tocado».
 */
data class BorradorFormato(
    val id: String?,
    val nombreId: String,
    val precio: String,
    val coste: String = "",
    val referencia: List<LineaEscandallo>? = null,
)

/**
 * Un plato tal como está en el formulario. Sin [id], es un alta. En [descripcion], [fueraDeCarta] y
 * [alergenosRevisados], `null` es «no se ha tocado»: se queda lo guardado. [revisadosAhora]: la marca se ha puesto a mano
 * en esta edición; ver [hayQueRevisarAlergenos].
 */
data class BorradorPlato(
    val id: String?,
    val nombre: String,
    val familiaId: String,
    val puestoId: String,
    val paseId: String,
    val iva: Int,
    val formatos: List<BorradorFormato>,
    val alergenos: Set<Alergeno>,
    val descripcion: String? = null,
    val fueraDeCarta: Boolean? = null,
    val alergenosRevisados: Boolean? = null,
    val revisadosAhora: Boolean = false,
) {
    companion object {
        fun desde(p: Producto) = BorradorPlato(
            p.id, p.nombre, p.familiaId, p.puestoId, p.paseId, p.iva.percent,
            p.formatos.sortedBy { it.orden }.map { BorradorFormato(it.id, it.nombreId, euros(it.precio), it.coste?.let(::euros).orEmpty()) },
            p.alergenos, p.descripcion, p.fueraDeCarta, p.alergenosRevisados,
        )
    }
}

/**
 * Con los alérgenos revisados [antes], el plato ha cambiado de nombre o de descripción y en esta edición nadie ha tocado
 * ni los alérgenos ni la marca: puede ser ya otro plato. Mayúsculas, tildes y espacios no cuentan.
 */
fun BorradorPlato.hayQueRevisarAlergenos(antes: BorradorPlato): Boolean {
    fun cambia(ahora: String?, guardado: String?) = ahora != null && normalizar(ahora) != normalizar(guardado.orEmpty())
    return antes.alergenosRevisados == true && !revisadosAhora && alergenos == antes.alergenos &&
        (cambia(nombre, antes.nombre) || cambia(descripcion, antes.descripcion))
}

sealed interface ResultadoBorrador {
    data class Valido(val producto: Producto, val avisos: List<ErrorCampo> = emptyList()) : ResultadoBorrador
    data class NoValido(val errores: List<ErrorCampo>) : ResultadoBorrador
}

const val AVISO_COSTE = "El coste supera el precio de venta"

/** Avisos que no impiden guardar: hoy, solo un coste por encima del precio. */
fun BorradorPlato.avisos(): List<ErrorCampo> = formatos.mapIndexedNotNull { i, f ->
    val precio = precioEnEuros(f.precio.trim())
    val coste = f.coste.trim().takeIf { it.isNotEmpty() }?.let { precioEnEuros(it) }
    if (precio != null && coste != null && coste.value > precio.value) ErrorCampo("formato.$i.coste", AVISO_COSTE) else null
}

/**
 * Convierte el formulario en un plato. Primero lo que no se puede leer (un
 * precio mal escrito, ningún formato); si todo se lee, las reglas de la carta.
 */
fun BorradorPlato.aProducto(
    nuevoId: () -> String,
    orden: Int,
    familiaIds: Set<String>,
    puestoIds: Set<String>,
    paseIds: Set<String>,
    maestros: List<NombreFormato>,
): ResultadoBorrador {
    val errores = mutableListOf<ErrorCampo>()
    if (formatos.isEmpty()) errores += ErrorCampo("formatos", "hace falta al menos un formato")
    val productoId = id ?: nuevoId()
    val leidos = formatos.mapIndexedNotNull { i, f ->
        val precio = precioEnEuros(f.precio.trim())
        val coste = f.coste.trim().takeIf { it.isNotEmpty() }?.let { precioEnEuros(it) }
        if (precio == null) {
            errores += ErrorCampo("formato.$i.precio", if (f.precio.isBlank()) "falta el precio" else "precio no válido «${f.precio}»")
        }
        if (f.coste.isNotBlank() && coste == null) errores += ErrorCampo("formato.$i.coste", "coste no válido «${f.coste}»")
        val maestro = maestros.firstOrNull { it.id == f.nombreId && it.activo }
        if (maestro == null) {
            errores += ErrorCampo("formato.$i.nombre", "elige un nombre de formato")
        } else if (formatos.take(i).any { it.nombreId == f.nombreId }) {
            errores += ErrorCampo("formato.$i.nombre", "este formato ya está en el producto")
        }
        if (precio == null || maestro == null) null
        else Formato(f.id ?: nuevoId(), productoId, maestro.nombre, precio, coste, orden = i + 1, nombreId = maestro.id)
    }
    if (errores.isNotEmpty()) return ResultadoBorrador.NoValido(errores)
    val p = Producto(
        productoId, familiaId, nombre.trim(), VatRate(iva), puestoId, paseId, leidos, alergenos, orden,
        descripcion = descripcion.orEmpty().trim(), fueraDeCarta = fueraDeCarta ?: false, alergenosRevisados = alergenosRevisados ?: false,
    )
    val reglas = erroresProducto(p, familiaIds, puestoIds, paseIds)
    return if (reglas.isEmpty()) ResultadoBorrador.Valido(p, avisos()) else ResultadoBorrador.NoValido(reglas)
}

/**
 * El plato en una línea, para el antes y el después de la auditoría. Los importes, en céntimos. La descripción y las
 * marcas, solo si no son las de fábrica; la descripción va la última porque puede llevar «; » dentro.
 */
fun Producto.resumen(): String = listOfNotNull(
    "nombre=$nombre",
    "familia=$familiaId",
    "puesto=$puestoId",
    "pase=$paseId",
    "iva=${iva.percent}",
    "formatos=" + formatos.sortedBy { it.orden }.joinToString(" | ") { f ->
        "${f.nombre} ${f.precio.value}" + (f.coste?.let { " (coste ${it.value})" } ?: "")
    },
    "alergenos=" + alergenos.map { it.codigo }.sorted().joinToString(","),
    "fueraDeCarta=1".takeIf { fueraDeCarta },
    "alergenosRevisados=1".takeIf { alergenosRevisados },
    "descripcion=$descripcion".takeIf { descripcion.isNotEmpty() },
).joinToString("; ")

fun Familia.resumen(): String = "nombre=$nombre; orden=$orden" + if (enWeb) "" else "; enWeb=0"

/** «1,50»: siempre con dos decimales, sin símbolo ni separador de millares. */
internal fun euros(c: Cents): String = "%d,%02d".format(c.value / 100, c.value % 100)
