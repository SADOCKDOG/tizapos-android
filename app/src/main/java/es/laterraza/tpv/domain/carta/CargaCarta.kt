package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import java.math.BigDecimal

/**
 * Carta y sala completas para la primera carga del bar: lo que trae el fichero
 * de carta en release. Antes de guardar nada se comprueba entera con [errores];
 * una carta a medias no entra.
 */
data class CargaCarta(
    val zonas: List<Zona>,
    val mesas: List<Mesa>,
    val puestos: List<Puesto>,
    val pases: List<Pase>,
    val familias: List<Familia>,
    val productos: List<Producto>,
    val notas: List<NotaRapida>,
) {
    /** Todos los problemas, en el orden del fichero. Vacía si se puede cargar. */
    fun errores(): List<String> = buildList {
        repetidos("Zona", zonas.map { it.id })
        repetidos("Mesa", mesas.map { it.id })
        repetidos("Puesto", puestos.map { it.id })
        repetidos("Pase", pases.map { it.id })
        repetidos("Familia", familias.map { it.id })
        repetidos("Producto", productos.map { it.id })
        repetidos("Formato", productos.flatMap { p -> p.formatos.map { it.id } })
        repetidos("Nota", notas.map { it.id })

        zonas.forEach { if (it.nombre.isBlank()) add("Zona ${it.id}: falta el nombre") }
        puestos.forEach { if (it.nombre.isBlank()) add("Puesto ${it.id}: falta el nombre") }
        pases.forEach { if (it.nombre.isBlank()) add("Pase ${it.id}: falta el nombre") }
        familias.forEach { if (it.nombre.isBlank()) add("Familia ${it.id}: falta el nombre") }

        val zonasPorId = zonas.associateBy { it.id }
        zonas.filter { z -> z.tieneMesas && mesas.none { it.zonaId == z.id } }
            .forEach { add("La zona ${it.nombre} (${it.id}) no tiene mesas") }
        val barras = zonas.count { !it.tieneMesas }
        if (barras > 1) add("Solo puede haber una zona de barra y hay $barras")

        mesas.forEach { m ->
            val quien = "Mesa ${m.nombre} (${m.id})"
            if (m.nombre.isBlank()) add("Mesa ${m.id}: falta el nombre")
            val zona = zonasPorId[m.zonaId]
            when {
                zona == null -> add("$quien: no existe la zona ${m.zonaId}")
                !zona.tieneMesas -> add("$quien: la zona ${m.zonaId} es de barra y no lleva mesas")
            }
            if (m.plazas < 1) add("$quien: tiene que tener al menos una plaza")
        }

        val familiaIds = familias.map { it.id }.toSet()
        val puestoIds = puestos.map { it.id }.toSet()
        val paseIds = pases.map { it.id }.toSet()
        productos.forEach { p ->
            val quien = "${p.nombre} (${p.id})"
            erroresProducto(p, familiaIds, puestoIds, paseIds).forEach { e -> add(textoDeCarga(p, quien, e)) }
        }

        notas.forEach { n ->
            if (n.texto.isBlank()) add("Nota ${n.id}: falta el texto")
            if (n.familiaId != null && n.familiaId !in familiaIds) {
                add("Nota «${n.texto}»: no existe la familia ${n.familiaId}")
            }
        }
    }

    /** Lanza [CartaNoValida] con todos los errores si hay alguno. */
    fun validar() {
        val errores = errores()
        if (errores.isNotEmpty()) throw CartaNoValida(errores)
    }

    private fun MutableList<String>.repetidos(que: String, ids: List<String>) {
        ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.forEach { add("$que repetido: $it") }
    }

    companion object {
        /** Los tipos de IVA vigentes en España: general, reducido, superreducido y exento. */
        val IVA_ADMITIDOS = listOf(
            VatRate.EXEMPT.percent, VatRate.SUPER_REDUCED.percent, VatRate.REDUCED.percent, VatRate.GENERAL.percent,
        )
    }
}

/** El fichero de carta tiene errores; [errores] los lista todos. */
class CartaNoValida(val errores: List<String>) :
    IllegalArgumentException("La carta no es válida:\n" + errores.joinToString("\n") { "· $it" })

/**
 * Un precio escrito a mano, en euros: «8», «8,50» o «8.5». Nulo si no es un
 * importe positivo con, como mucho, dos decimales.
 */
fun precioEnEuros(texto: String): Cents? {
    val numero = texto.trim().replace(',', '.').comoImporte() ?: return null
    if (numero.stripTrailingZeros().scale() > 2) return null
    // Más de 18 cifras no caben en un Long: es un precio no válido, no una excepción.
    return try { Cents(numero.movePointRight(2).longValueExact()) } catch (_: ArithmeticException) { null }
}

private fun String.comoImporte(): BigDecimal? =
    if (matches(Regex("""\d+(\.\d+)?"""))) BigDecimal(this) else null

/** Los textos de siempre del fichero de carta: «Producto X: …», «Nombre (id): …», «Nombre (id), Formato: …». */
private fun textoDeCarga(p: Producto, quien: String, e: ErrorCampo): String = when {
    e.campo == "nombre" -> "Producto ${p.id}: ${e.texto}"
    e.campo.endsWith(".precio") || e.campo.endsWith(".coste") ->
        "$quien, ${p.formatos[e.campo.split('.')[1].toInt()].nombre}: ${e.texto}"
    else -> "$quien: ${e.texto}"
}
