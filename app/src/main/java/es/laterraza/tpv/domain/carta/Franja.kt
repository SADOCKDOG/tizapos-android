package es.laterraza.tpv.domain.carta

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

const val MINUTOS_DIA = 1440
const val MINUTOS_SEMANA = 7 * MINUTOS_DIA

/**
 * Una franja de servicio del calendario (especificación, §3.1). Parte de la
 * carta entera: [noDisponibles] es lo único que el encargado quita.
 *
 * Si [finMin] no es mayor que [inicioMin], la franja cruza la medianoche y esa
 * parte pertenece al día de inicio; con los dos iguales dura 24 horas.
 * Fuera de servicio no tiene días ni horas: cubre lo que no cubre ninguna otra.
 */
data class Franja(
    val id: String,
    val nombre: String,
    val dias: Set<DayOfWeek>,
    val inicioMin: Int,
    val finMin: Int,
    val conCocina: Boolean,
    val fueraDeServicio: Boolean = false,
    val noDisponibles: Set<String> = emptySet(),
    val orden: Int = 0,
) {
    val duracionMin: Int
        get() = if (finMin > inicioMin) finMin - inicioMin else finMin + MINUTOS_DIA - inicioMin

    /** Tramos `[desde, hasta)` en minutos de la semana (el lunes a las 0:00 es el 0); pueden pasar del domingo. */
    fun tramos(): List<IntRange> =
        if (fueraDeServicio) emptyList()
        else dias.sorted().map { d ->
            val desde = (d.value - 1) * MINUTOS_DIA + inicioMin
            desde until desde + duracionMin
        }

    fun cubre(minutoSemana: Int): Boolean =
        tramos().any { minutoSemana in it || minutoSemana + MINUTOS_SEMANA in it }

    /** Lunes en el bit 0, domingo en el 6. */
    fun mascara(): Int = dias.fold(0) { m, d -> m or (1 shl (d.value - 1)) }

    /** La cabecera de la carta del camarero. */
    fun cabecera(): String {
        val sinCocina = if (conCocina) "" else " · sin cocina"
        return when {
            fueraDeServicio -> "$nombre · sin cocina"
            duracionMin == MINUTOS_DIA -> nombre + sinCocina
            else -> "$nombre · hasta las ${horaMinuto(finMin)}$sinCocina"
        }
    }

    companion object {
        val TODOS_LOS_DIAS: Set<DayOfWeek> = DayOfWeek.entries.toSet()

        fun diasDe(mascara: Int): Set<DayOfWeek> =
            DayOfWeek.entries.filter { mascara and (1 shl (it.value - 1)) != 0 }.toSet()

        val FUERA_DE_SERVICIO = Franja(
            "franja-fuera", "Fuera de servicio", emptySet(), 0, 0,
            conCocina = false, fueraDeServicio = true, orden = 99,
        )
    }
}

/** El calendario del encargado: sus franjas más Fuera de servicio. */
data class Calendario(val franjas: List<Franja>) {

    val fueraDeServicio: Franja
        get() = franjas.firstOrNull { it.fueraDeServicio } ?: Franja.FUERA_DE_SERVICIO

    val normales: List<Franja>
        get() = franjas.filter { !it.fueraDeServicio }.sortedBy { it.orden }

    fun franja(id: String): Franja? = franjas.firstOrNull { it.id == id }

    fun enCurso(t: Long, zona: ZoneId): Franja {
        val m = minutoDeLaSemana(t, zona)
        return normales.firstOrNull { it.cubre(m) } ?: fueraDeServicio
    }

    /** Un texto por cada franja con la que [nueva] se pisa; vacío si no choca con ninguna. */
    fun choques(nueva: Franja): List<String> {
        if (nueva.fueraDeServicio) return emptyList()
        return normales.filter { it.id != nueva.id }.mapNotNull { otra ->
            primerSolape(nueva, otra)?.let { (desde, hasta) ->
                "${nueva.nombre} choca con ${otra.nombre} el ${nombreDia(desde)} de ${horaMinuto(desde)} a ${horaMinuto(hasta)}"
            }
        }
    }
}

fun minutoDeLaSemana(t: Long, zona: ZoneId): Int {
    val l = Instant.ofEpochMilli(t).atZone(zona)
    return (l.dayOfWeek.value - 1) * MINUTOS_DIA + l.hour * 60 + l.minute
}

/** «H:mm»; 1440 es «0:00». */
fun horaMinuto(min: Int): String {
    val m = ((min % MINUTOS_DIA) + MINUTOS_DIA) % MINUTOS_DIA
    return "${m / 60}:${(m % 60).toString().padStart(2, '0')}"
}

fun erroresFranja(f: Franja): List<ErrorCampo> = buildList {
    if (f.nombre.isBlank()) add(ErrorCampo("nombre", "Falta el nombre"))
    if (f.fueraDeServicio) return@buildList
    if (f.dias.isEmpty()) add(ErrorCampo("dias", "Elige al menos un día"))
    if (f.inicioMin !in 0 until MINUTOS_DIA || f.finMin !in 0 until MINUTOS_DIA) add(ErrorCampo("horas", "Hora no válida"))
}

private val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

private fun nombreDia(minutoSemana: Int): String = DIAS[(minutoSemana / MINUTOS_DIA) % 7]

private fun primerSolape(x: Franja, y: Franja): Pair<Int, Int>? {
    val ys = y.tramos().flatMap { listOf(it, it.desplazado(MINUTOS_SEMANA), it.desplazado(-MINUTOS_SEMANA)) }
    return x.tramos()
        .flatMap { a ->
            ys.mapNotNull { b ->
                val desde = maxOf(a.first, b.first)
                val hasta = minOf(a.last, b.last) + 1
                if (desde < hasta) desde to hasta else null
            }
        }
        .minByOrNull { it.first }
}

private fun IntRange.desplazado(d: Int): IntRange = (first + d)..(last + d)
