package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.caja.Cierre
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.caja.Movimiento
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.caja.TipoMovimiento
import es.laterraza.tpv.domain.caja.numeroZ
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.money.Cents
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM HH:mm")
private val HORA = DateTimeFormatter.ofPattern("HH:mm")
private val GRANDE = Estilo(negrita = true, dobleAlto = true, dobleAncho = true, centrado = true)
private val TITULO = Estilo(negrita = true)

/**
 * El informe X ([cierre] nulo) o el Z de un turno cerrado (spec §4.3 y §5.3). Se maqueta solo a partir de
 * [r] y [cierre], sin recalcular nada: el Z reimpreso sale igual que el original, salvo «COPIA» si [copia].
 * [quien] da el nombre que se imprime de un empleado a partir de su id: el de quien abre y cierra y los del bloque
 * «Por camarero».
 */
fun maquetaResumen(
    r: ResumenCaja,
    cierre: Cierre?,
    emisor: Emisor?,
    zona: ZoneId,
    columnas: Int,
    copia: Boolean = false,
    quien: (String) -> String = { it },
): Documento {
    val b = mutableListOf<Bloque>()
    fun linea(texto: String) { b += Bloque.Texto(texto) }
    fun par(izq: String, der: String) = linea(filaAjustada(izq, der, columnas))
    fun seccion(titulo: String) { b += Bloque.Raya; b += Bloque.Texto(titulo, TITULO) }
    fun hora(ts: Long) = FECHA_HORA.format(Instant.ofEpochMilli(ts).atZone(zona))
    fun horaDelDia(ts: Long) = HORA.format(Instant.ofEpochMilli(ts).atZone(zona))

    if (copia) {
        b += Bloque.Texto("COPIA", GRANDE)
        b += Bloque.Salto
    }
    cabecera(b, emisor, columnas)
    b += Bloque.Texto(if (cierre != null) "CIERRE ${numeroZ(cierre.numeroZ)}" else "INFORME X", GRANDE)
    b += Bloque.Salto
    par("Jornada", FECHA.format(r.jornada))
    par("Apertura", "${hora(r.abiertoTs)} ${quien(r.abiertoPor)}")
    if (cierre != null) par("Cierre", "${hora(cierre.ts)} ${quien(cierre.porId)}") else par("Hasta", hora(r.hastaTs))

    seccion("Ventas")
    par("TOTAL", r.total.format())
    par("Tickets", r.numeroTickets.toString())
    par("Primero", r.primerTicket ?: "-")
    par("Último", r.ultimoTicket ?: "-")
    linea(tresColumnas("IVA", "Base", "Cuota", columnas))
    r.iva.forEach { (tipo, base, cuota) -> linea(tresColumnas("$tipo %", base.format(), cuota.format(), columnas)) }

    lineasPorGrupo("Por forma de pago", r.porPago, ::seccion, ::par, ::linea)
    // Los cobros con tarjeta manual que siguen sin número, para cuadrar con el datáfono. Sin ninguno no hay línea, y
    // así los Z guardados antes se reimprimen igual que entonces.
    if (r.sinNumeroOperacion > 0) linea("Sin nº de operación: ${r.sinNumeroOperacion}")
    lineasPorGrupo("Por familia", r.porFamilia, ::seccion, ::par, ::linea)
    lineasPorGrupo("Por zona", r.porZona, ::seccion, ::par, ::linea)
    // Los Z guardados antes de la entrega 2 no traen este bloque y se reimprimen igual que entonces; un turno sin
    // ventas tampoco lo lleva («Por zona» ya dice que no hay).
    if (r.porCamarero.isNotEmpty()) {
        lineasPorGrupo("Por camarero", r.porCamarero.map { it.copy(nombre = quien(it.nombre)) }, ::seccion, ::par, ::linea)
    }
    // Cobros de deudas de fiado, fuera de «Ventas»: número e importe por forma de pago. Sin cobros no hay bloque, y
    // así los Z guardados antes se reimprimen igual que entonces.
    if (r.cobrosFiado.isNotEmpty()) {
        lineasPorGrupo("Cobros de fiado", r.cobrosFiado, ::seccion, ::par, ::linea)
    }

    // Lo que deben todos los clientes en este momento, no solo lo fiado en el turno. Los Z guardados antes no lo traen y se
    // reimprimen igual que entonces.
    r.fiado?.let { f ->
        seccion("Fiado pendiente")
        par("Total pendiente", f.pendiente.format())
        par("Clientes con deuda", f.clientesConDeuda.toString())
        if (f.porRevisar > 0) par("Saldo por revisar", f.porRevisar.toString())
    }

    seccion("Invitaciones")
    par(unidades(r.invitaciones.first), r.invitaciones.second.format())
    seccion("Anulaciones")
    par(unidades(r.anulaciones.first), r.anulaciones.second.format())

    seccion("Cajón sin cobro")
    if (r.aperturasCajon.isEmpty()) linea("Ninguna")
    r.aperturasCajon.forEach { (ts, motivo) -> partirSangrado("${horaDelDia(ts)} $motivo".trim(), columnas, 6).forEach(::linea) }

    seccion("Entradas y salidas")
    if (r.movimientos.isEmpty()) linea("Ninguna")
    r.movimientos.forEach { m -> movimiento(m, ::horaDelDia, ::par, ::linea, columnas) }
    par("Entradas", r.arqueo.entradas.format())
    par("Salidas", r.arqueo.salidas.format())

    if (cierre != null) {
        seccion("Arqueo")
        par("Fondo", r.arqueo.fondo.format())
        par("Esperado", cierre.esperado.format())
        par("Contado", cierre.recuento.total.format())
        when {
            cierre.descuadre.value > 0 -> par("Sobran", cierre.descuadre.format())
            cierre.descuadre.value < 0 -> par("Faltan", Cents(abs(cierre.descuadre.value)).format())
            else -> par("Descuadre", Cents.ZERO.format())
        }
        cierre.motivo?.let { partirSangrado("Motivo: ${it.texto}", columnas, 2).forEach(::linea) }
        cierre.nota?.let { partirSangrado("Nota: $it", columnas, 2).forEach(::linea) }
    }

    b += Bloque.Raya
    b += Bloque.Salto
    b += Bloque.Corte
    return Documento(b)
}

private fun unidades(n: Int) = if (n == 1) "1 unidad" else "$n unidades"

private fun lineasPorGrupo(
    titulo: String,
    grupo: List<LineaResumen>,
    seccion: (String) -> Unit,
    par: (String, String) -> Unit,
    linea: (String) -> Unit,
) {
    seccion(titulo)
    if (grupo.isEmpty()) linea("Sin ventas")
    grupo.forEach { par(it.nombre, "${it.tickets}  ${it.importe.format()}") }
}

private fun movimiento(
    m: Movimiento,
    hora: (Long) -> String,
    par: (String, String) -> Unit,
    linea: (String) -> Unit,
    columnas: Int,
) {
    val signo = if (m.motivo.tipo == TipoMovimiento.ENTRADA) "+" else "-"
    par("${hora(m.ts)} ${m.motivo.texto}", signo + m.importe.format())
    m.nota?.let { n -> partirSangrado("Nota: $n", columnas - 4, 2).forEach { linea("    $it") } }
}

/**
 * Texto a la izquierda e importe a la derecha, como [fila], pero si el importe no deja sitio al texto
 * se corta él también: la línea nunca pasa de [ancho].
 */
private fun filaAjustada(izq: String, der: String, ancho: Int): String {
    val derCortada = cortar(der, ancho - 1 - minOf(izq.length, ancho / 2))
    return fila(izq, derCortada, ancho)
}

/** Tipo, base y cuota: el tipo a la izquierda y los importes alineados a la derecha; nunca más de [columnas]. */
private fun tresColumnas(a: String, b: String, c: String, columnas: Int): String {
    val izq = 6
    val colB = (columnas - izq) / 2
    val colC = columnas - izq - colB
    return cortar(a, izq).padEnd(izq) + cortar(b, colB).padStart(colB) + cortar(c, colC).padStart(colC)
}
