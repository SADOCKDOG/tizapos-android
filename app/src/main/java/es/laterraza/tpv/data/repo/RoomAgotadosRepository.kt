package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.SoldOutEntity
import es.laterraza.tpv.domain.carta.Agotado
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomAgotadosRepository @Inject constructor(db: PosDatabase) : AgotadosRepository {

    private val dao = db.gestion()

    override fun observarVigentes(desde: Long): Flow<List<Agotado>> = dao.observeSoldOut(desde).map { l -> l.map { it.aDominio() } }

    override suspend fun vigente(productoId: String, ahora: Long): Agotado? = dao.activeSoldOut(productoId, ahora)?.aDominio()

    override suspend fun marcar(a: Agotado) =
        dao.insertSoldOut(SoldOutEntity(a.id, a.productoId, a.desde, a.hasta, a.marcadoPor, a.quitadoTs, a.quitadoPor))

    override suspend fun quitar(id: String, ts: Long, por: String) = dao.clearSoldOut(id, ts, por)
}

private fun SoldOutEntity.aDominio() = Agotado(id, productId, fromTs, untilTs, markedBy, clearedTs, clearedBy)
