package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.ErrorElaboracion
import es.laterraza.tpv.domain.inventario.ErrorStock
import es.laterraza.tpv.domain.inventario.Gasto
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.costeLote
import es.laterraza.tpv.domain.inventario.erroresElaboracion
import es.laterraza.tpv.domain.inventario.ultimaCompraTras
import es.laterraza.tpv.domain.money.Cents
import javax.inject.Inject

/** El campo de la pantalla de un producto gastado. */
private fun campoGasto(productoId: String) = "gasto-$productoId"

/** Los errores de un lote de [p], cada uno en su campo: «salen», «gastos» o «gasto-<id>». [productos], los gastados por id. */
private fun erroresDeLote(
    p: ProductoStock, salen: Milesimas, gastos: List<Gasto>, productos: Map<String, ProductoStock>,
): List<ErrorCampo> = buildList {
    for (error in erroresElaboracion(p.id, salen, gastos)) when (error) {
        ErrorElaboracion.CANTIDAD -> {
            if (salen.value <= 0) add(ErrorCampo("salen", error.mensaje))
            gastos.filter { it.cantidad.value <= 0 }.forEach {
                anadir(if (it.cantidad.value == 0L) ErrorStock.CantidadCero else ErrorStock.CantidadNoValida, campoGasto(it.productoId))
            }
        }
        ErrorElaboracion.SIN_GASTOS -> add(ErrorCampo("gastos", error.mensaje))
        ErrorElaboracion.A_SI_MISMO -> add(ErrorCampo(campoGasto(p.id), error.mensaje))
        ErrorElaboracion.REPETIDO -> gastos.groupBy { it.productoId }.filterValues { it.size > 1 }.keys
            .forEach { add(ErrorCampo(campoGasto(it), error.mensaje)) }
    }
    if (salen.value > 0 && conDecimalesEnUd(salen, p.unidad)) anadir(ErrorStock.CantidadNoValida, "salen")
    for (g in gastos) {
        val gastado = productos.getValue(g.productoId)
        if (g.cantidad.value > 0 && conDecimalesEnUd(g.cantidad, gastado.unidad)) anadir(ErrorStock.CantidadNoValida, campoGasto(g.productoId))
    }
    productos.values.filter { !it.activo }.forEach { add(ErrorCampo(campoGasto(it.id), "«${it.nombre}» está dado de baja.")) }
}

/**
 * Apunta un lote de una elaboración propia: un `PRODUCCION` en negativo por cada producto gastado, con su coste de ahora
 * y el nombre de lo elaborado en la nota, y uno en positivo con lo que ha salido, su coste ([costeLote]) y la nota
 * escrita. De este cuelga un detalle por gasto, en negativo: es lo que se recuerda para el siguiente lote.
 *
 * Con coste, el lote hace media como una compra (ver [fijarCosteDeLoQueHay]) y pasa a ser el último; si a algo le falta
 * el suyo, se apunta a 0 y no cambia ninguno de los dos. La falta de existencias no lo impide: quedan en negativo.
 * Devuelve el id del movimiento positivo.
 */
class Elaborar @Inject constructor(
    private val tx: Transaccion,
    private val stock: StockRepository,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(productoId: String, salen: Milesimas, gastos: List<Gasto>, nota: String?): String = tx.ejecutar {
        val p = stock.paraGestion(sesion, productoId)
        p.exigirActivo(que = "elaboraciones")
        if (p.tipo != TipoArticulo.ELABORACION_PROPIA) {
            throw ErrorCuenta.TransicionInvalida("«${p.nombre}» no es una elaboración propia")
        }
        val gastados = gastos.map { it.productoId }.distinct()
            .associateWith { stock.producto(it) ?: throw ErrorCuenta.NoEncontrado("ese producto de stock") }
        lanzarSiHay(erroresDeLote(p, salen, gastos, gastados))

        val costes = gastados.mapValues { (id, _) -> stock.costeParaApuntar(id) }
        val coste = costeLote(gastos, costes::getValue, salen)
        val actor = sesion.actor()
        val ahora = reloj.ahora()
        val dia = jornada.de(ahora)
        val ts = if (coste.isPositive()) stock.fijarCosteDeLoQueHay(p, ahora, dia, actor.empleadoId, ids) else ahora

        fun movimiento(producto: String, cantidad: Milesimas, costeUnitario: Cents, texto: String?) = MovimientoStock(
            ids.nuevo(), producto, ts, dia, TipoMovimientoStock.PRODUCCION, cantidad, costeUnitario,
            motivo = null, nota = texto, porId = actor.empleadoId,
        )
        for (g in gastos) {
            stock.insertarMovimiento(movimiento(g.productoId, Milesimas(-g.cantidad.value), costes.getValue(g.productoId), p.nombre))
        }
        val lote = movimiento(p.id, salen, coste, notaLimpia(nota))
        stock.insertarMovimiento(lote)
        stock.insertarDetalles(
            gastos.map { DetalleMovimiento(ids.nuevo(), lote.id, it.productoId, Milesimas(-it.cantidad.value), costes.getValue(it.productoId)) },
        )
        val ultimoCoste = ultimaCompraTras(coste, anterior = p.coste)
        if (p.coste != ultimoCoste) stock.actualizar(p.copy(coste = ultimoCoste))
        val datos = datosDe(lote, p.unidad) + ("gastos" to datosEscandallo(gastos.map { LineaEscandallo(it.productoId, it.cantidad) }))
        auditoria.registrar(nuevoEvento(ids, ahora, actor, TipoEvento.STOCK_ELABORACION, TipoEntidad.PRODUCTO_STOCK, p.id, datos))
        lote.id
    }
}

/**
 * Lo que llevó el último lote, para repetirlo: cuánto salió y lo que se gastó, en el orden en que se apuntó. Lo que está
 * de baja no va en [gastos], porque no se puede gastar: [deBaja] trae sus nombres, para decirlo.
 */
data class LoteAnterior(val salen: Milesimas, val gastos: List<Gasto>, val deBaja: List<String>)

/** Lo que se sabe de los lotes de una elaboración propia, para la pantalla. Solo lee. */
class ConsultarElaboracion @Inject constructor(private val stock: StockRepository) {
    /** El último lote de [productoId]; null si aún no se ha apuntado ninguno. */
    suspend fun ultimo(productoId: String): LoteAnterior? {
        val lote = stock.ultimoLote(productoId) ?: return null
        val gastados = stock.detalles(listOf(lote.id))[lote.id].orEmpty().mapNotNull { d -> stock.producto(d.productoId)?.let { d to it } }
        val (activos, deBaja) = gastados.partition { (_, producto) -> producto.activo }
        return LoteAnterior(
            lote.cantidad,
            activos.map { (d, _) -> Gasto(d.productoId, Milesimas(-d.cantidad.value)) },
            deBaja.map { (_, producto) -> producto.nombre },
        )
    }
}
