package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.impresion.impresoraDeCaja
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.application.inventario.lineasVendidas
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.serieDe
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.ReferenciaOperacion
import es.laterraza.tpv.domain.venta.Venta
import java.time.LocalDate
import javax.inject.Inject

/** Serie de las facturas simplificadas (tickets). La crea `Inicializador`. */
const val SERIE_TICKETS = "T"
const val SERIE_FACTURAS_COMPLETAS = "F"

private val FACTURA_SIMPLIFICADA_LEGACY = DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA)

/**
 * Resultado de un cobro. [avisoFacturaCompleta] pide a la pantalla que avise
 * de que, por el importe, conviene emitir factura completa.
 */
data class Cobro(val venta: Venta, val avisoFacturaCompleta: Boolean)

class CobrarEnEfectivo @Inject constructor(
    private val tx: Transaccion,
    private val cuentas: OrderRepository,
    private val ventas: SaleRepository,
    private val emisores: EmisorRepository,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val exigir: ExigirTurno,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val auditoria: AuditLog,
    private val descontar: DescontarVenta,
    private val sinCobroTarjeta: ExigirSinCobroTarjeta,
) {
    /**
     * Cobra la cuenta entera en efectivo, en el turno abierto de hoy: sin caja abierta no se cobra
     * ([es.laterraza.tpv.domain.caja.ErrorCaja]). Número de ticket, venta (con su fila
     * en la outbox, que escribe el repositorio al registrarla), descuento de existencias, cajón y ticket en la cola de
     * impresión y cierre de la cuenta van en una sola transacción: si algo falla, no queda ni una venta
     * sin cuenta cerrada, ni un movimiento de stock, ni un número gastado.
     *
     * Un camarero con «Los camareros pueden cobrar» apagado necesita el [pin] del encargado: se comprueba
     * antes de la transacción (sin caja abierta no se gasta un intento) y el cobro deja en el Registro quién
     * lo autorizó.
     */
    suspend operator fun invoke(
        cuentaId: String,
        version: Long,
        entregado: Cents,
        pin: String? = null,
        datosFactura: DatosFactura? = null,
    ): Cobro {
        val actor = quien.actor()
        exigir()
        val autorizadoPor = permiso(actor, Permiso.COBRAR, pin)
        return tx.ejecutar { cobrar(actor, cuentaId, version, entregado, autorizadoPor, datosFactura) }
    }

    private suspend fun cobrar(
        actor: Actor,
        cuentaId: String,
        version: Long,
        entregado: Cents,
        autorizadoPor: String,
        datosFactura: DatosFactura?,
    ): Cobro {
        val turno = exigir()
        sinCobroTarjeta(cuentaId)
        val ts = reloj.ahora()
        val (cuenta, cobrada, venta) = cerrarConVenta(
            cuentas, ventas, emisores, descontar, ids, actor, turno.id, turno.jornada, cuentaId, version, ts,
            datosFactura,
        ) { Pago.efectivo(it.total(), entregado) }
        // Primero el cajón y luego el ticket (la cola respeta el orden de inserción). Solo el cobro
        // abre el cajón: reintentos y reimpresiones no lo repiten. Si la caja dice que no tiene cajón, no se pide.
        val ticket = TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.TICKET, venta.id, ts, actor.empleadoId)
        val sinCajon = impresoraDeCaja(impresoras, ajustes)?.tieneCajon == false
        trabajos.insertar(
            if (sinCajon) listOf(ticket)
            else listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.CAJON, venta.id, ts, actor.empleadoId), ticket),
        )
        cuentas.actualizar(cobrada, version)
        if (autorizadoPor != actor.empleadoId) {
            auditoria.registrar(
                nuevoEvento(
                    ids, ts, actor, TipoEvento.COBRO_AUTORIZADO, TipoEntidad.VENTA, venta.id,
                    mapOf("ticket" to venta.ticket, "cuentaId" to cuenta.id, "autorizadoPor" to autorizadoPor),
                ),
            )
        }
        return Cobro(venta, venta.superaLimiteSimplificada)
    }
}

/**
 * Cobro con «Tarjeta (manual)»: el camarero ya cobró en el terminal y lo anota con el comprobante en la mano.
 * Como [CobrarEnEfectivo] (caja abierta, permiso `COBRAR` con el PIN del encargado si hace falta, una sola
 * transacción), pero sin cajón, sin entregado ni cambio. Siempre deja su evento en el Registro y la fila de su
 * número de operación (con el número o «Sin recibo»).
 */
class CobrarConTarjetaManual @Inject constructor(
    private val tx: Transaccion,
    private val cuentas: OrderRepository,
    private val ventas: SaleRepository,
    private val emisores: EmisorRepository,
    private val trabajos: PrintJobRepository,
    private val exigir: ExigirTurno,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val auditoria: AuditLog,
    private val descontar: DescontarVenta,
    private val numeros: NumerosOperacionRepository,
    private val sinCobroTarjeta: ExigirSinCobroTarjeta,
) {
    /**
     * Cierra la cuenta entera con el pago [MetodoPago.TARJETA_MANUAL] en el turno abierto de hoy. La venta,
     * el ticket en la cola, el cierre de la cuenta, la fila del número de operación y el evento del Registro van en
     * una sola transacción. [numeroOperacion] es el del recibo del datáfono, o null para «Sin recibo»; uno que no
     * sea válido no cobra ([ErrorCuenta.TransicionInvalida]). El [pin] del encargado se comprueba antes, igual que
     * en el efectivo.
     */
    suspend operator fun invoke(
        cuentaId: String,
        version: Long,
        numeroOperacion: String?,
        pin: String? = null,
        datosFactura: DatosFactura? = null,
    ): Venta {
        val numero = numeroOperacionValido(numeroOperacion)
        val actor = quien.actor()
        exigir()
        val autorizadoPor = permiso(actor, Permiso.COBRAR, pin)
        return tx.ejecutar { cobrar(actor, cuentaId, version, numero, autorizadoPor, datosFactura) }
    }

    private suspend fun cobrar(
        actor: Actor,
        cuentaId: String,
        version: Long,
        numeroOperacion: String?,
        autorizadoPor: String,
        datosFactura: DatosFactura?,
    ): Venta {
        val turno = exigir()
        sinCobroTarjeta(cuentaId)
        val ts = reloj.ahora()
        val (cuenta, cobrada, venta) = cerrarConVenta(
            cuentas, ventas, emisores, descontar, ids, actor, turno.id, turno.jornada, cuentaId, version, ts,
            datosFactura,
        ) { Pago(MetodoPago.TARJETA_MANUAL, it.total(), null, null) }
        // Solo el ticket: la tarjeta no abre el cajón.
        trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.TICKET, venta.id, ts, actor.empleadoId)))
        cuentas.actualizar(cobrada, version)
        numeros.insertar(ReferenciaOperacion(ids.nuevo(), OrigenCobroTarjeta.SALE, venta.id, numeroOperacion, ts, actor.empleadoId))
        auditoria.registrar(
            nuevoEvento(
                ids, ts, actor, TipoEvento.COBRO_TARJETA_MANUAL, TipoEntidad.VENTA, venta.id,
                buildMap {
                    put("ticket", venta.ticket)
                    put("cuentaId", cuenta.id)
                    put("importe", venta.total.value.toString())
                    if (autorizadoPor != actor.empleadoId) put("autorizadoPor", autorizadoPor)
                    ponerNumeroOperacion(numeroOperacion)
                },
            ),
        )
        return venta
    }
}

/** La cuenta, la cuenta ya cobrada (sin guardar) y la venta emitida. */
internal data class CuentaCobrada(val cuenta: Cuenta, val cobrada: Cuenta, val venta: Venta)

/**
 * Lo común de los cobros de caja: lee la cuenta, comprueba la versión, aplica las reglas del cobro, gasta el
 * número de ticket, registra la venta (con el emisor vigente y el turno) y descuenta sus existencias en la jornada
 * del turno. Va dentro de la transacción del llamador, que guarda la cuenta cobrada y encola lo que toque.
 *
 * El llamador comprueba antes que la cuenta no tenga un cobro con tarjeta pendiente ([ExigirSinCobroTarjeta]),
 * salvo el propio cobro con tarjeta integrado ([es.laterraza.tpv.application.tarjeta.CerrarConTarjeta]): su
 * intento es el pendiente.
 */
internal suspend fun cerrarConVenta(
    cuentas: OrderRepository,
    ventas: SaleRepository,
    emisores: EmisorRepository,
    descontar: DescontarVenta,
    ids: IdGenerator,
    actor: Actor,
    turnoId: String,
    jornada: LocalDate,
    cuentaId: String,
    version: Long,
    ts: Long,
    datosFactura: DatosFactura? = null,
    pagoDe: (Cuenta) -> Pago,
): CuentaCobrada {
    val cuenta = cuentas.cuenta(cuentaId) ?: throw ErrorCuenta.NoEncontrado("la cuenta $cuentaId")
    cuenta.exigirVersion(version)
    val ventaId = ids.nuevo()
    // Las reglas primero (nada sin enviar, dinero suficiente); el número, al final.
    val cobrada = cuenta.cobrar(ventaId, ts)
    val pago = pagoDe(cuenta)
    val documento = datosFactura ?: FACTURA_SIMPLIFICADA_LEGACY
    val serie = if (datosFactura == null) SERIE_TICKETS else serieDe(documento.tipoDocumento)
    val numero = ventas.siguienteNumero(serie)
    // El emisor vigente se lee dentro de la misma transacción: el ticket sale con el de este momento.
    val ventaBase = if (datosFactura == null) {
        Venta.deCuenta(cuenta, ventaId, serie, numero, ts, actor, pago, ids::nuevo)
    } else {
        Venta.deCuenta(cuenta, ventaId, serie, numero, ts, actor, pago, datosFactura, ids::nuevo)
    }
    val venta = ventaBase.copy(emisorId = emisores.vigente()?.id, turnoId = turnoId)
    ventas.registrar(venta)
    descontar(venta, cuenta.lineasVendidas(), ts, jornada, actor.empleadoId)
    return CuentaCobrada(cuenta, cobrada, venta)
}
