package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.OfertasRepository
import es.laterraza.tpv.data.db.DailyOfferEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.carta.OfertaDelDia
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomOfertasRepository @Inject constructor(db: PosDatabase) : OfertasRepository {

    private val dao = db.gestion()

    override fun observarVigentes(desde: Long): Flow<List<OfertaDelDia>> = dao.observeOffers(desde).map { l -> l.map { it.aDominio() } }

    override suspend fun vigente(productoId: String, ahora: Long): OfertaDelDia? = dao.activeOffer(productoId, ahora)?.aDominio()

    override suspend fun marcar(o: OfertaDelDia) =
        dao.insertOffer(DailyOfferEntity(o.id, o.productoId, o.desde, o.hasta, o.marcadoPor, o.quitadoTs, o.quitadoPor))

    override suspend fun quitar(id: String, ts: Long, por: String) = dao.clearOffer(id, ts, por)
}

private fun DailyOfferEntity.aDominio() = OfertaDelDia(id, productId, fromTs, untilTs, markedBy, clearedTs, clearedBy)
