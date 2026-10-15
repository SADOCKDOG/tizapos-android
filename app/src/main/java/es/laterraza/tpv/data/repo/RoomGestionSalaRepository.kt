package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.GestionSalaRepository
import es.laterraza.tpv.data.db.DiningAreaEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.TableEntity
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.MesaGestion
import es.laterraza.tpv.domain.sala.SalaGestion
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.sala.ZonaGestion
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * La sala tal como la ve el encargado: también lo dado de baja. Nada se borra:
 * la baja es `is_active = 0`. Las transacciones las abre el caso de uso.
 */
class RoomGestionSalaRepository @Inject constructor(db: PosDatabase) : GestionSalaRepository {

    private val dao = db.catalog()

    private val cuentas = db.orders()

    private fun sala(zonas: List<DiningAreaEntity>, mesas: List<TableEntity>) = SalaGestion(
        zonas.map { ZonaGestion(it.aDominio(), it.isActive) },
        mesas.map { MesaGestion(it.aDominio(), it.isActive) },
    )

    override fun observar(): Flow<SalaGestion> = combine(dao.observeAllAreas(), dao.observeAllTables(), ::sala)

    override suspend fun sala(): SalaGestion = sala(dao.allAreas(), dao.allTables())

    override suspend fun insertarZona(z: Zona) =
        dao.insertAreas(listOf(DiningAreaEntity(z.id, z.nombre, z.tieneMesas, z.orden)))

    override suspend fun actualizarZona(z: Zona) {
        val fila = dao.areaAny(z.id) ?: throw ErrorCuenta.NoEncontrado("la zona ${z.id}")
        dao.updateArea(fila.copy(name = z.nombre, sortOrder = z.orden))
    }

    override suspend fun activarZona(id: String, activa: Boolean) = dao.setAreaActive(id, activa)

    override suspend fun insertarMesa(m: Mesa) =
        dao.insertTables(listOf(TableEntity(m.id, m.zonaId, m.nombre, m.plazas, m.orden)))

    override suspend fun actualizarMesa(m: Mesa) {
        val fila = dao.table(m.id) ?: throw ErrorCuenta.NoEncontrado("la mesa ${m.id}")
        dao.updateTable(fila.copy(areaId = m.zonaId, name = m.nombre, seats = m.plazas, sortOrder = m.orden))
        if (fila.name != m.nombre || fila.areaId != m.zonaId) cuentas.updateOpenOfTable(m.id, m.nombre, m.zonaId)
    }

    override suspend fun activarMesa(id: String, activa: Boolean) = dao.setTableActive(id, activa)
}
