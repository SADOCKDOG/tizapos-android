package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.personal.DispositivosRepository
import es.laterraza.tpv.data.db.DeviceEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.personal.Dispositivo
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private fun DeviceEntity.aDominio() = Dispositivo(id, name, defaultEmployeeId, createdTs, lastSeenTs, revokedTs)

/** Las transacciones las abre el caso de uso. */
class RoomDispositivosRepository @Inject constructor(db: PosDatabase) : DispositivosRepository {
    private val dao = db.personal()

    override fun observar(): Flow<List<Dispositivo>> = dao.observeDevices().map { l -> l.map { it.aDominio() } }
    override suspend fun dispositivo(id: String): Dispositivo? = dao.device(id)?.aDominio()
    override suspend fun porTokenHash(hash: String): Dispositivo? = dao.deviceByToken(hash)?.aDominio()
    override suspend fun insertar(d: Dispositivo, tokenHash: String) =
        dao.insertDevice(DeviceEntity(d.id, d.nombre, d.empleadoPorDefectoId, tokenHash, d.creadoTs, d.ultimoContactoTs, d.revocadoTs))
    override suspend fun actualizar(d: Dispositivo) = dao.updateDevice(d.id, d.nombre, d.empleadoPorDefectoId, d.revocadoTs)
    override suspend fun tocar(id: String, ts: Long) = dao.touchDevice(id, ts)
}
