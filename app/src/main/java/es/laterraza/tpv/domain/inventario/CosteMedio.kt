package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents

/** Existencias de un producto y su coste medio de compra, en céntimos por unidad; [medio] es null si no se sabe. */
data class EstadoCoste(val existencias: Milesimas, val medio: Cents?) {
    companion object {
        /** El de un producto sin movimientos. */
        val VACIO = EstadoCoste(Milesimas.CERO, null)
    }
}

/**
 * El estado después de [m]. Solo una entrada con existencias promedia, y solo ahí un coste 0 cuenta como tal (un
 * regalo baja la media); en lo demás, 0 es «no se sabe»: si no, lo contado antes de poner costes la hundiría.
 *
 * Una salida deja como media el coste que guardó. Las mermas y los recuentos a la baja anteriores al coste medio
 * guardaron el de la última compra, y en ese se queda la media: el libro no se rellena hacia atrás.
 */
fun EstadoCoste.tras(m: MovimientoStock): EstadoCoste {
    val coste = m.costeUnitario?.takeIf { it.isPositive() }
    val hay = existencias.value > 0
    val nuevo = when {
        m.tipo == TipoMovimientoStock.COSTE -> coste
        m.cantidad.value < 0 -> coste ?: medio
        m.tipo == TipoMovimientoStock.ENTRADA && hay && medio != null ->
            m.costeUnitario?.let { promedio(existencias, medio, m.cantidad, it) } ?: medio
        m.tipo == TipoMovimientoStock.ENTRADA -> coste
        hay -> medio
        else -> coste
    }
    return EstadoCoste(existencias + m.cantidad, nuevo)
}

/** Media de dos cantidades a su coste, al céntimo y con la mitad hacia arriba, con enteros. */
private fun promedio(q: Milesimas, medio: Cents, n: Milesimas, coste: Cents): Cents {
    val importe = q.value * medio.value + n.value * coste.value
    val total = q.value + n.value
    return Cents(Math.floorDiv(2 * importe + total, 2 * total))
}

/** Recorre [movimientos], del más antiguo al más reciente, desde [partida]. */
fun estadoCoste(partida: EstadoCoste, movimientos: List<MovimientoStock>): EstadoCoste =
    movimientos.fold(partida) { estado, m -> estado.tras(m) }

/** Lo que cuesta ahora una unidad: la media si hay existencias y se sabe; si no, lo que costó la última compra. */
fun costeActual(estado: EstadoCoste, ultimaCompra: Cents): Cents =
    estado.medio?.takeIf { estado.existencias.value > 0 } ?: ultimaCompra
