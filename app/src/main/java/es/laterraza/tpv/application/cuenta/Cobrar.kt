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
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import javax.inject.Inject

/** Serie de las facturas simplificadas (tickets). La crea `Inicializador`. */
const val SERIE_TICKETS = "T"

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
) {
    /**
     * Cobra la cuenta entera en efectivo, en el turno abierto de hoy: sin caja abierta no se cobra
     * ([es.laterraza.tpv.domain.caja.ErrorCaja]). Número de ticket, venta (con su fila
     * en la outbox, que escribe el repositorio al registrarla), cajón y ticket en la cola de impresión y cierre de la
     * cuenta van en una sola transacción: si algo falla, no queda ni una venta
     * sin cuenta cerrada ni un número gastado.
     *
     * Un camarero con «Los camareros pueden cobrar» apagado necesita el [pin] del encargado: se comprueba
     * antes de la transacción (sin caja abierta no se gasta un intento) y el cobro deja en el Registro quién
     * lo autorizó.
     */
    suspend operator fun invoke(cuentaId: String, version: Long, entregado: Cents, pin: String? = null): Cobro {
        val actor = quien.actor()
        exigir()
        val autorizadoPor = permiso(actor, Permiso.COBRAR, pin)
        return tx.ejecutar { cobrar(actor, cuentaId, version, entregado, autorizadoPor) }
    }

    private suspend fun cobrar(actor: Actor, cuentaId: String, version: Long, entregado: Cents, autorizadoPor: String): Cobro {
        val turno = exigir()
        val cuenta = cuentas.cuenta(cuentaId) ?: throw ErrorCuenta.NoEncontrado("la cuenta $cuentaId")
        cuenta.exigirVersion(version)
        val ts = reloj.ahora()
        val ventaId = ids.nuevo()
        // Las reglas primero (nada sin enviar, dinero suficiente); el número, al final.
        val cobrada = cuenta.cobrar(ventaId, ts)
        val pago = Pago.efectivo(cuenta.total(), entregado)
        val numero = ventas.siguienteNumero(SERIE_TICKETS)
        // El emisor vigente se lee dentro de la misma transacción: el ticket sale con el de este momento.
        val venta = Venta.deCuenta(cuenta, ventaId, SERIE_TICKETS, numero, ts, actor, pago, ids::nuevo)
            .copy(emisorId = emisores.vigente()?.id, turnoId = turno.id)
        ventas.registrar(venta)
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
