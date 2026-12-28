package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate

/**
 * Un ingrediente de un escandallo: cuánto de un producto de stock lleva una unidad del formato. [cantidad] es lo que
 * lleva ya limpio y [rendimientoMilli], qué parte queda al limpiarlo o pelarlo, en milésimas (800 = 80 %).
 */
data class LineaEscandallo(val productoStockId: String, val cantidad: Milesimas, val rendimientoMilli: Int = RENDIMIENTO_TOTAL) {
    /**
     * Lo que se gasta por unidad: cantidad × 1000 / rendimiento, a la milésima (mitad hacia arriba). Es lo que descuenta
     * y lo que cuesta. Un rendimiento de 0 o negativo no se puede guardar; si llegara de la base cuenta como 100 %,
     * porque nada de esto puede impedir cobrar.
     */
    val bruta: Milesimas
        get() {
            if (rendimientoMilli <= 0 || cantidad.value <= 0) return cantidad
            val redondeada = Math.floorDiv(cantidad.value * 2_000 + rendimientoMilli, 2L * rendimientoMilli)
            return Milesimas(redondeada.coerceAtLeast(1))
        }
}

/** El rendimiento de lo que no pierde nada: el 100 %. */
const val RENDIMIENTO_TOTAL = 1_000

/** Los rendimientos que se pueden guardar: del 1 al 100 %. */
val RENDIMIENTOS = 10..RENDIMIENTO_TOTAL

/** El rendimiento en tanto por ciento, sin el signo: «80», o «85,5» si no es entero. */
fun textoRendimiento(milli: Int): String = textoNumero(Milesimas(milli * 100L))

/**
 * Σ cantidad bruta × coste / 1000, redondeado al céntimo (mitad hacia arriba) una sola vez, al final.
 * Un ingrediente sin coste cuenta como 0. Devuelve `null` si el escandallo está vacío.
 *
 * Todo en enteros: la suma se hace en milésimas de céntimo (milésimas × céntimos por unidad).
 */
fun costeEscandallo(lineas: List<LineaEscandallo>, costeDe: (String) -> Cents?): Cents? {
    if (lineas.isEmpty()) return null
    val milesimasDeCentimo = lineas.sumOf { it.bruta.value * (costeDe(it.productoStockId)?.value ?: 0L) }
    return Cents(Math.floorDiv(milesimasDeCentimo + 500, 1000L))
}

/** Ids de los productos cuyo coste falta o es 0, en el orden de las líneas: con alguno, el coste calculado no es de fiar. */
fun sinCoste(lineas: List<LineaEscandallo>, costeDe: (String) -> Cents?): List<String> =
    lineas.map { it.productoStockId }.filter { (costeDe(it)?.value ?: 0L) == 0L }

/** Margen de un formato: importe en céntimos y porcentaje entero sobre el precio sin IVA. */
data class Margen(val importe: Cents, val porcentaje: Int)

/**
 * Margen sobre el precio sin IVA, que se obtiene con la misma regla que el desglose del ticket
 * ([VatRate.splitIncludingVat]). El porcentaje es margen / precio sin IVA, entero y con la mitad
 * hacia arriba. Devuelve `null` si no se conoce el coste.
 */
fun margen(precioConIva: Cents, iva: VatRate, coste: Cents?): Margen? {
    if (coste == null) return null
    val sinIva = iva.splitIncludingVat(precioConIva).net
    val importe = sinIva - coste
    val porcentaje = if (sinIva.value <= 0) 0
    else Math.floorDiv(importe.value * 200 + sinIva.value, 2 * sinIva.value).toInt()
    return Margen(importe, porcentaje)
}

/** Lo que hace falta saber de una línea vendida para descontar stock. */
data class LineaVendida(val formatoId: String, val cantidad: Int, val anulada: Boolean)

/**
 * Consumo total por producto de stock de una venta: cantidad vendida × cantidad bruta del ingrediente,
 * sumado por producto. Las líneas anuladas no cuentan; las invitaciones sí (no están anuladas).
 */
fun consumoDeVenta(
    lineas: List<LineaVendida>,
    escandalloDe: (String) -> List<LineaEscandallo>,
): Map<String, Milesimas> {
    return consumo(lineas.filter { !it.anulada }.map { it.formatoId to it.cantidad }, escandalloDe)
}

/** Suma por producto de stock de cantidad × cantidad bruta del ingrediente, para pares (formato, cantidad). */
internal fun consumo(
    formatosYCantidades: List<Pair<String, Int>>,
    escandalloDe: (String) -> List<LineaEscandallo>,
): Map<String, Milesimas> {
    val total = LinkedHashMap<String, Long>()
    for ((formatoId, cantidad) in formatosYCantidades) {
        for (ing in escandalloDe(formatoId)) {
            total[ing.productoStockId] = (total[ing.productoStockId] ?: 0L) + cantidad * ing.bruta.value
        }
    }
    return total.mapValues { Milesimas(it.value) }
}

/** Lo que puede estar mal en un escandallo. */
sealed interface ErrorEscandallo {
    val mensaje: String

    data class CantidadNoValida(val productoStockId: String, val nombre: String) : ErrorEscandallo {
        override val mensaje get() = "La cantidad de «$nombre» no es válida."
    }

    data class RendimientoNoValido(val productoStockId: String, val nombre: String) : ErrorEscandallo {
        override val mensaje get() = "El rendimiento de «$nombre» tiene que ser un número entero entre 1 y 100 %."
    }

    data class ProductoRepetido(val productoStockId: String, val nombre: String) : ErrorEscandallo {
        override val mensaje get() = "«$nombre» está repetido."
    }

    data class ProductoDeBaja(val productoStockId: String, val nombre: String) : ErrorEscandallo {
        override val mensaje get() = "«$nombre» está de baja."
    }
}

/**
 * Valida un escandallo: producto activo (uno desconocido se trata como de baja), cantidad mayor que
 * cero y sin decimales en «ud», rendimiento entre el 1 y el 100 % (en «ud» solo el 100) y sin repetir
 * producto (un solo error por producto repetido).
 */
fun erroresEscandallo(
    lineas: List<LineaEscandallo>,
    productos: Map<String, ProductoStock>,
): List<ErrorEscandallo> = buildList {
    val repetidos = lineas.groupingBy { it.productoStockId }.eachCount().filterValues { it > 1 }.keys
    val avisados = HashSet<String>()
    for (l in lineas) {
        val p = productos[l.productoStockId]
        val nombre = p?.nombre ?: l.productoStockId
        if (p == null || !p.activo) {
            add(ErrorEscandallo.ProductoDeBaja(l.productoStockId, nombre))
            continue
        }
        if (l.cantidad.value <= 0 || (!p.unidad.admiteDecimales && l.cantidad.value % 1000 != 0L)) {
            add(ErrorEscandallo.CantidadNoValida(l.productoStockId, nombre))
        }
        if (l.rendimientoMilli !in RENDIMIENTOS || (!p.unidad.admiteDecimales && l.rendimientoMilli != RENDIMIENTO_TOTAL)) {
            add(ErrorEscandallo.RendimientoNoValido(l.productoStockId, nombre))
        }
        if (l.productoStockId in repetidos && avisados.add(l.productoStockId)) {
            add(ErrorEscandallo.ProductoRepetido(l.productoStockId, nombre))
        }
    }
}
