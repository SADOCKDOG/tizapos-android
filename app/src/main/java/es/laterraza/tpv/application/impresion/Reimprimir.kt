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
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.personal.Permiso
import kotlinx.coroutines.flow.first
import javax.inject.Inject

const val TICKET_AUN_IMPRIMIENDO = "El ticket aún se está imprimiendo"

/**
 * Vuelve a sacar el ticket de una venta. Nunca abre el cajón ni toca la serie:
 * es el mismo ticket otra vez (§6.2). Si el último ticket no llegó a salir, se
 * reencola ese mismo (original o copia); si no, se encola uno nuevo, que es COPIA
 * cuando el original ya salió. Devuelve si sale como COPIA.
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
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
) {
    suspend operator fun invoke(ventaId: String): Boolean {
        val actor = quien.actor()
        // Hoy lo pueden todos (spec §5); pasa por la tabla como el resto.
        permiso(actor, Permiso.REIMPRIMIR_TICKET, null)
        impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(SIN_IMPRESORA_CAJA)
        // Se mira antes de la transacción: si ya hay algún ticket de esta venta, esto es una copia.
        val tickets = trabajos.observarDe(ventaId).first().filter { it.tipo == TipoTrabajo.TICKET }
        // Con el original aún en cola no se encola otro: saldría dos veces o una COPIA antes que el original.
        if (tickets.any { it.estado == EstadoTrabajo.PENDIENTE }) throw ErrorCuenta.TransicionInvalida(TICKET_AUN_IMPRIMIENDO)
        val fallido = tickets.lastOrNull()?.takeIf { it.estado == EstadoTrabajo.FALLIDO }
        val copia = fallido?.esCopia ?: tickets.any { it.estado == EstadoTrabajo.IMPRESO }
        return tx.ejecutar {
            val venta = ventas.venta(ventaId) ?: throw ErrorCuenta.NoEncontrado("el ticket")
            val ts = reloj.ahora()
            if (fallido != null) {
                trabajos.actualizar(fallido.reencolar(ts))
            } else {
                // La copia lleva lo guardado con el original (el nombre del cliente «a cuenta»): sale igual.
                val original = tickets.firstOrNull { !it.esCopia } ?: tickets.firstOrNull()
                trabajos.insertar(
                    listOf(
                        TrabajoImpresion.deCaja(
                            ids.nuevo(), TipoTrabajo.TICKET, venta.id, ts, actor.empleadoId, esCopia = copia, textoExtra = original?.textoExtra,
                        ),
                    ),
                )
            }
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
