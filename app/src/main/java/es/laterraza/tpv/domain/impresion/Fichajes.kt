package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.Tramo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val FECHA_PAPEL = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val HORA_PAPEL = DateTimeFormatter.ofPattern("HH:mm")
private val GRANDE_PAPEL = Estilo(negrita = true, dobleAlto = true, dobleAncho = true, centrado = true)
private val SUBRAYADO = Estilo(negrita = true)

/** Duraciones del papel, de tramos y de totales: «7 h 30 min», «2 h», «45 min» y «0 min». */
fun textoHorasMinutos(minutos: Long): String {
    val horas = minutos / 60
    val sueltos = minutos % 60
    return when {
        horas == 0L -> "$sueltos min"
        sueltos == 0L -> "$horas h"
        else -> "$horas h ${sueltos.toString().padStart(2, '0')} min"
    }
}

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
    empleadoOTodos: String,
    zona: ZoneId,
    columnas: Int,
    hoy: LocalDate,
): Documento {
    val b = mutableListOf<Bloque>()
    fun linea(texto: String) { b += Bloque.Texto(texto) }
    fun par(izq: String, der: String) = linea(fila(izq, der, columnas))
    fun horaDelDia(ts: Long) = HORA_PAPEL.format(Instant.ofEpochMilli(ts).atZone(zona))

    b += Bloque.Texto("FICHAJES", GRANDE_PAPEL)
    b += Bloque.Salto
    par("Empleado", empleadoOTodos)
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
                val anulado = t.estado == EstadoTramo.ANULADO
                val salida = when {
                    t.salida == null && (anulado || t.jornada < hoy) -> "Sin salida"
                    t.salida == null -> "En curso"
                    else -> horaDelDia(t.salida)
                }
                val minutos = if (t.salida == null) "" else textoHorasMinutos(t.minutos())
                val marcas = buildList {
                    if (t.origen == OrigenTramo.ANADIDO) add("Añadido")
                    // Toda anulación sustituye a una versión anterior: un anulado sale solo como «Anulado».
                    if (t.sustituyeA != null && !anulado) add("Corregido")
                    if (anulado) add("Anulado")
                    if (t.relojSospechoso) add("Reloj dudoso")
                }
                val marca = if (marcas.isEmpty()) "" else " (${marcas.joinToString("/")})"
                par("  $entrada–$salida$marca", minutos)
                if (t.estado == EstadoTramo.VIGENTE) totalDia += t.minutos()
            }
            par("  Total día", textoHorasMinutos(totalDia))
            totalEmpleado += totalDia
        }
        par("Total ${nombre(empleadoId)}", textoHorasMinutos(totalEmpleado))
        totalPeriodo += totalEmpleado
    }
    par("Total periodo", textoHorasMinutos(totalPeriodo))
    b += Bloque.Raya
    b += Bloque.Salto
    b += Bloque.Corte
    return Documento(b)
}

/** Los tramos vigentes o anulados de un periodo, sin los sustituidos: lo que maqueta y lo que cuenta el CSV. */
fun sinSustituidos(tramos: List<Tramo>): List<Tramo> = tramos.filter { !it.sustituido }
