package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.domain.inventario.MaestroStock

/** El grupo de lo que no tiene familia (o cuya familia ya no se conoce): va siempre el último. */
internal const val SIN_FAMILIA = "Sin familia"

/**
 * Reparte [items] por familia, para una lista con cabeceras. Los grupos siguen el orden de [familias] y solo salen los
 * que tienen algo; un ítem sin familia, o con una que no está en [familias], va al final en [SIN_FAMILIA]. Una familia
 * de baja se queda en [familias] y su grupo sale con su nombre. Dentro de cada grupo, los ítems conservan el orden con
 * que llegan. [familiaDe] da el id de la familia del ítem.
 */
internal fun <T> agruparPorFamilia(
    items: List<T>,
    familiaDe: (T) -> String?,
    familias: List<MaestroStock>,
): List<Pair<String, List<T>>> {
    val porId = items.groupBy { item -> familiaDe(item)?.takeIf { id -> familias.any { it.id == id } } }
    val grupos = familias.mapNotNull { f -> porId[f.id]?.let { f.nombre to it } }
    return grupos + listOfNotNull(porId[null]?.let { SIN_FAMILIA to it })
}

/** El buscador: [texto] está en [buscado] sin distinguir mayúsculas ni tildes; un buscador en blanco lo deja pasar. */
internal fun coincideConTexto(texto: String, buscado: String): Boolean =
    sinTildes(texto).contains(sinTildes(buscado.trim()))
