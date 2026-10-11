package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta

internal fun nuevoEvento(
    ids: IdGenerator,
    ts: Long,
    actor: Actor,
    tipo: String,
    entidad: String,
    entidadId: String,
    datos: Map<String, String>,
    motivo: String? = null,
) = EventoAuditoria(ids.nuevo(), ts, actor.empleadoId, actor.dispositivoId, tipo, entidad, entidadId, motivo, datos)

/** Lo que solo hace el encargado necesita la sesión abierta con el PIN. */
fun exigirEncargado(sesion: SesionEncargado, que: String) {
    if (!sesion.activa()) throw ErrorCuenta.SinPermiso(que)
}
