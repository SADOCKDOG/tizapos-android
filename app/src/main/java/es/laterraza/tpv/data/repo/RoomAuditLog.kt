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
        dao.eventsOf(tipoEntidad, entidadId).map { it.aEvento() }

    override suspend fun recientes(limite: Int): List<EventoAuditoria> = dao.recent(limite).map { it.aEvento() }

    override suspend fun quitarDatosPersonales(tipoEntidad: String, entidadId: String, claves: Set<String>): Int {
        var cambiados = 0
        dao.eventsOf(tipoEntidad, entidadId).forEach { fila ->
            val antes = Json.decodeFromString(datos, fila.payloadJson)
            if (antes.keys.none { it in claves }) return@forEach
            dao.replacePayload(fila.id, Json.encodeToString(datos, antes - claves))
            cambiados++
        }
        return cambiados
    }

    private fun AuditEventEntity.aEvento() = EventoAuditoria(
        id = id,
        ts = ts,
        empleadoId = employeeId,
        dispositivoId = deviceId,
        tipo = kind,
        tipoEntidad = entityType,
        entidadId = entityId,
        motivo = reason,
        datos = Json.decodeFromString(datos, payloadJson),
    )
}
