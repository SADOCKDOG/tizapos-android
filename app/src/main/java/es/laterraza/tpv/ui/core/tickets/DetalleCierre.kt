package es.laterraza.tpv.ui.core.tickets

import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.caja.TipoMovimiento
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.domain.caja.numeroZ
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.caja.textoDescuadre
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Una línea del resumen de un Z: sin [valor] es el título de un apartado. */
data class LineaDetalle(val etiqueta: String, val valor: String = "")

/** El resumen guardado de un cierre, listo para enseñar. */
data class DetalleCierre(val turnoId: String, val titulo: String, val lineas: List<LineaDetalle>)

private val FORMATO_DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm")

fun textoJornada(dia: LocalDate): String = dia.format(FORMATO_DIA)

/** «Sobran 2,00 €», «Faltan 2,00 €» o «Cuadra», para la lista. */
fun descuadreDe(c: Cents): String = textoDescuadre(c)

private fun lineaDe(l: LineaResumen) = LineaDetalle(l.nombre, "${l.importe.format()} (${l.tickets})")

/**
 * El Z tal como se guardó al cerrar, leído de su resumen: nada se recalcula. El turno cerrado
 * aporta lo que el resumen no trae: la hora de cierre, lo contado, el descuadre y su motivo.
 */
fun detalleDeCierre(turno: Turno, r: ResumenCaja, zona: ZoneId): DetalleCierre {
    val cierre = requireNotNull(turno.cerrado) { "El turno no está cerrado" }
    fun hora(ts: Long) = Instant.ofEpochMilli(ts).atZone(zona).format(FORMATO_HORA)
    val l = mutableListOf<LineaDetalle>()
    l += LineaDetalle("Jornada", textoJornada(r.jornada))
    l += LineaDetalle("Abierta", hora(r.abiertoTs))
    l += LineaDetalle("Cerrada", hora(cierre.ts))
    l += LineaDetalle("Tickets", r.numeroTickets.toString() + if (r.primerTicket != null) " (${r.primerTicket} a ${r.ultimoTicket})" else "")
    l += LineaDetalle("Total", r.total.format())
    if (r.iva.isNotEmpty()) {
        l += LineaDetalle("IVA")
        r.iva.forEach { (tipo, base, cuota) -> l += LineaDetalle("$tipo %", "base ${base.format()} · cuota ${cuota.format()}") }
    }
    listOf(
        "Por forma de pago" to r.porPago, "Por familia" to r.porFamilia, "Por zona" to r.porZona, "Cobros de fiado" to r.cobrosFiado,
    ).forEach { (titulo, filas) ->
        if (filas.isNotEmpty()) {
            l += LineaDetalle(titulo)
            filas.forEach { l += lineaDe(it) }
        }
    }
    r.fiado?.let {
        l += LineaDetalle("Fiado pendiente")
        l += LineaDetalle("Total pendiente", it.pendiente.format())
        l += LineaDetalle("Clientes con deuda", it.clientesConDeuda.toString())
        // Los saldos que no cuadran no suman: sin esta línea parecería que no se debe nada.
        if (it.porRevisar > 0) l += LineaDetalle("Saldos por revisar (no suman)", it.porRevisar.toString())
    }
    l += LineaDetalle("Invitaciones", "${r.invitaciones.first} · ${r.invitaciones.second.format()}")
    l += LineaDetalle("Anulaciones", "${r.anulaciones.first} · ${r.anulaciones.second.format()}")
    if (r.aperturasCajon.isNotEmpty()) {
        l += LineaDetalle("Cajón abierto sin cobro")
        r.aperturasCajon.forEach { (ts, motivo) -> l += LineaDetalle(hora(ts), motivo) }
    }
    if (r.movimientos.isNotEmpty()) {
        l += LineaDetalle("Entradas y salidas")
        r.movimientos.forEach { m ->
            val signo = if (m.motivo.tipo == TipoMovimiento.ENTRADA) "Entrada" else "Salida"
            l += LineaDetalle("${hora(m.ts)} $signo · ${m.motivo.texto}" + (m.nota?.let { " ($it)" } ?: ""), m.importe.format())
        }
    }
    l += LineaDetalle("Arqueo")
    l += LineaDetalle("Fondo", r.arqueo.fondo.format())
    l += LineaDetalle("Ventas en efectivo", r.arqueo.ventasEfectivo.format())
    if (r.arqueo.efectivoFiado.isPositive()) l += LineaDetalle("Cobros de fiado en efectivo", r.arqueo.efectivoFiado.format())
    l += LineaDetalle("Entradas", r.arqueo.entradas.format())
    l += LineaDetalle("Salidas", r.arqueo.salidas.format())
    l += LineaDetalle("Esperado", cierre.esperado.format())
    l += LineaDetalle("Contado", cierre.recuento.total.format())
    l += LineaDetalle("Descuadre", textoDescuadre(cierre.descuadre))
    cierre.motivo?.let { l += LineaDetalle("Motivo", it.texto + (cierre.nota?.let { n -> " ($n)" } ?: "")) }
    return DetalleCierre(turno.id, numeroZ(cierre.numeroZ), l)
}
