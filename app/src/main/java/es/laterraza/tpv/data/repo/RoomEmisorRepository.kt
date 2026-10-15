package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.emisor.Emisor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Las transacciones las abre el caso de uso. */
class RoomEmisorRepository @Inject constructor(db: PosDatabase) : EmisorRepository {
    private val dao = db.issuers()

    override fun observar(): Flow<Emisor?> = dao.observeCurrent().map { it?.aDominio() }
    override suspend fun vigente(): Emisor? = dao.current()?.aDominio()
    override suspend fun insertar(e: Emisor) = dao.insert(e.aEntidad())
    override suspend fun emisor(id: String): Emisor? = dao.byId(id)?.aDominio()
}
