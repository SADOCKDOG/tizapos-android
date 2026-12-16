package es.laterraza.tpv.domain.caja

import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.venta.serieDe
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable
data class LineaResumen(
    val nombre: String,
    val tickets: Int,
    @Serializable(with = CentsSerializer::class) val importe: Cents,
)

/**
 * Lo que cuentan el informe X y el Z de un turno (spec §5.3). Es serializable para
 * guardarlo tal cual en el cierre y reimprimirlo sin recalcular.
 */
@Serializable
data class ResumenCaja(
    @Serializable(with = FechaSerializer::class) val jornada: LocalDate,
    val abiertoTs: Long,
    val abiertoPor: String,
    val hastaTs: Long,
    val numeroTickets: Int,
    val primerTicket: String?,
    val ultimoTicket: String?,
    @Serializable(with = CentsSerializer::class) val total: Cents,
    /** Tipo de IVA en %, base y cuota. */
    val iva: List<Triple<Int, @Serializable(with = CentsSerializer::class) Cents, @Serializable(with = CentsSerializer::class) Cents>>,
    val porPago: List<LineaResumen>,
    val porFamilia: List<LineaResumen>,
    val porZona: List<LineaResumen>,
    /** Número de unidades invitadas e importe a precio de carta. */
    val invitaciones: Pair<Int, @Serializable(with = CentsSerializer::class) Cents>,
    /** Número de unidades anuladas e importe. */
    val anulaciones: Pair<Int, @Serializable(with = CentsSerializer::class) Cents>,
    /** Hora y motivo de cada apertura del cajón sin cobro. */
    val aperturasCajon: List<Pair<Long, String>>,
    val movimientos: List<Movimiento>,
    val arqueo: Arqueo,
    /** Datos fiscales vigentes al cerrar, para que el Z reimpreso lleve la misma cabecera. Null en el informe X y en Z antiguos. */
    val emisorId: String? = null,
    /**
     * Ventas según quién abrió la mesa o la cuenta de barra (spec §6). Aquí `nombre` es el id del empleado; el nombre
     * impreso sale de [nombres] (en el Z) o de las fichas (en el X), como el de quien abre y cierra. Vacía en los Z guardados antes de la entrega 2, que se
     * reimprimen sin este bloque.
     */
    val porCamarero: List<LineaResumen> = emptyList(),
    /**
     * El nombre que se imprime de cada empleado del Z (quien abrió, quien cerró y los de [porCamarero]), tal como
     * constaba en su ficha al cerrar: la copia sale igual aunque después cambie la ficha. Null en el informe X y en
     * los Z guardados antes de la entrega 2.
     */
    val nombres: Map<String, String>? = null,
    /**
     * Cobros de deudas de fiado en el turno, por forma de pago: número de pagos e importe (spec §4). No son ventas:
     * no suman en «Ventas» ni en el IVA. Vacía si no hubo y en los Z guardados antes, que se reimprimen sin el bloque.
     */
    val cobrosFiado: List<LineaResumen> = emptyList(),
    /**
     * Cobros con tarjeta manual del turno (ventas y pagos de fiado) que siguen sin número de operación (spec §4). 0
     * si no queda ninguno y en los Z guardados antes, que se reimprimen sin la línea.
     */
    val sinNumeroOperacion: Int = 0,
    /**
     * Primera y última factura completa (serie F) del turno: llevan su propia numeración, aparte de [primerTicket] y
     * [ultimoTicket]. Null si no hubo y en los Z guardados antes, que se reimprimen sin las líneas.
     */
    val primeraCompleta: String? = null,
    val ultimaCompleta: String? = null,
) {
    /** La parte en efectivo de [cobrosFiado], que suma al esperado del cajón. */
    val efectivoFiado: Cents get() = arqueo.efectivoFiado
}

/** Cómo se llama cada forma de pago en el papel y en las pantallas de caja. */
fun textoDePago(m: MetodoPago) = when (m) {
    MetodoPago.EFECTIVO -> "Efectivo"
    MetodoPago.TARJETA -> "Tarjeta"
    MetodoPago.TARJETA_MANUAL -> "Tarjeta (manual)"
    MetodoPago.A_CUENTA -> "A cuenta"
}

private fun suma(xs: List<Cents>): Cents = xs.fold(Cents.ZERO) { a, c -> a + c }

/**
 * El arqueo del turno: su fondo, las ventas en efectivo, los cobros de fiado en efectivo ([pagosFiado], los pagos
 * del libro de clientes que entraron en el turno) y las entradas y salidas. Lo usan a la vez el cierre y el Z, para
 * que no puedan contar cosas distintas. Tarjeta, tarjeta manual y «a cuenta» no entran en el cajón.
 */
fun arqueoDe(
    turno: Turno,
    ventas: List<Venta>,
    movimientos: List<Movimiento>,
    pagosFiado: List<MovimientoFiado> = emptyList(),
): Arqueo = Arqueo(
    fondo = turno.fondo,
    ventasEfectivo = suma(ventas.filter { it.pago.metodo == MetodoPago.EFECTIVO }.map { it.total }),
    entradas = suma(movimientos.filter { it.motivo.tipo == TipoMovimiento.ENTRADA }.map { it.importe }),
    salidas = suma(movimientos.filter { it.motivo.tipo == TipoMovimiento.SALIDA }.map { it.importe }),
    efectivoFiado = suma(pagosFiado.filter { it.formaPago == MetodoPago.EFECTIVO }.map { it.importe }),
)

/**
 * Resume el turno. [ventas] son las cobradas durante el turno y [movimientos] sus entradas y salidas.
 *
 * Una `Venta` solo guarda lo cobrado: no trae las líneas anuladas ni el precio de carta de las
 * invitadas (se guardan con precio 0). Por eso [anulaciones] y [precioDeCarta] (precio unitario de
 * carta de la línea) vienen de fuera y son obligatorios: así no puede salir un Z con ceros silenciosos.
 * [camareroDe] da el id del empleado que abrió la cuenta de cada venta, no el de quien la cobró.
 * [pagosFiado] son los pagos de deudas de fiado que entraron en el turno: van en su propio bloque y su efectivo
 * en el arqueo, nunca en las ventas. [sinNumeroOperacion] son los cobros con tarjeta manual del turno sin número de
 * operación, contados fuera (la venta no lo guarda).
 */
fun resumir(
    turno: Turno,
    ventas: List<Venta>,
    movimientos: List<Movimiento>,
    aperturasCajon: List<Pair<Long, String>>,
    familiaDe: (productoId: String) -> String,
    zonaDe: (cuentaId: String) -> String,
    camareroDe: (cuentaId: String) -> String,
    hastaTs: Long,
    anulaciones: Pair<Int, Cents>,
    precioDeCarta: (LineaVenta) -> Cents,
    pagosFiado: List<MovimientoFiado> = emptyList(),
    sinNumeroOperacion: Int = 0,
): ResumenCaja {
    val ordenadas = ventas.sortedWith(compareBy({ it.ts }, { it.numero }))
    val (completas, tickets) = ordenadas.partition { it.serieId == serieDe(TipoDocumentoFactura.COMPLETA_ART_6) }

    // El IVA se suma ticket a ticket, igual que lo imprime cada ticket, para que el Z cuadre con ellos.
    val iva = ordenadas.flatMap { it.desglose }
        .groupBy { it.iva.percent }
        .map { (tipo, ds) -> Triple(tipo, suma(ds.map { it.base }), suma(ds.map { it.cuota })) }
        .sortedByDescending { it.first }

    val porPago = ordenadas.groupBy { it.pago.metodo }
        .toSortedMap()
        .map { (m, vs) -> LineaResumen(textoDePago(m), vs.size, suma(vs.map { it.total })) }

    val porFamilia = ordenadas
        .flatMap { v -> v.lineas.map { v.id to it } }
        .groupBy { (_, l) -> familiaDe(l.productoId) }
        .map { (nombre, ls) -> LineaResumen(nombre, ls.map { it.first }.distinct().size, suma(ls.map { it.second.importe })) }
        .sortedBy { it.nombre }

    val porZona = ordenadas.groupBy { zonaDe(it.cuentaId) }
        .map { (nombre, vs) -> LineaResumen(nombre, vs.size, suma(vs.map { it.total })) }
        .sortedBy { it.nombre }

    // Del que más vende al que menos; a igual importe, por id, para que el orden no dependa de las ventas.
    val porCamarero = ordenadas.groupBy { camareroDe(it.cuentaId) }
        .map { (id, vs) -> LineaResumen(id, vs.size, suma(vs.map { it.total })) }
        .sortedWith(compareByDescending<LineaResumen> { it.importe.value }.thenBy { it.nombre })

    // Los pagos guardados antes del esquema 12 no tienen forma de pago ni turno: no llegan aquí, y si llegaran no cuentan.
    val cobrosFiado = pagosFiado.filter { it.formaPago != null }
        .groupBy { it.formaPago!! }
        .toSortedMap()
        .map { (m, ps) -> LineaResumen(textoDePago(m), ps.size, suma(ps.map { it.importe })) }

    val invitadas = ordenadas.flatMap { it.lineas }.filter { it.esInvitacion }
    val invitaciones = invitadas.sumOf { it.cantidad } to suma(invitadas.map { precioDeCarta(it) * it.cantidad })

    return ResumenCaja(
        jornada = turno.jornada, abiertoTs = turno.abiertoTs, abiertoPor = turno.abiertoPor, hastaTs = hastaTs,
        numeroTickets = ordenadas.size,
        primerTicket = tickets.firstOrNull()?.ticket,
        ultimoTicket = tickets.lastOrNull()?.ticket,
        total = suma(ordenadas.map { it.total }),
        iva = iva, porPago = porPago, porFamilia = porFamilia, porZona = porZona,
        invitaciones = invitaciones, anulaciones = anulaciones,
        aperturasCajon = aperturasCajon, movimientos = movimientos,
        arqueo = arqueoDe(turno, ventas, movimientos, pagosFiado),
        porCamarero = porCamarero,
        cobrosFiado = cobrosFiado,
        sinNumeroOperacion = sinNumeroOperacion,
        primeraCompleta = completas.firstOrNull()?.ticket,
        ultimaCompleta = completas.lastOrNull()?.ticket,
    )
}
