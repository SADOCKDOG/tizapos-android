package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cambio
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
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

class AnularLinea @Inject constructor(
    private val editor: EditorCuenta,
    private val catalogo: CatalogRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, lineaId: String, motivoId: String, nota: String?): Cuenta {
        val motivo = catalogo.motivoObligatorio(motivoId)
        return editor.editar(cuentaId, version) { cuenta ->
            val ts = reloj.ahora()
            val antes = cuenta.linea(lineaId)
            val cambio = cuenta.anularLinea(lineaId, motivo, nota, ts, actor, ids::nuevo)
            auditoria.registrar(
                evento(
                    ids, ts, actor, TipoEvento.LINEA_ANULADA, cuenta.id, motivo.id,
                    mapOf(
                        "lineaId" to antes.id,
                        "producto" to "${antes.nombre} (${antes.nombreFormato})",
                        "cantidad" to antes.cantidad.toString(),
                        "importeCents" to antes.importe.value.toString(),
                        "estadoPrevio" to antes.estado.name,
                        // En la fase 5, lo gastado será una merma a coste.
                        "gastado" to motivo.seGasto(antes.estado).toString(),
                    ) + listOfNotNull(cambio.cuenta.linea(lineaId).anulacion?.nota?.let { "nota" to it }),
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
    private val actor: Actor,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, lineaId: String, motivo: String): Cuenta =
        editor.editar(cuentaId, version) { cuenta ->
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
                    ),
                ),
            )
            Cambio(invitada)
        }
}

class AnularCuenta @Inject constructor(
    private val editor: EditorCuenta,
    private val catalogo: CatalogRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, motivoId: String, nota: String?): Cuenta {
        val motivo = catalogo.motivoObligatorio(motivoId)
        return editor.editar(cuentaId, version) { cuenta ->
            val ts = reloj.ahora()
            val cambio = cuenta.anular(motivo, nota, ts, actor, ids::nuevo)
            auditoria.registrar(
                evento(
                    ids, ts, actor, TipoEvento.CUENTA_ANULADA, cuenta.id, motivo.id,
                    mapOf(
                        "totalCents" to cuenta.total().value.toString(),
                        "lineas" to cuenta.lineasVivas.size.toString(),
                    ) + listOfNotNull(cambio.cuenta.anulacion?.nota?.let { "nota" to it }),
                ),
            )
            cambio
        }
    }
}
