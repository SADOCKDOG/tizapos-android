package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.sala.Puesto
import java.time.Instant
import java.time.ZoneId

/** Por qué no se puede pedir un plato, en el orden en que se comprueba (especificación, §3.2). */
enum class MotivoNoDisponible { DADO_DE_BAJA, NO_OFRECIDO_HOY, SIN_COCINA, NO_DISPONIBLE_EN_FRANJA, AGOTADO }

sealed interface Disponibilidad {
    data object Disponible : Disponibilidad
    data class NoDisponible(val motivo: MotivoNoDisponible) : Disponibilidad
}

fun disponibilidad(
    producto: Producto,
    activo: Boolean,
    franja: Franja,
    puestos: Map<String, Puesto>,
    agotados: Set<String>,
    /** Los de fuera de carta que se ofrecen ahora; a los demás no les afecta. */
    ofrecidos: Set<String>,
): Disponibilidad = when {
    !activo -> Disponibilidad.NoDisponible(MotivoNoDisponible.DADO_DE_BAJA)
    producto.fueraDeCarta && producto.id !in ofrecidos -> Disponibilidad.NoDisponible(MotivoNoDisponible.NO_OFRECIDO_HOY)
    !franja.conCocina && puestos[producto.puestoId]?.esCocina == true ->
        Disponibilidad.NoDisponible(MotivoNoDisponible.SIN_COCINA)
    producto.id in franja.noDisponibles -> Disponibilidad.NoDisponible(MotivoNoDisponible.NO_DISPONIBLE_EN_FRANJA)
    producto.id in agotados -> Disponibilidad.NoDisponible(MotivoNoDisponible.AGOTADO)
    else -> Disponibilidad.Disponible
}

/** Un agotado, y lo que se ofrece hoy, vale hasta las 6:00 siguientes a [t] (especificación, §3.3). */
fun finDeAgotado(t: Long, zona: ZoneId): Long {
    val l = Instant.ofEpochMilli(t).atZone(zona)
    val seis = l.toLocalDate().atTime(6, 0).atZone(zona)
    return (if (l.isBefore(seis)) seis else seis.plusDays(1)).toInstant().toEpochMilli()
}

/** Un plato agotado. Nunca se borra: al desmarcarlo se cierra con la hora y quién lo hizo. */
data class Agotado(
    val id: String,
    val productoId: String,
    val desde: Long,
    val hasta: Long,
    val marcadoPor: String,
    val quitadoTs: Long? = null,
    val quitadoPor: String? = null,
) {
    fun vigente(ahora: Long): Boolean = quitadoTs == null && ahora < hasta
}

/** Un plato fuera de carta que se ofrece hoy. Como el agotado, nunca se borra: al retirarlo se cierra. */
data class OfertaDelDia(
    val id: String,
    val productoId: String,
    val desde: Long,
    val hasta: Long,
    val marcadoPor: String,
    val quitadoTs: Long? = null,
    val quitadoPor: String? = null,
) {
    fun vigente(ahora: Long): Boolean = quitadoTs == null && ahora < hasta
}
