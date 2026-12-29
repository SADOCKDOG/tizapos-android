package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.inventario.DetalleMovimiento
import es.laterraza.tpv.application.inventario.ProductoConExistencias
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.StockCostStep
import es.laterraza.tpv.data.db.StockDao
import es.laterraza.tpv.data.db.StockMovementDetailEntity
import es.laterraza.tpv.data.db.StockMovementEntity
import es.laterraza.tpv.data.db.StockProductEntity
import es.laterraza.tpv.domain.inventario.EstadoCoste
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.costeActual
import es.laterraza.tpv.domain.inventario.tras
import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.map

private fun StockProductEntity.aDominio() = ProductoStock(
    id = id,
    nombre = name,
    unidad = UnidadStock.valueOf(unit),
    coste = Cents(costCents),
    minimo = minMilli?.let(::Milesimas),
    activo = isActive,
    creadoTs = createdTs,
    familiaId = familyId,
    // Un nombre desconocido se lee como materia prima.
    tipo = TipoArticulo.entries.firstOrNull { it.name == kind } ?: TipoArticulo.MATERIA_PRIMA,
    proveedorId = supplierId,
    ubicacionId = locationId,
)

private fun ProductoStock.aEntidad() = StockProductEntity(
    id = id,
    name = nombre,
    unit = unidad.name,
    costCents = coste.value,
    minMilli = minimo?.value,
    isActive = activo,
    createdTs = creadoTs,
    familyId = familiaId,
    kind = tipo.name,
    supplierId = proveedorId,
    locationId = ubicacionId,
)

private fun StockMovementEntity.aDominio() = MovimientoStock(
    id = id,
    productoId = productId,
    ts = ts,
    jornada = LocalDate.parse(businessDate),
    tipo = TipoMovimientoStock.valueOf(kind),
    cantidad = Milesimas(qtyMilli),
    costeUnitario = unitCostCents?.let(::Cents),
    // `reason` es un motivo de corrección o de merma según el tipo; uno que no se conozca se lee como null.
    motivo = reason.takeIf { kind == TipoMovimientoStock.CORRECCION.name }
        ?.let { r -> MotivoCorreccionStock.entries.firstOrNull { it.name == r } },
    nota = note,
    porId = byId,
    ventaId = saleId,
    motivoMerma = reason.takeIf { kind == TipoMovimientoStock.MERMA.name }
        ?.let { r -> MotivoMermaStock.entries.firstOrNull { it.name == r } },
    recuentoId = countId,
    motivoAnulacionId = voidReasonId,
    cuentaId = orderId,
)

private fun MovimientoStock.aEntidad() = StockMovementEntity(
    id = id,
    productId = productoId,
    ts = ts,
    businessDate = jornada.toString(),
    kind = tipo.name,
    qtyMilli = cantidad.value,
    unitCostCents = costeUnitario?.value,
    reason = motivo?.name ?: motivoMerma?.name,
    note = nota,
    byId = porId,
    saleId = ventaId,
    countId = recuentoId,
    voidReasonId = motivoAnulacionId,
    orderId = cuentaId,
)

private fun StockMovementDetailEntity.aDominio() =
    DetalleMovimiento(id, movementId, stockProductId, Milesimas(qtyMilli), unitCostCents?.let(::Cents))

/** La venta, la línea de pedido y el formato quedan vacíos: un lote elaborado no sale de ninguno. */
private fun DetalleMovimiento.aEntidad() = StockMovementDetailEntity(
    id = id,
    movementId = movimientoId,
    saleLineId = null,
    orderLineId = null,
    formatId = null,
    stockProductId = productoId,
    qtyMilli = cantidad.value,
    unitCostCents = costeUnitario?.value,
)

/**
 * Repositorio Room de los productos de stock y su libro (versión 13; la venta de cada movimiento, de la 14; mermas y recuentos, de la 15). Los enumerados se guardan por nombre.
 * Cambiar un producto no toca su unidad ni su alta; el libro solo recibe inserciones. Las existencias se suman
 * en SQL. Las transacciones las abre el caso de uso.
 */
class RoomStockRepository @Inject constructor(db: PosDatabase) : StockRepository {
    private val productos = db.stock()
    private val libro = db.stockMovements()
    private val detalles = db.stockMovementDetails()

    /** Se emite al empezar y cuando cambia un producto o el libro, que [observar] lee en dos consultas. */
    private val cambios = db.invalidationTracker.createFlow("stock_products", "stock_movements").conflate()

    override suspend fun insertar(p: ProductoStock) = productos.insertProduct(p.aEntidad())

    override suspend fun actualizar(p: ProductoStock) =
        productos.updateProduct(
            p.id, p.nombre, p.coste.value, p.minimo?.value, p.activo, p.familiaId, p.tipo.name, p.proveedorId, p.ubicacionId,
        )

    override suspend fun producto(id: String): ProductoStock? = productos.product(id)?.aDominio()

    override suspend fun todos(): List<ProductoStock> = productos.products().map { it.aDominio() }

    override suspend fun insertarMovimiento(m: MovimientoStock) = libro.insertMovement(m.aEntidad())

    override suspend fun movimientos(productoId: String, limite: Int, antesDe: MovimientoStock?): List<MovimientoStock> =
        (if (antesDe == null) libro.firstPage(productoId, limite) else libro.pageBefore(productoId, antesDe.ts, antesDe.id, limite))
            .map { it.aDominio() }

    override suspend fun existencias(productoId: String): Milesimas = Milesimas(libro.stockOf(productoId))

    override suspend fun costeActual(productoId: String): Cents? =
        productos.product(productoId)?.let { costeActual(estadoCoste(productoId), Cents(it.costCents)) }

    override suspend fun estadoCoste(productoId: String): EstadoCoste = estadoDe(productos.costStepsOf(productoId))

    override fun observar(): Flow<List<ProductoConExistencias>> =
        cambios.map {
            // Sin transacción, para no hacer esperar a un cobro: las existencias y la media salen de una sola consulta,
            // y si se guarda algo entre las dos, `cambios` vuelve a emitir.
            val filas = productos.products()
            val pasos = productos.costSteps().groupBy { it.productId }
            filas.map { f ->
                val p = f.aDominio()
                val estado = estadoDe(pasos[p.id].orEmpty())
                ProductoConExistencias(p, estado.existencias, costeActual(estado, p.coste), estado.medio?.takeIf { estado.existencias.value > 0 })
            }
        }

    /**
     * El estado de un producto a partir de lo que leen [StockDao.costSteps] y [StockDao.costStepsOf]. Con un tipo de
     * movimiento desconocido (una copia de una versión posterior) la media no se sabe: si lanzara, no habría carta.
     */
    private fun estadoDe(pasos: List<StockCostStep>): EstadoCoste {
        val ultimo = pasos.lastOrNull() ?: return EstadoCoste.VACIO
        val existencias = Milesimas(ultimo.stockMilli)
        val medio = pasos.fold(EstadoCoste.VACIO.medio) { medio, p ->
            val tipo = TipoMovimientoStock.entries.firstOrNull { it.name == p.kind } ?: return EstadoCoste(existencias, null)
            EstadoCoste(Milesimas(p.beforeMilli), medio).tras(tipo, Milesimas(p.qtyMilli), p.unitCostCents?.let(::Cents)).medio
        }
        return EstadoCoste(existencias, medio)
    }

    override suspend fun mermas(desde: LocalDate, hasta: LocalDate): List<MovimientoStock> =
        libro.wasteBetween(desde.toString(), hasta.toString()).map { it.aDominio() }

    /** En tandas, para no pasar del límite de variables de SQLite con un almacén grande. */
    override suspend fun ultimoMovimientoTs(productoIds: Collection<String>): Map<String, Long> =
        productoIds.distinct().chunked(TANDA).flatMap { libro.lastTsOf(it) }.associate { it.productId to it.lastTs }

    override suspend fun insertarDetalles(detalles: List<DetalleMovimiento>) = this.detalles.insertDetails(detalles.map { it.aEntidad() })

    /** En tandas, como [ultimoMovimientoTs]; los de un movimiento van siempre en la misma, y así no pierden su orden. */
    override suspend fun detalles(movimientoIds: Collection<String>): Map<String, List<DetalleMovimiento>> =
        movimientoIds.distinct().chunked(TANDA).flatMap { detalles.detailsOf(it) }.map { it.aDominio() }.groupBy { it.movimientoId }

    override suspend fun ultimoLote(productoId: String): MovimientoStock? = detalles.lastBatch(productoId)?.aDominio()

    private companion object {
        const val TANDA = 500
    }
}
