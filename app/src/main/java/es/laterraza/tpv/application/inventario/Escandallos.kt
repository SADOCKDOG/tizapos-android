package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.domain.inventario.LineaEscandallo
import kotlinx.coroutines.flow.Flow

/**
 * Puerto de los escandallos: qué productos de stock, y cuánto de cada uno, lleva una unidad de cada formato de la
 * carta. Lo implementa `data/repo`, en memoria en las pruebas.
 *
 * El escandallo es configuración, no un libro: guardarlo sustituye el anterior. Un formato sin líneas no tiene
 * escandallo (coste manual y no descuenta). Las transacciones las abre el caso de uso.
 */
interface EscandallosRepository {
    /** Las líneas del formato, en el orden en que se guardaron; vacía si no tiene escandallo. */
    suspend fun escandallo(formatoId: String): List<LineaEscandallo>

    /** Todos los escandallos, por formato; solo están los formatos que tienen alguno. */
    suspend fun todos(): Map<String, List<LineaEscandallo>>

    /** Sustituye el escandallo entero de un formato (borra sus filas y escribe las nuevas). */
    suspend fun guardar(formatoId: String, lineas: List<LineaEscandallo>)

    /** Formatos cuyo escandallo incluye el producto de stock. */
    suspend fun formatosQueUsan(productoStockId: String): List<String>

    /** Lo mismo que [todos]; se reemite al guardar. */
    fun observar(): Flow<Map<String, List<LineaEscandallo>>>
}
