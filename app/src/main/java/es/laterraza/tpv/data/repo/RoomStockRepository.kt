package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.inventario.ProductoConExistencias
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.StockMovementEntity
import es.laterraza.tpv.data.db.StockProductEntity
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private fun StockProductEntity.aDominio() = ProductoStock(
    id = id,
    nombre = name,
    unidad = UnidadStock.valueOf(unit),
    coste = Cents(costCents),
    minimo = minMilli?.let(::Milesimas),
    activo = isActive,
    creadoTs = createdTs,
)

private fun ProductoStock.aEntidad() = StockProductEntity(
    id = id,
    name = nombre,
    unit = unidad.name,
    costCents = coste.value,
    minMilli = minimo?.value,
    isActive = activo,
    createdTs = creadoTs,
)

private fun StockMovementEntity.aDominio() = MovimientoStock(
    id = id,
    productoId = productId,
    ts = ts,
    jornada = LocalDate.parse(businessDate),
    tipo = TipoMovimientoStock.valueOf(kind),
    cantidad = Milesimas(qtyMilli),
    costeUnitario = unitCostCents?.let(::Cents),
    motivo = reason?.let(MotivoCorreccionStock::valueOf),
    nota = note,
    porId = byId,
    ventaId = saleId,
)

private fun MovimientoStock.aEntidad() = StockMovementEntity(
    id = id,
    productId = productoId,
    ts = ts,
    businessDate = jornada.toString(),
    kind = tipo.name,
    qtyMilli = cantidad.value,
    unitCostCents = costeUnitario?.value,
    reason = motivo?.name,
    note = nota,
    byId = porId,
    saleId = ventaId,
)

/**
 * Repositorio Room de los productos de stock y su libro (versión 13; la venta de cada movimiento, de la 14). Los enumerados se guardan por nombre.
 * Cambiar un producto no toca su unidad ni su alta; el libro solo recibe inserciones. Las existencias se suman
 * en SQL. Las transacciones las abre el caso de uso.
 */
class RoomStockRepository @Inject constructor(db: PosDatabase) : StockRepository {
    private val productos = db.stock()
    private val libro = db.stockMovements()

    override suspend fun insertar(p: ProductoStock) = productos.insertProduct(p.aEntidad())

    override suspend fun actualizar(p: ProductoStock) =
        productos.updateProduct(p.id, p.nombre, p.coste.value, p.minimo?.value, p.activo)

    override suspend fun producto(id: String): ProductoStock? = productos.product(id)?.aDominio()

    override suspend fun todos(): List<ProductoStock> = productos.products().map { it.aDominio() }

    override suspend fun insertarMovimiento(m: MovimientoStock) = libro.insertMovement(m.aEntidad())

    override suspend fun movimientos(productoId: String): List<MovimientoStock> =
        libro.movements(productoId).map { it.aDominio() }

    override suspend fun movimientos(productoId: String, limite: Int, antesDe: MovimientoStock?): List<MovimientoStock> =
        (if (antesDe == null) libro.firstPage(productoId, limite) else libro.pageBefore(productoId, antesDe.ts, antesDe.id, limite))
            .map { it.aDominio() }

    override suspend fun existencias(productoId: String): Milesimas = Milesimas(libro.stockOf(productoId))

    override fun observar(): Flow<List<ProductoConExistencias>> =
        productos.observeProductsWithStock().map { l ->
            l.map { ProductoConExistencias(it.product.aDominio(), Milesimas(it.stockMilli)) }
        }
}
