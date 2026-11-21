package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.inventario.RecuentosRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.StockCountEntity
import es.laterraza.tpv.data.db.StockCountLineEntity
import es.laterraza.tpv.domain.inventario.EstadoRecuento
import es.laterraza.tpv.domain.inventario.LineaRecuento
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.Recuento
import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate
import javax.inject.Inject

private fun StockCountEntity.aDominio() = Recuento(
    id = id,
    estado = EstadoRecuento.valueOf(state),
    empezadoTs = startedTs,
    empezadoPor = startedBy,
    cerradoTs = closedTs,
    cerradoPor = closedBy,
    jornada = LocalDate.parse(businessDate),
)

private fun Recuento.aEntidad() = StockCountEntity(
    id = id,
    state = estado.name,
    startedTs = empezadoTs,
    startedBy = empezadoPor,
    closedTs = cerradoTs,
    closedBy = cerradoPor,
    businessDate = jornada.toString(),
)

private fun StockCountLineEntity.aDominio() = LineaRecuento(
    recuentoId = countId,
    productoId = productId,
    contado = countedMilli?.let(::Milesimas),
    contadoTs = countedTs,
    teorico = expectedMilli?.let(::Milesimas),
    costeUnitario = unitCostCents?.let(::Cents),
)

private fun LineaRecuento.aEntidad() = StockCountLineEntity(
    countId = recuentoId,
    productId = productoId,
    countedMilli = contado?.value,
    countedTs = contadoTs,
    expectedMilli = teorico?.value,
    unitCostCents = costeUnitario?.value,
)

/**
 * Repositorio Room de los recuentos (versión 15). El estado se guarda por nombre. Cerrar y escribir una línea
 * comprueban en SQL que el recuento sigue abierto. Las transacciones las abre el caso de uso.
 */
class RoomRecuentosRepository @Inject constructor(db: PosDatabase) : RecuentosRepository {
    private val dao = db.stockCounts()

    override suspend fun abierto(): Recuento? = dao.open()?.aDominio()

    override suspend fun insertar(r: Recuento) = dao.insertCount(r.aEntidad())

    override suspend fun cerrar(id: String, estado: EstadoRecuento, ts: Long, porId: String): Boolean =
        dao.close(id, estado.name, ts, porId) > 0

    override suspend fun lineas(recuentoId: String): List<LineaRecuento> = dao.lines(recuentoId).map { it.aDominio() }

    override suspend fun guardarLinea(l: LineaRecuento) = dao.upsertLineIfOpen(l.aEntidad())

    override suspend fun confirmados(): List<Recuento> = dao.confirmed().map { it.aDominio() }

    override suspend fun recuento(id: String): Recuento? = dao.count(id)?.aDominio()
}
