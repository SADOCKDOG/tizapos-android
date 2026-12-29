package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents

/** Lo que un lote de una elaboración propia saca del almacén de un producto: sin rendimiento, tal como sale. */
data class Gasto(val productoId: String, val cantidad: Milesimas)

/**
 * Coste por unidad de un lote: lo gastado entre lo que ha salido, redondeado al céntimo (mitad hacia arriba) una sola
 * vez y con enteros. 0 es «no se sabe»: con algo sin coste lo es el del lote, porque a medias saldría más bajo que el
 * real, y por lo mismo un coste que redondea a 0 se queda en 1 céntimo.
 */
fun costeLote(gastos: List<Gasto>, costeDe: (String) -> Cents, salen: Milesimas): Cents {
    if (gastos.isEmpty() || salen.value <= 0) return Cents.ZERO
    var suma = 0L
    for (g in gastos) {
        val coste = costeDe(g.productoId)
        if (!coste.isPositive()) return Cents.ZERO
        suma += g.cantidad.value * coste.value
    }
    return Cents(Math.floorDiv(2 * suma + salen.value, 2 * salen.value).coerceAtLeast(1))
}

/**
 * Lo gastado en un lote del que salió [antes], llevado a uno del que salen [ahora]: regla de tres a la milésima, o a la
 * unidad entera en lo que no admite decimales, con la mitad hacia arriba. Nada se queda en cero: seguiría en la lista
 * sin poder apuntarse. Sin [antes] no hay proporción y la lista vuelve igual.
 */
fun ajustar(gastos: List<Gasto>, antes: Milesimas, ahora: Milesimas, unidadDe: (String) -> UnidadStock): List<Gasto> {
    if (antes.value <= 0) return gastos
    return gastos.map { g ->
        val paso = if (unidadDe(g.productoId).admiteDecimales) 1L else 1_000L
        val divisor = antes.value * paso
        val pasos = Math.floorDiv(2 * g.cantidad.value * ahora.value + divisor, 2 * divisor)
        g.copy(cantidad = Milesimas(pasos.coerceAtLeast(1) * paso))
    }
}

/** Lo que puede estar mal en un lote. */
enum class ErrorElaboracion(val mensaje: String) {
    SIN_GASTOS("Añade lo que lleva."),
    CANTIDAD("Escribe cuánto ha salido."),
    REPETIDO("Ese producto ya está."),
    A_SI_MISMO("Un producto no puede llevarse a sí mismo."),
}

/** Valida un lote de [elaboradoId]; cada error sale una sola vez. */
fun erroresElaboracion(elaboradoId: String, salen: Milesimas, gastos: List<Gasto>): List<ErrorElaboracion> = buildList {
    if (salen.value <= 0 || gastos.any { it.cantidad.value <= 0 }) add(ErrorElaboracion.CANTIDAD)
    if (gastos.isEmpty()) add(ErrorElaboracion.SIN_GASTOS)
    if (gastos.any { it.productoId == elaboradoId }) add(ErrorElaboracion.A_SI_MISMO)
    if (gastos.distinctBy { it.productoId }.size < gastos.size) add(ErrorElaboracion.REPETIDO)
}
