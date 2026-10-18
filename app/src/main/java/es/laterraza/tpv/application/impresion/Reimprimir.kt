package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Vuelve a sacar el ticket de una venta. Nunca abre el cajón ni toca la serie:
 * es el mismo ticket otra vez (§6.2). Devuelve si sale como COPIA, que es lo
 * que pasa cuando el original ya salió; si no llegó a salir, se imprime sin marca.
 */
class Reimprimir @Inject constructor(
    private val tx: Transaccion,
    private val ventas: SaleRepository,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val trabajos: PrintJobRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(ventaId: String): Boolean {
        impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(SIN_IMPRESORA_CAJA)
        // Se mira antes de la transacción: si ya hay algún ticket de esta venta, esto es una copia.
        val copia = trabajos.observarDe(ventaId).first().any { it.tipo == TipoTrabajo.TICKET && it.estado == EstadoTrabajo.IMPRESO }
        return tx.ejecutar {
            val venta = ventas.venta(ventaId) ?: throw ErrorCuenta.NoEncontrado("el ticket")
            val ts = reloj.ahora()
            trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.TICKET, venta.id, ts, actor.empleadoId, esCopia = copia)))
            auditoria.registrar(
                nuevoEvento(
                    ids, ts, actor, TipoEvento.TICKET_REIMPRESO, TipoEntidad.VENTA, venta.id,
                    mapOf("ticket" to venta.ticket, "copia" to if (copia) "1" else "0"),
                ),
            )
            copia
        }
    }
}
