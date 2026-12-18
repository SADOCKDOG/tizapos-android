package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.domain.inventario.MaestroStock
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import kotlinx.coroutines.flow.Flow

/**
 * Puerto de los maestros de la clasificación del stock (familias, proveedores y ubicaciones). Nada se borra: una
 * baja es `actualizar` con `activo = false`. Las transacciones las abre el caso de uso.
 */
interface MaestrosStockRepository {
    /** Todos los del tipo, también los dados de baja, por orden y nombre. */
    suspend fun todos(tipo: TipoMaestroStock): List<MaestroStock>

    fun observar(tipo: TipoMaestroStock): Flow<List<MaestroStock>>

    suspend fun insertar(m: MaestroStock)

    /** Nombre, orden y activo; el id y el tipo no cambian. */
    suspend fun actualizar(m: MaestroStock)

    suspend fun maestro(tipo: TipoMaestroStock, id: String): MaestroStock?
}
