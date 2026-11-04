package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

/** El estado de las impresoras, el mismo para los chips de la tablet y para los móviles. */
@OptIn(ExperimentalCoroutinesApi::class)
class AvisosImpresion @Inject constructor(
    private val salud: SaludImpresoras,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val catalogo: CatalogRepository,
    private val trabajos: PrintJobRepository,
    private val sinImprimir: ConsultarSinImprimir,
    private val reloj: Clock,
) {

    private class Entrada(
        val salud: Salud,
        val impresoras: List<Impresora>,
        val cajaId: String?,
        val pendientes: List<TrabajoImpresion>,
        val fallidos: List<TrabajoImpresion>,
    )

    /** [minutos] da la hora: al cambiar de día se deja de contar lo de ayer. */
    fun observar(minutos: Flow<Long>): Flow<VistaAvisos> {
        val fallidos = minutos.map { reloj.inicioDelDia(it) }.distinctUntilChanged()
            .flatMapLatest { trabajos.observarFallidosDesde(it) }
        return combine(
            salud.estado, impresoras.observar(), ajustes.observar(Ajuste.IMPRESORA_CAJA), trabajos.observarPendientes(), fallidos,
        ) { s, l, cajaId, p, f -> Entrada(s, l, cajaId, p, f) }
            .mapLatest { x ->
                val donde = sinImprimir.impresoraDe(x.pendientes + x.fallidos, x.salud.caidas)
                avisos(
                    x.impresoras, x.cajaId, catalogo.puestos(), x.salud,
                    x.pendientes.map { it to donde[it.id] }, x.fallidos.map { it to donde[it.id] },
                )
            }
    }
}
