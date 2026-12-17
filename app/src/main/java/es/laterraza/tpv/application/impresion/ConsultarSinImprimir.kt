package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.domain.impresion.DatosJustificante
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.numeroJustificante
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.ruta
import es.laterraza.tpv.domain.impresion.tituloCuenta
import javax.inject.Inject

private const val HORA_MS = 3_600_000L

/** Una fila de «Sin imprimir»: el trabajo, la impresora por la que debía salir y qué era. */
data class SinImprimir(val trabajo: TrabajoImpresion, val impresoraId: String?, val que: String)

/** Lo que no salió hoy (§7): solo el día en curso, para reimprimirlo o abrir el cajón con la llave. */
class ConsultarSinImprimir @Inject constructor(
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val catalogo: CatalogRepository,
    private val ajustes: AjustesRepository,
    private val cuentas: OrderRepository,
    private val ventas: SaleRepository,
    private val reloj: Clock,
) {
    /** Los fallidos creados hoy, por hora de creación. */
    suspend fun delDia(): List<TrabajoImpresion> {
        val desde = reloj.inicioDelDia(reloj.ahora())
        // 26 h pasan del día siguiente aunque el día tenga 25 (cambio de hora).
        val hasta = reloj.inicioDelDia(desde + 26 * HORA_MS)
        return trabajos.fallidosEntre(desde, hasta)
    }

    /** Por id de trabajo, la impresora por la que sale (o salía) ahora; null si no hay ninguna. */
    suspend fun impresoraDe(lista: List<TrabajoImpresion>, caidas: Set<String> = emptySet()): Map<String, String?> {
        if (lista.isEmpty()) return emptyMap()
        val todas = impresoras.todas()
        val puestos = catalogo.puestos()
        val cajaId = ajustes.valor(Ajuste.IMPRESORA_CAJA)
        return lista.associate { it.id to ruta(it, todas, puestos, cajaId, caidas)?.impresora?.id }
    }

    suspend fun describir(lista: List<TrabajoImpresion>): List<SinImprimir> {
        val donde = impresoraDe(lista)
        return lista.map { SinImprimir(it, donde[it.id], que(it)) }
    }

    private suspend fun que(t: TrabajoImpresion): String = when (t.tipo) {
        TipoTrabajo.COMANDA, TipoTrabajo.ANULACION -> {
            val tipo = if (t.tipo == TipoTrabajo.ANULACION) "Anulación" else "Comanda"
            val d = trabajos.datosComanda(t.origenId)
            if (d == null) {
                tipo
            } else {
                val sitio = when {
                    d.mesa != null -> "Mesa ${d.mesa}"
                    d.etiqueta != null -> "Barra · ${d.etiqueta}"
                    else -> "Barra"
                }
                "$tipo · $sitio · ${d.puesto}"
            }
        }
        TipoTrabajo.TICKET -> ventas.venta(t.origenId)?.let { "Ticket ${it.ticket}" + if (t.esCopia) " (copia)" else "" } ?: "Ticket"
        TipoTrabajo.PRECUENTA -> cuentas.cuenta(t.origenId)?.let { "Precuenta · ${tituloCuenta(it)}" } ?: "Precuenta"
        TipoTrabajo.CAJON -> "Cajón"
        TipoTrabajo.PRUEBA -> "Prueba"
        TipoTrabajo.INFORME_X -> "Informe X"
        TipoTrabajo.CIERRE -> "Cierre de caja"
        TipoTrabajo.FICHAJES -> "Fichajes"
        TipoTrabajo.DETALLE_FIADO -> "Detalle de la deuda"
        TipoTrabajo.JUSTIFICANTE -> DatosJustificante.leer(t.textoExtra)
            ?.let { "Justificante ${numeroJustificante(it.numero)}" + if (t.esCopia) " (copia)" else "" } ?: "Justificante"
    }
}
