package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.inventario.MaestrosStockRepository
import es.laterraza.tpv.data.db.LocationEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.StockFamilyEntity
import es.laterraza.tpv.data.db.SupplierEntity
import es.laterraza.tpv.domain.inventario.MaestroStock
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Repositorio Room de las familias, proveedores y ubicaciones del stock (versión 18). Solo altas y cambios. */
class RoomMaestrosStockRepository @Inject constructor(db: PosDatabase) : MaestrosStockRepository {
    private val dao = db.stockMasters()

    override suspend fun todos(tipo: TipoMaestroStock): List<MaestroStock> = when (tipo) {
        TipoMaestroStock.FAMILIA -> dao.families().map { it.aDominio() }
        TipoMaestroStock.PROVEEDOR -> dao.suppliers().map { it.aDominio() }
        TipoMaestroStock.UBICACION -> dao.locations().map { it.aDominio() }
    }

    override fun observar(tipo: TipoMaestroStock): Flow<List<MaestroStock>> = when (tipo) {
        TipoMaestroStock.FAMILIA -> dao.observeFamilies().map { l -> l.map { it.aDominio() } }
        TipoMaestroStock.PROVEEDOR -> dao.observeSuppliers().map { l -> l.map { it.aDominio() } }
        TipoMaestroStock.UBICACION -> dao.observeLocations().map { l -> l.map { it.aDominio() } }
    }

    override suspend fun insertar(m: MaestroStock) = when (m.tipo) {
        TipoMaestroStock.FAMILIA -> dao.insertFamily(StockFamilyEntity(m.id, m.nombre, m.orden, m.activo))
        TipoMaestroStock.PROVEEDOR -> dao.insertSupplier(SupplierEntity(m.id, m.nombre, m.orden, m.activo))
        TipoMaestroStock.UBICACION -> dao.insertLocation(LocationEntity(m.id, m.nombre, m.orden, m.activo))
    }

    override suspend fun actualizar(m: MaestroStock) = when (m.tipo) {
        TipoMaestroStock.FAMILIA -> dao.updateFamily(m.id, m.nombre, m.orden, m.activo)
        TipoMaestroStock.PROVEEDOR -> dao.updateSupplier(m.id, m.nombre, m.orden, m.activo)
        TipoMaestroStock.UBICACION -> dao.updateLocation(m.id, m.nombre, m.orden, m.activo)
    }

    override suspend fun maestro(tipo: TipoMaestroStock, id: String): MaestroStock? = when (tipo) {
        TipoMaestroStock.FAMILIA -> dao.family(id)?.aDominio()
        TipoMaestroStock.PROVEEDOR -> dao.supplier(id)?.aDominio()
        TipoMaestroStock.UBICACION -> dao.location(id)?.aDominio()
    }
}

private fun StockFamilyEntity.aDominio() = MaestroStock(id, TipoMaestroStock.FAMILIA, name, sortOrder, isActive)
private fun SupplierEntity.aDominio() = MaestroStock(id, TipoMaestroStock.PROVEEDOR, name, sortOrder, isActive)
private fun LocationEntity.aDominio() = MaestroStock(id, TipoMaestroStock.UBICACION, name, sortOrder, isActive)
