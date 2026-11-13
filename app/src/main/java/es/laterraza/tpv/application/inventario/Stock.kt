package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import kotlinx.coroutines.flow.Flow

/** Un producto de stock con sus existencias: la suma, con signo, de su libro. */
data class ProductoConExistencias(val producto: ProductoStock, val existencias: Milesimas)

/**
 * Puerto de los productos de stock y su libro de movimientos. Lo implementa `data/repo`, en memoria en las
 * pruebas: así `application/` no sabe nada de Room.
 *
 * El libro solo admite inserciones: un error se corrige con otro movimiento, nunca editando ni borrando uno
 * anterior. No hay columna de existencias: se calculan sumando el libro. Las transacciones las abre el caso de
 * uso, no el repositorio.
 */
interface StockRepository {
    suspend fun insertar(p: ProductoStock)

    /** Nombre, coste, mínimo y activo. La unidad no se cambia. */
    suspend fun actualizar(p: ProductoStock)

    suspend fun producto(id: String): ProductoStock?

    /** Todos los productos, también los de baja. */
    suspend fun todos(): List<ProductoStock>

    suspend fun insertarMovimiento(m: MovimientoStock)

    /** El libro de un producto, del más reciente al más antiguo. */
    suspend fun movimientos(productoId: String): List<MovimientoStock>

    /** La suma, con signo, del libro del producto; 0 si no tiene movimientos. */
    suspend fun existencias(productoId: String): Milesimas

    /** Todos los productos con sus existencias (suma en SQL); se reemite al cambiar productos o movimientos. */
    fun observar(): Flow<List<ProductoConExistencias>>
}
