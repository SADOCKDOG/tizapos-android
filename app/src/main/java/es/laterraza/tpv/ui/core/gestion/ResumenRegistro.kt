package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.nombre
import es.laterraza.tpv.domain.money.Cents

// El antes y el después de platos y familias se guardan como `clave=valor; …` (Producto.resumen y
// Familia.resumen), con ids y céntimos. Aquí se pasan a texto del bar; lo guardado no se toca.

/** Los nombres de Gestión para traducir los ids del resumen, también los de baja. */
internal data class NombresCarta(
    val familias: Map<String, String>,
    val puestos: Map<String, String>,
    val pases: Map<String, String>,
)

private val FORMATO = Regex("""^(.*) (-?\d+)(?: \(coste (-?\d+)\))?$""")

private fun euros(centimos: String): String = centimos.toLongOrNull()?.let { Cents(it).format() } ?: centimos

/** El resumen como pares «etiqueta» → valor legible, en el orden en que se guardó. */
internal fun camposDe(resumen: String, n: NombresCarta): LinkedHashMap<String, String> {
    val campos = LinkedHashMap<String, String>()
    // La descripción va la última y puede llevar «; » dentro: se aparta antes de separar los demás.
    val descripcion = resumen.substringAfter("; descripcion=", "")
    resumen.substringBefore("; descripcion=").split("; ").forEach { parte ->
        val clave = parte.substringBefore('=')
        val valor = parte.substringAfter('=', "")
        when (clave) {
            "nombre" -> campos["Nombre"] = valor
            "familia" -> campos["Familia"] = n.familias[valor] ?: valor
            "puesto" -> campos["Puesto"] = n.puestos[valor] ?: valor
            "pase" -> campos["Pase"] = n.pases[valor] ?: valor
            "iva" -> campos["IVA"] = "$valor %"
            "orden" -> campos["Orden"] = valor
            "formatos" -> valor.split(" | ").filter { it.isNotBlank() }.forEach { f ->
                val m = FORMATO.matchEntire(f)
                if (m == null) {
                    campos["Formato $f"] = f
                } else {
                    val (nombre, precio, coste) = m.destructured
                    campos["Precio $nombre"] = euros(precio)
                    if (coste.isNotEmpty()) campos["Coste $nombre"] = euros(coste)
                }
            }
            "alergenos" -> campos["Alérgenos"] = valor.split(",").filter { it.isNotEmpty() }
                .joinToString(", ") { Alergeno(it).nombre }.ifEmpty { "ninguno" }
            "fueraDeCarta" -> campos["Fuera de carta"] = "sí"
            "alergenosRevisados" -> campos["Alérgenos revisados"] = "sí"
            "enWeb" -> campos["Se ve en la web"] = "no"
            else -> campos[clave] = valor
        }
    }
    if (descripcion.isNotEmpty()) campos["Descripción"] = descripcion
    return campos
}

/** El resumen solo guarda estas marcas cuando no están como de fábrica: si falta una, este es su valor. */
private val MARCAS_DE_FABRICA = mapOf("Fuera de carta" to "no", "Alérgenos revisados" to "no", "Se ve en la web" to "sí")

private fun Map<String, String>.texto(claves: Collection<String>): String =
    claves.joinToString(" · ") { "$it: ${this[it] ?: MARCAS_DE_FABRICA[it] ?: "—"}" }

/**
 * Antes y después para la línea del registro. En un alta, todos los datos (sin el orden); en un
 * cambio, solo lo que cambió. Un apunte sin diferencias, de antes de dejar de auditarlos, sale como «Sin cambios».
 * [rehechos] son los nombres de los formatos quitados y vueltos a añadir en el mismo guardado.
 */
internal fun antesYDespues(antes: String?, despues: String?, reactivados: Boolean, rehechos: String?, n: NombresCarta): Pair<String?, String?> {
    val d = despues?.let { camposDe(it, n) } ?: return antes to despues
    if (antes == null) return null to d.texto(d.keys - "Orden")
    val a = camposDe(antes, n)
    val cambian = (a.keys + d.keys).filter { a[it] != d[it] }
    val previo = cambian.takeIf { it.isNotEmpty() }?.let { a.texto(it) }
    val nuevo = listOfNotNull(
        cambian.takeIf { it.isNotEmpty() }?.let { d.texto(it) },
        rehechos?.let { "Quitado y vuelto a añadir: $it" },
    ).takeIf { it.isNotEmpty() }?.joinToString(" · ")
    if (reactivados) {
        return listOfNotNull("Formatos: de baja", previo).joinToString(" · ") to listOfNotNull("Formatos: activos", nuevo).joinToString(" · ")
    }
    return previo to (nuevo ?: "Sin cambios")
}
