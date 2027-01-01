package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.PlatoGestion
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.csv
import es.laterraza.tpv.application.guardarCsv
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.application.personal.GuardarDescarga
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.domain.carta.euros
import es.laterraza.tpv.domain.inventario.textoNumero
import es.laterraza.tpv.domain.inventario.textoRendimiento
import javax.inject.Inject

private const val CABECERA_CARTA =
    "Familia;Producto;Formato;Precio;IVA;Puesto;Pase;Estado;Producto de inventario;Cantidad;Unidad;Coste por unidad;Rendimiento;" +
        "Descripción;Fuera de carta;Alérgenos revisados;Se ve en la web"

/** Lo que llevan en las columnas del inventario los formatos sin referencia. */
private val SIN_INVENTARIO = List(5) { "" }

/**
 * Exportar la carta a CSV: lo que está a la venta, con una fila por cada producto de inventario de cada formato, o una
 * sola si no tiene referencia. Las cuatro últimas columnas van vacías con el valor de fábrica. Solo el encargado.
 */
class ExportarCarta @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val escandallos: EscandallosRepository,
    private val stock: StockRepository,
    private val jornada: JornadaDeNegocio,
    private val descargas: GuardarDescarga,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    /**
     * Guarda el CSV en Descargas y devuelve el nombre final. Como en `ExportarFichajes`: se lee en una transacción, el
     * fichero se escribe fuera de ella y el evento va después; si no se puede guardar, no queda ninguno.
     */
    suspend fun guardarCsv(): String {
        exigirEncargado(sesion, "exportar la carta")
        // Quien exporta es quien lo pide: la sesión puede cerrarse mientras se escribe el fichero.
        val actor = sesion.actor()
        val (nombre, bytes) = tx.ejecutar { "carta_${jornada.hoy()}.csv" to csv(CABECERA_CARTA, filas()) }
        val final = descargas.guardarCsv(nombre, bytes)
        val ts = reloj.ahora()
        tx.ejecutar {
            auditoria.registrar(
                nuevoEvento(ids, ts, actor, TipoEvento.CARTA_EXPORTADA, TipoEntidad.PRODUCTO, "*", mapOf("fichero" to final)),
            )
        }
        return final
    }

    private suspend fun filas(): List<List<String>> {
        val carta = gestion.carta()
        val referencias = escandallos.todos()
        // También los de baja: uno que siga en una referencia sale con su nombre.
        val inventario = stock.todos().associateBy { it.id }
        val costes = referencias.values.flatten().map { it.productoStockId }.distinct().associateWith { stock.costeActual(it) }
        val puestos = carta.puestos.associate { it.id to it.nombre }
        val pases = carta.pases.associate { it.id to it.nombre }
        // Con [PlatoGestion.formatosDeBaja] los formatos que trae el producto son los de baja.
        val porFamilia = carta.platos.filter { it.activo && !it.formatosDeBaja }.map { it.producto }.groupBy { it.familiaId }
        return carta.familias.map { it.familia }.sortedBy { it.orden }.flatMap { familia ->
            porFamilia[familia.id].orEmpty().sortedBy { it.orden }.flatMap { p ->
                p.formatos.sortedBy { it.orden }.flatMap { f ->
                    val venta = listOf(
                        familia.nombre, p.nombre, f.nombre, euros(f.precio), p.iva.percent.toString(),
                        puestos[p.puestoId].orEmpty(), pases[p.paseId].orEmpty(),
                    )
                    val deLaWeb = listOf(
                        p.descripcion, if (p.fueraDeCarta) "Sí" else "", if (p.alergenosRevisados) "Sí" else "",
                        if (familia.enWeb) "" else "No",
                    )
                    val referencia = referencias[f.id].orEmpty()
                    if (referencia.isEmpty()) {
                        listOf(venta + "Sin referencia" + SIN_INVENTARIO + deLaWeb)
                    } else {
                        referencia.map { l ->
                            val s = inventario[l.productoStockId]
                            venta + "Con referencia" + listOf(
                                s?.nombre ?: l.productoStockId, textoNumero(l.cantidad), s?.unidad?.texto.orEmpty(),
                                // A 0 también se escribe: dice que falta el coste.
                                costes[l.productoStockId]?.let(::euros).orEmpty(),
                                textoRendimiento(l.rendimientoMilli),
                            ) + deLaWeb
                        }
                    }
                }
            }
        }
    }
}
