package es.laterraza.tpv.domain.apagado

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Batería de la tablet: [porcentaje] que queda y si está [enchufada] a alguna fuente. */
data class EstadoBateria(val porcentaje: Int, val enchufada: Boolean)

/** Por debajo de este porcentaje la banda pide enchufar la caja ya. */
const val LIMITE_BATERIA_BAJA = 30

/** Tiempo mínimo, en milisegundos, entre la última señal y el encendido para apuntar el apagado. */
const val MINIMO_APAGADO_MS = 300_000L

private val FORMATO_HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val FORMATO_FECHA_HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM HH:mm", Locale.ROOT)

/**
 * Texto de la banda de batería, o `null` si no hay que enseñarla: sin dato de la batería, con la caja
 * cerrada o con la tablet enchufada.
 */
fun avisoBateria(bateria: EstadoBateria?, cajaAbierta: Boolean): String? = when {
    bateria == null || !cajaAbierta || bateria.enchufada -> null
    bateria.porcentaje < LIMITE_BATERIA_BAJA -> "Batería baja: ${bateria.porcentaje} %. Enchufa la caja ya"
    else -> "Caja desenchufada · batería ${bateria.porcentaje} %"
}

/** Última señal de vida de la caja: la hora [ts] (milisegundos) y el número de [arranque] de la tablet. */
data class Senal(val ts: Long, val arranque: Int)

/** Apagado que hay que apuntar: la [ultimaSenal] antes de él y la hora en que la tablet volvió a estar [encendida]. */
data class Apagon(val ultimaSenal: Long, val encendida: Long) {
    /** La hora de la tablet no cuadra: dice haberse encendido antes de la última señal. */
    val horaDudosa: Boolean get() = encendida < ultimaSenal
}

/**
 * El apagado que hay que apuntar al ponerse en marcha, o `null` si no hay nada que apuntar: sin señal
 * [anterior], sin saber el número de arranque, sin reinicio, o con menos de [MINIMO_APAGADO_MS] entre la
 * última señal y el encendido. Un encendido anterior a la última señal se apunta siempre que haya reinicio.
 * Cualquier número de arranque distinto cuenta como reinicio, también uno menor.
 */
fun apagonDesde(anterior: Senal?, arranqueActual: Int?, encendida: Long): Apagon? {
    if (anterior == null || arranqueActual == null || arranqueActual == anterior.arranque) return null
    val apagon = Apagon(anterior.ts, encendida)
    return apagon.takeIf { it.horaDudosa || encendida - anterior.ts >= MINIMO_APAGADO_MS }
}

/** Lo que se apunta en el Registro, con las horas de [zona]. Las fechas solo salen si son días distintos. */
fun textoApagon(apagon: Apagon, zona: ZoneId): String {
    if (apagon.horaDudosa) return "Caja apagada (la hora de la tablet no cuadra)"
    val senal = Instant.ofEpochMilli(apagon.ultimaSenal).atZone(zona)
    val encendida = Instant.ofEpochMilli(apagon.encendida).atZone(zona)
    val formato = if (senal.toLocalDate() == encendida.toLocalDate()) FORMATO_HORA else FORMATO_FECHA_HORA
    return "Caja apagada. Última señal ${formato.format(senal)} · encendida ${formato.format(encendida)}"
}
