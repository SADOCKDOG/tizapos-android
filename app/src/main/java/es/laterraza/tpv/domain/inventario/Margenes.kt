package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.money.Cents
import java.text.Collator
import java.util.Locale

/**
 * Lo que cuesta un formato: [coste] es null si no se sabe entero. [aMano], si es el coste manual y no el de la
 * referencia; [falta], los ids de los productos de la referencia que no tienen coste.
 */
data class CosteFormato(val coste: Cents?, val aMano: Boolean, val falta: List<String>)

/** Con referencia cuenta solo la suya, y entera o nada; sin ella, el coste [manual], si se sabe: 0 es que no. */
fun costeDeFormato(referencia: List<LineaEscandallo>, manual: Cents?, costeDe: (String) -> Cents?): CosteFormato {
    if (referencia.isEmpty()) {
        val conocido = manual?.takeIf { it.value > 0 }
        return CosteFormato(conocido, aMano = conocido != null, falta = emptyList())
    }
    val falta = sinCoste(referencia, costeDe)
    return CosteFormato(if (falta.isEmpty()) costeEscandallo(referencia, costeDe) else null, aMano = false, falta)
}

/** Un formato en la lista de márgenes. [margen] y [coste] son null si el coste no se sabe; [falta], de qué productos. */
data class FilaMargen(
    val productoId: String,
    val producto: String,
    val formato: String,
    /** Con IVA, como en la carta. */
    val precio: Cents,
    val coste: Cents?,
    val margen: Margen?,
    val costeAMano: Boolean,
    val falta: List<String>,
)

/**
 * Una fila por formato de [productos]: primero las que tienen margen, de menor a mayor porcentaje, y después las que no.
 * A igual porcentaje, de menor a mayor importe: una pérdida que se redondea a 0 % queda delante de lo que no pierde.
 * Después, por nombre del producto y por el orden de sus formatos. Solo hay que pasarle productos activos con sus
 * formatos activos. [referencias] va por id de formato; [costeDe] y [nombreDe], por id de producto de inventario.
 */
fun filasDeMargen(
    productos: List<Producto>,
    referencias: Map<String, List<LineaEscandallo>>,
    costeDe: (String) -> Cents?,
    nombreDe: (String) -> String,
): List<FilaMargen> {
    val porNombre = Collator.getInstance(Locale.forLanguageTag("es-ES")).apply { strength = Collator.PRIMARY }
    return productos
        .flatMap { p ->
            p.formatos.sortedBy { it.orden }.map { f ->
                val c = costeDeFormato(referencias[f.id].orEmpty(), f.coste, costeDe)
                FilaMargen(p.id, p.nombre, f.nombre, f.precio, c.coste, margen(f.precio, p.iva, c.coste), c.aMano, c.falta.map(nombreDe))
            }
        }
        .sortedWith(
            compareBy<FilaMargen, Int?>(nullsLast()) { it.margen?.porcentaje }
                .thenBy(nullsLast<Cents>()) { it.margen?.importe }
                .thenComparator { a, b -> porNombre.compare(a.producto, b.producto) },
        )
}
