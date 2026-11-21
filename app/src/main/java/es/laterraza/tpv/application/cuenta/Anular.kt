package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.inventario.MermaDeAnulacion
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cambio
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.inventario.LineaAnulada
import es.laterraza.tpv.domain.personal.Permiso
import javax.inject.Inject

private suspend fun CatalogRepository.motivoObligatorio(id: String): MotivoAnulacion =
    motivoAnulacion(id) ?: throw ErrorCuenta.NoEncontrado("el motivo de anulación $id")

private fun evento(
    ids: IdGenerator, ts: Long, actor: Actor, tipo: String, cuentaId: String, motivo: String?,
    datos: Map<String, String>,
) = EventoAuditoria(
    id = ids.nuevo(), ts = ts, empleadoId = actor.empleadoId, dispositivoId = actor.dispositivoId,
    tipo = tipo, tipoEntidad = TipoEntidad.CUENTA, entidadId = cuentaId, motivo = motivo, datos = datos,
)

// Ver la especificación de 2026-10-15 (PIN del encargado al anular e invitar).

/** Anular una línea que ya salió de la tablet pide el PIN del encargado. Invitar, siempre. */
fun pideEncargado(linea: LineaCuenta): Boolean = linea.estado != EstadoLinea.PENDIENTE

/** Anular la cuenta pide el PIN si algo vivo ya se envió. */
fun Cuenta.anularPideEncargado(): Boolean = lineasVivas.any(::pideEncargado)

/**
 * Quién autoriza, antes de tocar la cuenta y fuera de la transacción (el fallo de un PIN queda en la auditoría
 * aunque el caso termine con error): el encargado que ya llega identificado desde el móvil ([encargado]); quien
 * lo pide, si su rol lo hace sin PIN (el encargado identificado en la tablet); o el encargado con su [pin].
 * Null si no hay nada de eso: dentro de la transacción se decide si hacía falta.
 */
private suspend fun ExigirPermiso.autorizacion(actor: Actor, permiso: Permiso, pin: String?, encargado: String?): String? =
    encargado ?: sinPin(actor, permiso) ?: pin?.let { conPin(actor, it) }

/** Dentro de la transacción, con la cuenta real: lo que se envió mientras tanto ya pide PIN. */
private fun exigirAutorizacion(pide: Boolean, autorizadoPor: String?) {
    if (pide && autorizadoPor == null) throw ErrorCuenta.PinNecesario()
}

private fun conAutorizacion(autorizadoPor: String?) = listOfNotNull(autorizadoPor?.let { "autorizadoPor" to it })

class AnularLinea @Inject constructor(
    private val editor: EditorCuenta,
    private val catalogo: CatalogRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val jornada: JornadaDeNegocio,
    private val merma: MermaDeAnulacion,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, lineaId: String, motivoId: String, nota: String?, pin: String?,
        por: Actor? = null, encargado: String? = null,
    ): Cuenta {
        val motivo = catalogo.motivoObligatorio(motivoId)
        val actor = por ?: quien.actor()
        // Un encargado con sesión en el móvil, o identificado en la tablet, autoriza él mismo.
        val autorizadoPor = permiso.autorizacion(actor, Permiso.ANULAR_ENVIADO, pin, encargado)
        return editor.editar(cuentaId, version) { cuenta ->
            val ts = reloj.ahora()
            val antes = cuenta.linea(lineaId)
            exigirAutorizacion(pideEncargado(antes), autorizadoPor)
            val cambio = cuenta.anularLinea(lineaId, motivo, nota, ts, actor, ids::nuevo)
            // Lo gastado es una merma a coste, en esta misma transacción (spec §3.1).
            merma(
                cuenta, listOf(LineaAnulada(antes.formatoId, antes.cantidad, motivo.seGasto(antes.estado))), motivo,
                ts, jornada.de(ts), actor.empleadoId,
            )
            auditoria.registrar(
                evento(
                    ids, ts, actor, TipoEvento.LINEA_ANULADA, cuenta.id, motivo.id,
                    mapOf(
                        "lineaId" to antes.id,
                        "producto" to "${antes.nombre} (${antes.nombreFormato})",
                        "cantidad" to antes.cantidad.toString(),
                        "importeCents" to antes.importe.value.toString(),
                        "estadoPrevio" to antes.estado.name,
                        "gastado" to motivo.seGasto(antes.estado).toString(),
                    ) + listOfNotNull(cambio.cuenta.linea(lineaId).anulacion?.nota?.let { "nota" to it }) +
                        conAutorizacion(autorizadoPor),
                ),
            )
            cambio
        }
    }
}

class Invitar @Inject constructor(
    private val editor: EditorCuenta,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, lineaId: String, motivo: String, pin: String?,
        por: Actor? = null, encargado: String? = null,
    ): Cuenta {
        val actor = por ?: quien.actor()
        // Un encargado con sesión en el móvil, o identificado en la tablet, autoriza él mismo.
        val autorizadoPor = permiso.autorizacion(actor, Permiso.INVITAR, pin, encargado)
        return editor.editar(cuentaId, version) { cuenta ->
            exigirAutorizacion(true, autorizadoPor)
            val antes = cuenta.linea(lineaId)
            val invitada = cuenta.invitar(lineaId, motivo)
            auditoria.registrar(
                evento(
                    ids, reloj.ahora(), actor, TipoEvento.INVITACION, cuenta.id,
                    invitada.linea(lineaId).motivoInvitacion,
                    mapOf(
                        "lineaId" to antes.id,
                        "producto" to "${antes.nombre} (${antes.nombreFormato})",
                        "cantidad" to antes.cantidad.toString(),
                        "precioUnitarioCents" to antes.precioUnitario.value.toString(),
                    ) + conAutorizacion(autorizadoPor),
                ),
            )
            Cambio(invitada)
        }
    }
}

class AnularCuenta @Inject constructor(
    private val editor: EditorCuenta,
    private val catalogo: CatalogRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val jornada: JornadaDeNegocio,
    private val merma: MermaDeAnulacion,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, motivoId: String, nota: String?, pin: String?,
        por: Actor? = null, encargado: String? = null,
    ): Cuenta {
        val motivo = catalogo.motivoObligatorio(motivoId)
        val actor = por ?: quien.actor()
        // Un encargado con sesión en el móvil, o identificado en la tablet, autoriza él mismo.
        val autorizadoPor = permiso.autorizacion(actor, Permiso.ANULAR_CUENTA, pin, encargado)
        return editor.editar(cuentaId, version) { cuenta ->
            exigirAutorizacion(cuenta.anularPideEncargado(), autorizadoPor)
            val ts = reloj.ahora()
            val cambio = cuenta.anular(motivo, nota, ts, actor, ids::nuevo)
            // Lo gastado de cada línea viva es una merma a coste, en esta misma transacción (spec §3.1).
            merma(
                cuenta, cuenta.lineasVivas.map { LineaAnulada(it.formatoId, it.cantidad, motivo.seGasto(it.estado)) }, motivo,
                ts, jornada.de(ts), actor.empleadoId,
            )
            auditoria.registrar(
                evento(
                    ids, ts, actor, TipoEvento.CUENTA_ANULADA, cuenta.id, motivo.id,
                    mapOf(
                        "totalCents" to cuenta.total().value.toString(),
                        "lineas" to cuenta.lineasVivas.size.toString(),
                    ) + listOfNotNull(cambio.cuenta.anulacion?.nota?.let { "nota" to it }) +
                        conAutorizacion(autorizadoPor),
                ),
            )
            cambio
        }
    }
}
