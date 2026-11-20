package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.domain.inventario.EstadoRecuento
import es.laterraza.tpv.domain.inventario.LineaRecuento
import es.laterraza.tpv.domain.inventario.Recuento

/**
 * Puerto de los recuentos del almacén y sus líneas. Lo implementa `data/repo`. Las transacciones las abre el caso
 * de uso, no el repositorio.
 *
 * Un recuento nace `ABIERTO` y se cierra una sola vez, `CONFIRMADO` o `DESCARTADO`; cerrado, ya no cambia ni él ni
 * sus líneas.
 */
interface RecuentosRepository {
    /** El recuento que está `ABIERTO`, si lo hay. */
    suspend fun abierto(): Recuento?

    suspend fun insertar(r: Recuento)

    /**
     * Cierra el recuento [id] como [estado] a las [ts], por [porId], solo si sigue `ABIERTO`. Devuelve si cambió: `false`
     * si ya estaba cerrado o no existe.
     */
    suspend fun cerrar(id: String, estado: EstadoRecuento, ts: Long, porId: String): Boolean

    /** Las líneas del recuento [recuentoId], por producto. */
    suspend fun lineas(recuentoId: String): List<LineaRecuento>

    /** Guarda la línea (alta o sobrescritura) solo si su recuento está `ABIERTO`; si no, no cambia nada. */
    suspend fun guardarLinea(l: LineaRecuento)

    /** Los recuentos `CONFIRMADO`, del cerrado más reciente al más antiguo. */
    suspend fun confirmados(): List<Recuento>

    suspend fun recuento(id: String): Recuento?
}
