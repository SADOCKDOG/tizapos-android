package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate

/**
 * Las reglas de un plato, las mismas para el fichero de carta y para la
 * edición en Gestión. Los textos son cortos porque van junto al campo;
 * `CargaCarta` les pone delante de quién son.
 */
/** Tope de negocio de un precio o un coste: 9.999,99 €. */
const val IMPORTE_MAXIMO_CENTIMOS = 999_999L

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
    p.formatos.forEachIndexed { i, f ->
        if (f.nombre.isBlank()) add(ErrorCampo("formato.$i.nombre", "un formato no tiene nombre"))
        if (!f.precio.isPositive()) add(ErrorCampo("formato.$i.precio", "el precio tiene que ser mayor que 0"))
        else if (f.precio.value > IMPORTE_MAXIMO_CENTIMOS) add(ErrorCampo("formato.$i.precio", "el precio es demasiado alto"))
        if (f.coste != null && f.coste.value < 0) add(ErrorCampo("formato.$i.coste", "el coste no puede ser negativo"))
        else if (f.coste != null && f.coste.value > IMPORTE_MAXIMO_CENTIMOS) add(ErrorCampo("formato.$i.coste", "el coste es demasiado alto"))
    }
}

fun erroresFamilia(nombre: String): List<ErrorCampo> =
    if (nombre.isBlank()) listOf(ErrorCampo("nombre", "falta el nombre")) else emptyList()

/** Un formato tal como está en el formulario: el precio y el coste, como texto en euros. */
data class BorradorFormato(val id: String?, val nombre: String, val precio: String, val coste: String = "")

/** Un plato tal como está en el formulario. Sin [id], es un alta. */
data class BorradorPlato(
    val id: String?,
    val nombre: String,
    val familiaId: String,
    val puestoId: String,
    val paseId: String,
    val iva: Int,
    val formatos: List<BorradorFormato>,
    val alergenos: Set<Alergeno>,
) {
    companion object {
        fun desde(p: Producto) = BorradorPlato(
            p.id, p.nombre, p.familiaId, p.puestoId, p.paseId, p.iva.percent,
            p.formatos.sortedBy { it.orden }.map { BorradorFormato(it.id, it.nombre, euros(it.precio), it.coste?.let(::euros).orEmpty()) },
            p.alergenos,
        )
    }
}

sealed interface ResultadoBorrador {
    data class Valido(val producto: Producto) : ResultadoBorrador
    data class NoValido(val errores: List<ErrorCampo>) : ResultadoBorrador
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
): ResultadoBorrador {
    val errores = mutableListOf<ErrorCampo>()
    if (formatos.isEmpty()) errores += ErrorCampo("formatos", "hace falta al menos un formato")
    val productoId = id ?: nuevoId()
    val leidos = formatos.mapIndexedNotNull { i, f ->
        val precio = precioEnEuros(f.precio.trim())
        val coste = f.coste.trim().takeIf { it.isNotEmpty() }?.let { precioEnEuros(it) }
        if (precio == null) errores += ErrorCampo("formato.$i.precio", "precio no válido «${f.precio}»")
        if (f.coste.isNotBlank() && coste == null) errores += ErrorCampo("formato.$i.coste", "coste no válido «${f.coste}»")
        if (precio == null) null else Formato(f.id ?: nuevoId(), productoId, f.nombre.trim(), precio, coste, orden = i + 1)
    }
    if (errores.isNotEmpty()) return ResultadoBorrador.NoValido(errores)
    val p = Producto(productoId, familiaId, nombre.trim(), VatRate(iva), puestoId, paseId, leidos, alergenos, orden)
    val reglas = erroresProducto(p, familiaIds, puestoIds, paseIds)
    return if (reglas.isEmpty()) ResultadoBorrador.Valido(p) else ResultadoBorrador.NoValido(reglas)
}

/** El plato en una línea, para el antes y el después de la auditoría. Los importes, en céntimos. */
fun Producto.resumen(): String = listOf(
    "nombre=$nombre",
    "familia=$familiaId",
    "puesto=$puestoId",
    "pase=$paseId",
    "iva=${iva.percent}",
    "formatos=" + formatos.sortedBy { it.orden }.joinToString(" | ") { f ->
        "${f.nombre} ${f.precio.value}" + (f.coste?.let { " (coste ${it.value})" } ?: "")
    },
    "alergenos=" + alergenos.map { it.codigo }.sorted().joinToString(","),
).joinToString("; ")

fun Familia.resumen(): String = "nombre=$nombre; orden=$orden"

private fun euros(c: Cents): String = "%d,%02d".format(c.value / 100, c.value % 100)
