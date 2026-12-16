package es.laterraza.tpv.domain.copias

import es.laterraza.tpv.domain.caja.numeroZ
import es.laterraza.tpv.domain.impresion.numeroJustificante
import es.laterraza.tpv.domain.venta.Venta
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Mínimo de caracteres de la contraseña de las copias. */
const val MINIMO_CONTRASENA = 8

/** Días naturales sin copia a partir de los cuales se avisa (se avisa con más de estos). */
const val DIAS_AVISO = 7

/** Extensión del fichero de la copia, sin el punto. */
const val EXTENSION_COPIA = "ltcopia"

/** Versión del formato del fichero de la copia (cabecera en claro + base cifrada). */
const val FORMATO_COPIA = 1

/** Zona horaria en la que se cuentan los días y se nombran las copias. */
val ZONA_COPIAS: ZoneId = ZoneId.of("Europe/Madrid")

private const val PREFIJO_CABECERA = "LTCOPIA;"
private const val MAXIMO_CABECERA = 64
private val FORMATO_NOMBRE: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT)

/** Nombre propuesto para la copia hecha en el instante [ts] (milisegundos), con la hora de [zona]. */
fun nombreCopia(ts: Long, zona: ZoneId = ZONA_COPIAS): String =
    "laterraza-copia-" + FORMATO_NOMBRE.format(Instant.ofEpochMilli(ts).atZone(zona)) + "." + EXTENSION_COPIA

/**
 * Días naturales de [zona] entre la fecha de la última copia y la de [ahora]; `null` si no hay copia.
 * Se comparan fechas, no horas: una copia de las 23:59 de ayer y ahora las 00:01 son 1 día,
 * y el día del cambio de hora no cuenta como 23 ni 25 horas.
 */
fun diasSinCopia(ultimaTs: Long?, ahora: Long, zona: ZoneId = ZONA_COPIAS): Int? {
    if (ultimaTs == null) return null
    val ultima = Instant.ofEpochMilli(ultimaTs).atZone(zona).toLocalDate()
    val hoy = Instant.ofEpochMilli(ahora).atZone(zona).toLocalDate()
    return ChronoUnit.DAYS.between(ultima, hoy).toInt().coerceAtLeast(0)
}

/** Hay que avisar si nunca se hizo copia o han pasado más de [DIAS_AVISO] días. */
fun necesitaAviso(dias: Int?): Boolean = dias == null || dias > DIAS_AVISO

/** Por qué no vale la contraseña de las copias. */
enum class ErrorContrasena { CORTA, NO_COINCIDEN }

/**
 * Valida la contraseña escrita dos veces. No se recorta (los espacios cuentan) y se cuentan
 * caracteres, no bytes. Devuelve `null` si vale.
 */
fun validarContrasena(una: String, otra: String): ErrorContrasena? = when {
    una.codePointCount(0, una.length) < MINIMO_CONTRASENA -> ErrorContrasena.CORTA
    una != otra -> ErrorContrasena.NO_COINCIDEN
    else -> null
}

/** Cabecera en claro del fichero de la copia: versión del formato y del esquema de la base. */
data class CabeceraCopia(val formato: Int, val esquema: Int)

/** Los bytes ASCII de la cabecera: `LTCOPIA;formato=1;esquema=<N>` y un salto de línea. */
fun cabeceraCopia(esquema: Int): ByteArray =
    "${PREFIJO_CABECERA}formato=$FORMATO_COPIA;esquema=$esquema\n".toByteArray(Charsets.US_ASCII)

/**
 * Lee la cabecera del principio de [bytes]; `null` si no empieza por `LTCOPIA;`, si falta el
 * salto de línea o si falta o no es numérico algún campo.
 */
fun leerCabecera(bytes: ByteArray): CabeceraCopia? {
    val tope = minOf(bytes.size, MAXIMO_CABECERA)
    val fin = (0 until tope).firstOrNull { bytes[it] == '\n'.code.toByte() } ?: return null
    val linea = String(bytes, 0, fin, Charsets.US_ASCII)
    if (!linea.startsWith(PREFIJO_CABECERA)) return null
    val campos = linea.removePrefix(PREFIJO_CABECERA).split(';').mapNotNull {
        val partes = it.split('=', limit = 2)
        if (partes.size == 2) partes[0] to partes[1] else null
    }.toMap()
    val formato = campos["formato"]?.toIntOrNull() ?: return null
    val esquema = campos["esquema"]?.toIntOrNull() ?: return null
    return CabeceraCopia(formato, esquema)
}

/** Por qué no vale la cabecera de un fichero elegido para importar. */
enum class ProblemaCabecera { NO_ES_COPIA, MAS_NUEVA }

/**
 * Comprueba la cabecera leída contra el esquema de la app. Vale el formato [FORMATO_COPIA] y un
 * esquema entre 1 y [esquemaApp]; uno anterior se migra al importar. Devuelve `null` si vale.
 */
fun comprobarCabecera(cabecera: CabeceraCopia?, esquemaApp: Int): ProblemaCabecera? = when {
    cabecera == null || cabecera.formato != FORMATO_COPIA || cabecera.esquema < 1 -> ProblemaCabecera.NO_ES_COPIA
    cabecera.esquema > esquemaApp -> ProblemaCabecera.MAS_NUEVA
    else -> null
}

/** Últimos números usados de ticket, Z y justificante; 0 significa que no hay ninguno. */
data class Numeracion(val ultimoTicket: Long, val ultimoZ: Int, val ultimoJustificante: Long, val ultimoF: Long = 0)

/** Los números que lleva la [Numeracion]. */
enum class CampoNumeracion { TICKET, FACTURA_COMPLETA, Z, JUSTIFICANTE }

/** Campos en los que el número [escrita] es menor que el de la [copia]. */
fun camposMenores(copia: Numeracion, escrita: Numeracion): Set<CampoNumeracion> = buildSet {
    if (escrita.ultimoTicket < copia.ultimoTicket) add(CampoNumeracion.TICKET)
    if (escrita.ultimoF < copia.ultimoF) add(CampoNumeracion.FACTURA_COMPLETA)
    if (escrita.ultimoZ < copia.ultimoZ) add(CampoNumeracion.Z)
    if (escrita.ultimoJustificante < copia.ultimoJustificante) add(CampoNumeracion.JUSTIFICANTE)
}

/**
 * Rangos de números usados después de la copia y antes de lo escrito, en orden ticket, Z y
 * justificante, por ejemplo `T-000101 a T-000180`. Vacía si no hay hueco.
 */
fun numerosPerdidos(copia: Numeracion, escrita: Numeracion): List<String> = buildList {
    if (escrita.ultimoTicket > copia.ultimoTicket) {
        add(
            Venta.numeroDeTicket("T", copia.ultimoTicket + 1) + " a " +
                Venta.numeroDeTicket("T", escrita.ultimoTicket),
        )
    }
    if (escrita.ultimoF > copia.ultimoF) {
        add(
            Venta.numeroDeTicket("F", copia.ultimoF + 1) + " a " +
                Venta.numeroDeTicket("F", escrita.ultimoF),
        )
    }
    if (escrita.ultimoZ > copia.ultimoZ) {
        add(numeroZ(copia.ultimoZ + 1) + " a " + numeroZ(escrita.ultimoZ))
    }
    if (escrita.ultimoJustificante > copia.ultimoJustificante) {
        add(
            numeroJustificante(copia.ultimoJustificante + 1) + " a " +
                numeroJustificante(escrita.ultimoJustificante),
        )
    }
}
