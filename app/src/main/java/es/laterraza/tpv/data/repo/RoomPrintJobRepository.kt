package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.impresion.DatosComanda
import es.laterraza.tpv.domain.impresion.LineaPapel
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Las transacciones las abre el caso de uso. */
class RoomPrintJobRepository @Inject constructor(db: PosDatabase) : PrintJobRepository {
    private val dao = db.printJobs()

    override suspend fun insertar(trabajos: List<TrabajoImpresion>) = dao.insert(trabajos.map { it.aEntidad() })

    override fun observarPendientes(): Flow<List<TrabajoImpresion>> = dao.observePending().map { l -> l.map { it.aDominio() } }

    override fun observarDe(origenId: String): Flow<List<TrabajoImpresion>> =
        dao.observeBySource(origenId).map { l -> l.map { it.aDominio() } }

    override suspend fun pendientes(): List<TrabajoImpresion> = dao.pending().map { it.aDominio() }

    override suspend fun trabajoPorId(id: String): TrabajoImpresion? = dao.byId(id)?.aDominio()

    override suspend fun actualizar(t: TrabajoImpresion) = dao.update(t.aEntidad())

    override suspend fun marcarComandaImpresa(id: String, ts: Long) = dao.markPrinted(id, ts)

    override suspend fun datosComanda(id: String): DatosComanda? {
        val c = dao.cabeceraComanda(id) ?: return null
        val lineas = dao.lineasComanda(id).map { LineaPapel(it.course, it.courseOrder, it.name, it.format, it.qty, it.notes, it.firedTs) }
        return DatosComanda(
            tipo = TipoComanda.valueOf(c.kind), puesto = c.station, numero = c.seq, ts = c.ts,
            mesa = c.tableName, etiqueta = c.label, comensales = c.guests, camarero = c.employee, lineas = lineas,
        )
    }

    override suspend fun fallidosEntre(desde: Long, hasta: Long): List<TrabajoImpresion> =
        dao.failedBetween(desde, hasta).map { it.aDominio() }

    override fun observarFallidosDesde(desde: Long): Flow<List<TrabajoImpresion>> =
        dao.observeFailedSince(desde).map { l -> l.map { it.aDominio() } }
}
