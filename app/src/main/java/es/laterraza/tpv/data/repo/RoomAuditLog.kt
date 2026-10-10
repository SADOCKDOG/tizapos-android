package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.data.db.AuditEventEntity
import es.laterraza.tpv.data.db.PosDatabase
import javax.inject.Inject
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class RoomAuditLog @Inject constructor(db: PosDatabase) : AuditLog {

    private val dao = db.audit()
    private val datos = MapSerializer(String.serializer(), String.serializer())

    override suspend fun registrar(evento: EventoAuditoria) {
        dao.insert(
            AuditEventEntity(
                id = evento.id,
                ts = evento.ts,
                employeeId = evento.empleadoId,
                deviceId = evento.dispositivoId,
                kind = evento.tipo,
                entityType = evento.tipoEntidad,
                entityId = evento.entidadId,
                reason = evento.motivo,
                payloadJson = Json.encodeToString(datos, evento.datos),
            ),
        )
    }

    override suspend fun eventosDe(tipoEntidad: String, entidadId: String): List<EventoAuditoria> =
        dao.eventsOf(tipoEntidad, entidadId).map {
            EventoAuditoria(
                id = it.id,
                ts = it.ts,
                empleadoId = it.employeeId,
                dispositivoId = it.deviceId,
                tipo = it.kind,
                tipoEntidad = it.entityType,
                entidadId = it.entityId,
                motivo = it.reason,
                datos = Json.decodeFromString(datos, it.payloadJson),
            )
        }
}
