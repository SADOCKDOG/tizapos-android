package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.RecipeLineEntity
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private fun RecipeLineEntity.aDominio() = LineaEscandallo(stockProductId, Milesimas(qtyMilli), rendimientoMilli.toInt())

/** Las filas, ya ordenadas por formato y por orden de guardado, agrupadas por formato. */
private fun List<RecipeLineEntity>.porFormato(): Map<String, List<LineaEscandallo>> =
    groupBy({ it.formatId }, { it.aDominio() })

/**
 * Repositorio Room de los escandallos (versión 14). Guardar sustituye el escandallo entero del formato en una
 * transacción del DAO (que se une a la del caso de uso si la hay).
 */
class RoomEscandallosRepository @Inject constructor(db: PosDatabase) : EscandallosRepository {
    private val dao = db.recipeLines()

    override suspend fun escandallo(formatoId: String): List<LineaEscandallo> = dao.linesOf(formatoId).map { it.aDominio() }

    override suspend fun todos(): Map<String, List<LineaEscandallo>> = dao.all().porFormato()

    override suspend fun guardar(formatoId: String, lineas: List<LineaEscandallo>) =
        dao.replace(formatoId, lineas.map { RecipeLineEntity(formatoId, it.productoStockId, it.cantidad.value, it.rendimientoMilli.toLong()) })

    override suspend fun formatosQueUsan(productoStockId: String): List<String> = dao.formatsUsing(productoStockId)

    override fun observar(): Flow<Map<String, List<LineaEscandallo>>> = dao.observeAll().map { it.porFormato() }
}
