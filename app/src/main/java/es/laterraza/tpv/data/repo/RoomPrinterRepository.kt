package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.impresion.Impresora
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Las transacciones las abre el caso de uso. */
class RoomPrinterRepository @Inject constructor(db: PosDatabase) : PrinterRepository {
    private val dao = db.printers()

    override fun observar(): Flow<List<Impresora>> = dao.observeAll().map { filas -> filas.map { it.aDominio() } }
    override suspend fun todas(): List<Impresora> = dao.all().map { it.aDominio() }
    override suspend fun impresora(id: String): Impresora? = dao.byId(id)?.aDominio()
    override suspend fun insertar(i: Impresora) = dao.insert(i.aEntidad())
    override suspend fun actualizar(i: Impresora) = dao.update(i.aEntidad())
    override suspend fun puestosQueUsan(id: String): List<String> = dao.stationsUsing(id)
}
