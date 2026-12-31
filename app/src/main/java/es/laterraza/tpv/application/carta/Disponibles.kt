package es.laterraza.tpv.application.carta

import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OfertasRepository
import es.laterraza.tpv.domain.carta.Disponibilidad
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.carta.disponibilidad
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import java.time.ZoneId
import javax.inject.Inject

/**
 * Comprueba, al pedir, que el plato se puede servir ahora. La carta del
 * camarero ya lo filtra; esto es la red por si cambia entre que se ve y se toca.
 * Lo dado de baja ya no llega aquí: `CatalogRepository.producto` no lo devuelve.
 */
class Disponibles @Inject constructor(
    private val catalogo: CatalogRepository,
    private val calendario: CalendarioRepository,
    private val agotados: AgotadosRepository,
    private val ofertas: OfertasRepository,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    suspend fun comprobar(producto: Producto) {
        val ahora = reloj.ahora()
        val franja = calendario.calendario().enCurso(ahora, zona)
        val agotado = if (agotados.vigente(producto.id, ahora) != null) setOf(producto.id) else emptySet()
        val ofrecido = if (ofertas.vigente(producto.id, ahora) != null) setOf(producto.id) else emptySet()
        val d = disponibilidad(producto, activo = true, franja, catalogo.puestos(), agotado, ofrecido)
        if (d is Disponibilidad.NoDisponible) throw ErrorCuenta.NoDisponible(producto.nombre, d.motivo)
    }
}
