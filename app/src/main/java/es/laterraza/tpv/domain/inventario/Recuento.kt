package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate

/** Estado de un recuento: abierto mientras se cuenta; confirmado o descartado, ya no cambia. */
enum class EstadoRecuento { ABIERTO, CONFIRMADO, DESCARTADO }

/** Recuento del almacén entero. */
data class Recuento(
    val id: String,
    val estado: EstadoRecuento,
    val empezadoTs: Long,
    val empezadoPor: String,
    val cerradoTs: Long?,
    val cerradoPor: String?,
    val jornada: LocalDate,
)

/**
 * Línea de un recuento: lo contado de un producto (`null` = sin contar). Al confirmar se guardan el
 * teórico y el coste de ese momento.
 */
data class LineaRecuento(
    val recuentoId: String,
    val productoId: String,
    val contado: Milesimas?,
    val contadoTs: Long?,
    val teorico: Milesimas? = null,
    val costeUnitario: Cents? = null,
)

/**
 * Diferencia de un producto contado: contado − teórico. `valor` lleva el signo de la diferencia;
 * `cambioDuranteRecuento` avisa de que el libro se movió después de escribir la cantidad.
 */
data class DiferenciaRecuento(
    val productoId: String,
    val contado: Milesimas,
    val teorico: Milesimas,
    val diferencia: Milesimas,
    val valor: Cents,
    val cambioDuranteRecuento: Boolean,
)

/**
 * Diferencias de las líneas contadas (las que tienen `contado`) frente al teórico de cada producto.
 * Un producto sin teórico se toma como 0 y sin coste, valor 0.
 */
fun diferencias(
    lineas: List<LineaRecuento>,
    teoricos: Map<String, Milesimas>,
    costes: Map<String, Cents>,
    ultimoMovimientoTs: Map<String, Long>,
): List<DiferenciaRecuento> = lineas.mapNotNull { l ->
    val contado = l.contado ?: return@mapNotNull null
    val teorico = teoricos[l.productoId] ?: Milesimas.CERO
    val diferencia = contado - teorico
    val absoluto = valorMovimiento(diferencia, costes[l.productoId])
    val ultimo = ultimoMovimientoTs[l.productoId]
    DiferenciaRecuento(
        productoId = l.productoId,
        contado = contado,
        teorico = teorico,
        diferencia = diferencia,
        valor = if (diferencia.value < 0) Cents(-absoluto.value) else absoluto,
        cambioDuranteRecuento = ultimo != null && l.contadoTs != null && ultimo > l.contadoTs,
    )
}
