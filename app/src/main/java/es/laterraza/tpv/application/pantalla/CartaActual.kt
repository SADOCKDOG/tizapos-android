package es.laterraza.tpv.application.pantalla

import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OfertasRepository
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** La carta vigente en este momento, para la comandera (en la tablet la calcula `PuertoCuentaLocal`). */
class CartaActual @Inject constructor(
    private val catalogo: CatalogRepository,
    private val calendario: CalendarioRepository,
    private val agotados: AgotadosRepository,
    private val ofertas: OfertasRepository,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    suspend fun ahora(): CartaVigente {
        val t = reloj.ahora()
        val vigentes = agotados.observarVigentes(t).first().filter { it.vigente(t) }.map { it.productoId }.toSet()
        val ofrecidos = ofertas.observarVigentes(t).first().filter { it.vigente(t) }.map { it.productoId }.toSet()
        return cartaVigente(catalogo.observarCarta().first(), calendario.calendario().enCurso(t, zona), catalogo.puestos(), vigentes, ofrecidos, puedeMarcar = false)
    }
}
