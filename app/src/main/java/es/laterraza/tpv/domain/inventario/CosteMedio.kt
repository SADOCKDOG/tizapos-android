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
 * El estado después de un movimiento. Solo promedian, con existencias, una entrada y un lote elaborado con coste, y solo
 * en la entrada un coste 0 cuenta como tal (un regalo baja la media); en lo demás, 0 es «no se sabe»: si no, lo contado
 * antes de poner costes la hundiría.
 *
 * Una salida deja como media el coste que guardó. Las mermas y los recuentos a la baja anteriores al coste medio
 * guardaron el de la última compra, y en ese se queda la media: el libro no se rellena hacia atrás.
 */
fun EstadoCoste.tras(tipo: TipoMovimientoStock, cantidad: Milesimas, costeUnitario: Cents?): EstadoCoste {
    val coste = costeUnitario?.takeIf { it.isPositive() }
    val hay = existencias.value > 0
    val compra = tipo == TipoMovimientoStock.ENTRADA || (tipo == TipoMovimientoStock.PRODUCCION && coste != null)
    val nuevo = when {
        tipo == TipoMovimientoStock.COSTE -> coste
        cantidad.value < 0 -> coste ?: medio
        compra && hay && medio != null ->
            costeUnitario?.let { promedio(existencias, medio, cantidad, it) } ?: medio
        compra -> coste
        hay -> medio
        else -> coste
    }
    return EstadoCoste(existencias + cantidad, nuevo)
}

/** Lo mismo con un movimiento entero: ver [estadoCoste]. */
fun EstadoCoste.tras(m: MovimientoStock): EstadoCoste = tras(m.tipo, m.cantidad, m.costeUnitario)

/** Media de dos cantidades a su coste, al céntimo y con la mitad hacia arriba, con enteros. */
private fun promedio(q: Milesimas, medio: Cents, n: Milesimas, coste: Cents): Cents {
    val importe = q.value * medio.value + n.value * coste.value
    val total = q.value + n.value
    return Cents(Math.floorDiv(2 * importe + total, 2 * total))
}

/**
 * Recorre [movimientos], del más antiguo al más reciente, desde [partida]. Fuera de las pruebas, donde es la referencia
 * con la que se compara el repositorio, solo se usa para deshacer un lote: para lo demás se lee menos libro.
 */
fun estadoCoste(partida: EstadoCoste, movimientos: List<MovimientoStock>): EstadoCoste =
    movimientos.fold(partida) { estado, m -> estado.tras(m) }

/**
 * El coste que hay que fijar en lo que hay antes de una entrada: el de la última compra, si se sabe y la media no. Pasa
 * con un coste puesto a mano antes de que se apuntara en el libro (0.6.0) y con un regalo que llegó sin existencias; sin
 * fijarlo, todo tomaría el coste de la entrada. Null si no hay nada que fijar.
 */
fun EstadoCoste.costePorFijar(ultimaCompra: Cents): Cents? =
    ultimaCompra.takeIf { it.isPositive() && medio == null && existencias.value > 0 }

/** El estado después de una entrada, con lo que se fija antes de ella (ver [costePorFijar]). */
fun EstadoCoste.trasEntrada(cantidad: Milesimas, costeUnitario: Cents, ultimaCompra: Cents): EstadoCoste {
    val fijado = costePorFijar(ultimaCompra)?.let { tras(TipoMovimientoStock.COSTE, Milesimas.CERO, it) } ?: this
    return fijado.tras(TipoMovimientoStock.ENTRADA, cantidad, costeUnitario)
}

/** El coste de la última compra tras una entrada a [costeEntrada]: a 0 € es un regalo, no una compra, y no lo cambia. */
fun ultimaCompraTras(costeEntrada: Cents, anterior: Cents): Cents = if (costeEntrada.isPositive()) costeEntrada else anterior

/** Lo que cuesta ahora una unidad: la media si hay existencias y se sabe; si no, lo que costó la última compra. */
fun costeActual(estado: EstadoCoste, ultimaCompra: Cents): Cents =
    estado.medio?.takeIf { estado.existencias.value > 0 } ?: ultimaCompra
