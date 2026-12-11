package es.laterraza.tpv.domain.fiscal

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.tipoFacturaAeat
import es.laterraza.tpv.domain.venta.Venta
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Zona horaria en la que la AEAT espera las fechas del registro. */
val ZONA_FISCAL: ZoneId = ZoneId.of("Europe/Madrid")

/** Compatibilidad con las altas simplificadas ordinarias históricas. */
const val TIPO_FACTURA_SIMPLIFICADA = "F2"

private val FORMATO_FECHA: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ROOT)
private val FORMATO_FECHA_HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT)

/**
 * Registro de alta de una factura con los ocho valores que entran en la huella, ya formateados
 * (especificación de la huella de la AEAT, versión 0.1.2). Es un ensayo: no se envía a la AEAT.
 */
data class RegistroAlta(
    val idEmisor: String,
    val numSerie: String,
    val fechaExpedicion: String,
    val tipoFactura: String,
    val cuotaTotal: String,
    val importeTotal: String,
    val huellaAnterior: String,
    val fechaHoraGeneracion: String,
)

/** La cadena que se resume: los valores recortados, en el orden de la especificación. */
fun RegistroAlta.cadena(): String =
    "IDEmisorFactura=${idEmisor.trim()}" +
        "&NumSerieFactura=${numSerie.trim()}" +
        "&FechaExpedicionFactura=${fechaExpedicion.trim()}" +
        "&TipoFactura=${tipoFactura.trim()}" +
        "&CuotaTotal=${cuotaTotal.trim()}" +
        "&ImporteTotal=${importeTotal.trim()}" +
        "&Huella=${huellaAnterior.trim()}" +
        "&FechaHoraHusoGenRegistro=${fechaHoraGeneracion.trim()}"

/** SHA-256 de la cadena en UTF-8, en hexadecimal y mayúsculas (64 caracteres). */
fun RegistroAlta.huella(): String =
    MessageDigest.getInstance("SHA-256")
        .digest(cadena().toByteArray(Charsets.UTF_8))
        .joinToString("") { String.format(Locale.ROOT, "%02X", it) }

/** Fecha de la venta en `dd-MM-yyyy`, en la zona fiscal. */
fun fechaExpedicion(ts: Long, zona: ZoneId = ZONA_FISCAL): String =
    FORMATO_FECHA.format(Instant.ofEpochMilli(ts).atZone(zona))

/** Momento de generar el registro en `yyyy-MM-dd'T'HH:mm:ssXXX`, en la zona fiscal. */
fun fechaHoraGeneracion(ts: Long, zona: ZoneId = ZONA_FISCAL): String =
    FORMATO_FECHA_HORA.format(Instant.ofEpochMilli(ts).atZone(zona))

/** Importe con punto decimal y dos decimales (`1.50`, `0.00`). */
fun importeFiscal(c: Cents): String {
    val signo = if (c.value < 0) "-" else ""
    val abs = Math.abs(c.value)
    return String.format(Locale.ROOT, "%s%d.%02d", signo, abs / 100, abs % 100)
}

/**
 * Registro de alta de una venta. El NIF se recorta y, si no hay, queda vacío (la comprobación de la cadena
 * lo señala). [generadoTs] es el momento de generar el registro, no el de la venta.
 */
fun registroAltaDe(venta: Venta, nif: String?, huellaAnterior: String, generadoTs: Long): RegistroAlta =
    RegistroAlta(
        idEmisor = nif?.trim().orEmpty(),
        numSerie = venta.ticket,
        fechaExpedicion = fechaExpedicion(venta.ts),
        tipoFactura = tipoFacturaAeat(venta.datosFactura.tipoDocumento).codigo,
        cuotaTotal = importeFiscal(venta.cuota),
        importeTotal = importeFiscal(venta.total),
        huellaAnterior = huellaAnterior,
        fechaHoraGeneracion = fechaHoraGeneracion(generadoTs),
    )
