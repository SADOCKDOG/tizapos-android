package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.Tramo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val FECHA_PAPEL = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val FECHA_HORA_PAPEL = DateTimeFormatter.ofPattern("dd/MM HH:mm")
private val HORA_PAPEL = DateTimeFormatter.ofPattern("HH:mm")
private val GRANDE_PAPEL = Estilo(negrita = true, dobleAlto = true, dobleAncho = true, centrado = true)
private val SUBRAYADO = Estilo(negrita = true)

/**
 * El resumen de fichajes a papel (spec §6): por empleado y jornada, los tramos con su
 * entrada y su salida, el total del día y del periodo, y las marcas «sin salida»,
 * «en curso», «corregido», «añadido» y «anulado». No calcula nada nuevo: maqueta lo que
 * recibe, sin los sustituidos.
 */
fun maquetaFichajes(
    tramos: List<Tramo>,
    desde: LocalDate,
    hasta: LocalDate,
    nombre: (String) -> String,
    nombrePeriodo: String,
    zona: ZoneId,
    columnas: Int,
    hoy: LocalDate,
): Documento {
    val b = mutableListOf<Bloque>()
    fun linea(texto: String) { b += Bloque.Texto(texto) }
    fun par(izq: String, der: String) = linea(fila(izq, der, columnas))
    fun hora(ts: Long) = FECHA_HORA_PAPEL.format(Instant.ofEpochMilli(ts).atZone(zona))
    fun horaDelDia(ts: Long) = HORA_PAPEL.format(Instant.ofEpochMilli(ts).atZone(zona))

    b += Bloque.Texto("FICHAJES", GRANDE_PAPEL)
    b += Bloque.Salto
    par("Periodo", nombrePeriodo)
    par("Desde", FECHA_PAPEL.format(desde))
    par("Hasta", FECHA_PAPEL.format(hasta))

    if (tramos.isEmpty()) {
        b += Bloque.Raya
        linea("Sin fichajes")
        b += Bloque.Raya
        b += Bloque.Salto
        b += Bloque.Corte
        return Documento(b)
    }

    var totalPeriodo = 0L
    for ((empleadoId, deEmpleado) in tramos.groupBy { it.empleadoId }.entries.sortedBy { nombre(it.key) }) {
        b += Bloque.Raya
        b += Bloque.Texto(nombre(empleadoId), SUBRAYADO)
        var totalEmpleado = 0L
        for ((jornada, deJornada) in deEmpleado.groupBy { it.jornada }.entries.sortedBy { it.key }) {
            linea(FECHA_PAPEL.format(jornada))
            var totalDia = 0L
            for (t in deJornada.sortedWith(compareBy<Tramo> { it.entrada }.thenBy { it.id })) {
                val entrada = horaDelDia(t.entrada)
                val salida = when {
                    t.salida == null && t.jornada < hoy -> "Sin salida"
                    t.salida == null -> "En curso"
                    else -> horaDelDia(t.salida)
                }
                val minutos = if (t.salida == null) "" else t.minutos().toString() + " min"
                val marcas = buildList {
                    if (t.origen == OrigenTramo.ANADIDO) add("Añadido")
                    if (t.sustituyeA != null) add("Corregido")
                    if (t.estado == EstadoTramo.ANULADO) add("Anulado")
                }
                val marca = if (marcas.isEmpty()) "" else " (${marcas.joinToString("/")})"
                par("  $entrada–$salida$marca", minutos)
                if (t.estado == EstadoTramo.VIGENTE) totalDia += t.minutos()
            }
            par("  Total día", "$totalDia min")
            totalEmpleado += totalDia
        }
        par("Total $nombrePeriodo", "$totalEmpleado min")
        totalPeriodo += totalEmpleado
    }
    par("Total periodo", "$totalPeriodo min")
    b += Bloque.Raya
    b += Bloque.Salto
    b += Bloque.Corte
    return Documento(b)
}

/** Los tramos vigentes o anulados de un periodo, sin los sustituidos: lo que maqueta y lo que cuenta el CSV. */
fun sinSustituidos(tramos: List<Tramo>): List<Tramo> = tramos.filter { !it.sustituido }
