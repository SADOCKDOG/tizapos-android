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
import es.laterraza.tpv.domain.inventario.EstadoCoste
import es.laterraza.tpv.domain.inventario.Gasto
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.costeLote
import es.laterraza.tpv.domain.inventario.erroresElaboracion
import es.laterraza.tpv.domain.inventario.estadoCoste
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
}.distinct()   // Un producto repetido daría dos veces el mismo.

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
        // Solo de lo elaborado: su libro puede ir por delante del reloj y lo gastado, que tiene el suyo, no.
        val tsLote = if (coste.isPositive()) stock.fijarCosteDeLoQueHay(p, ahora, dia, actor.empleadoId, ids) else ahora

        fun movimiento(producto: String, ts: Long, cantidad: Milesimas, costeUnitario: Cents, texto: String?) = MovimientoStock(
            ids.nuevo(), producto, ts, dia, TipoMovimientoStock.PRODUCCION, cantidad, costeUnitario,
            motivo = null, nota = texto, porId = actor.empleadoId,
        )
        for (g in gastos) {
            stock.insertarMovimiento(movimiento(g.productoId, ahora, Milesimas(-g.cantidad.value), costes.getValue(g.productoId), p.nombre))
        }
        val lote = movimiento(p.id, tsLote, salen, coste, notaLimpia(nota))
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

/**
 * El lote de [productoId] que se puede deshacer: el último, si detrás no hay ningún otro movimiento suyo. Tampoco un
 * `COSTE`, que cambió la media que dejó el lote; el que se fija antes de él (ver [fijarCosteDeLoQueHay]) no estorba.
 */
private suspend fun StockRepository.loteQueSePuedeDeshacer(productoId: String): MovimientoStock? {
    val ultimo = movimientos(productoId, limite = 1, antesDe = null).firstOrNull() ?: return null
    return ultimoLote(productoId)?.takeIf { it.id == ultimo.id }
}

/**
 * El coste que dejó como último lo que hay en [anteriores], un libro del más reciente al más antiguo: el de la última
 * compra, lote o coste puesto (0 si se quitó a mano); null si no hay ninguno. No cuentan los lotes deshechos ni lo que volvió al deshacer otro.
 */
private suspend fun StockRepository.ultimoCosteEn(anteriores: List<MovimientoStock>): Cents? {
    val conDetalles = detalles(anteriores.filter { it.tipo == TipoMovimientoStock.PRODUCCION }.map { it.id }).keys
    var deshechos = 0
    for (m in anteriores) {
        val loFija = when (m.tipo) {
            TipoMovimientoStock.INICIAL, TipoMovimientoStock.ENTRADA, TipoMovimientoStock.COSTE -> true
            // Con detalles, en negativo es lo que deshace un lote, y en positivo, un lote; sin ellos, algo gastado o devuelto.
            TipoMovimientoStock.PRODUCCION -> when {
                m.id !in conDetalles -> false
                m.cantidad.value < 0 -> { deshechos++; false }
                deshechos > 0 -> { deshechos--; false }
                else -> true
            }
            else -> false
        }
        // Un coste puesto a 0 a mano dice que no se sabe: no se sigue buscando uno más antiguo.
        if (loFija && (m.tipo == TipoMovimientoStock.COSTE || m.costeUnitario?.isPositive() == true)) return m.costeUnitario
    }
    return null
}

/**
 * Deshace el último lote de una elaboración propia si no se ha movido después, con los movimientos contrarios: el libro
 * no se borra. Lo gastado vuelve con el coste con el que salió, aunque esté de baja.
 *
 * Lo elaborado sale con la media que había antes del lote, porque una salida deja como media el coste que guarda; si no
 * se sabía, con 0. De este movimiento cuelga lo que vuelve, en positivo; de los demás, nada, para que no pasen por lotes.
 * El último coste vuelve al de antes según el libro; si no lo dice, queda a 0: el del lote deshecho daría un margen falso.
 *
 * Si había existencias sin coste conocido y el lote les puso el suyo, un `COSTE` a 0 lo quita, y el último coste vuelve a 0:
 * de haberse sabido, se habría fijado antes del lote (ver [fijarCosteDeLoQueHay]).
 */
class DeshacerLote @Inject constructor(
    private val tx: Transaccion,
    private val stock: StockRepository,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(productoId: String): Unit = tx.ejecutar {
        val p = stock.paraGestion(sesion, productoId)
        p.exigirActivo(que = "elaboraciones")
        val lote = stock.loteQueSePuedeDeshacer(p.id) ?: throw ErrorCuenta.TransicionInvalida(
            "«${p.nombre}» no tiene un lote que se pueda deshacer: solo se puede con el último y si no ha cambiado nada después. " +
                "Usa «Corrección» para ajustar las existencias",
        )
        val gastado = stock.detalles(listOf(lote.id)).getValue(lote.id)
        val anteriores = stock.movimientos(p.id, limite = Int.MAX_VALUE, antesDe = lote)
        val estadoAntes = estadoCoste(EstadoCoste.VACIO, anteriores.asReversed())
        val conCoste = lote.costeUnitario?.isPositive() == true
        val noSeSabia = conCoste && estadoAntes.existencias.value > 0 && estadoAntes.medio == null

        val actor = sesion.actor()
        val ahora = reloj.ahora()
        val dia = jornada.de(ahora)
        // Cada contrario, detrás de lo último de su producto, aunque el reloj no haya avanzado desde el lote.
        val ultimos = stock.ultimoMovimientoTs(gastado.map { it.productoId } + p.id)
        fun movimiento(producto: String, cantidad: Milesimas, costeUnitario: Cents?, texto: String?) = MovimientoStock(
            ids.nuevo(), producto, maxOf(ahora, ultimos.getValue(producto) + 1), dia, TipoMovimientoStock.PRODUCCION, cantidad,
            costeUnitario, motivo = null, nota = texto, porId = actor.empleadoId,
        )
        for (d in gastado) {
            stock.insertarMovimiento(movimiento(d.productoId, Milesimas(-d.cantidad.value), d.costeUnitario, p.nombre))
        }
        val contrario = movimiento(p.id, Milesimas(-lote.cantidad.value), estadoAntes.medio ?: Cents.ZERO, null)
        stock.insertarMovimiento(contrario)
        stock.insertarDetalles(
            gastado.map { it.copy(id = ids.nuevo(), movimientoId = contrario.id, cantidad = Milesimas(-it.cantidad.value)) },
        )
        if (noSeSabia) {
            stock.insertarMovimiento(
                contrario.copy(
                    id = ids.nuevo(), ts = contrario.ts + 1, tipo = TipoMovimientoStock.COSTE, cantidad = Milesimas.CERO, costeUnitario = Cents.ZERO,
                ),
            )
        }
        // Si el último coste no es el del lote, o el lote no lo tenía, lo puso alguien a mano: no se toca.
        if (conCoste && p.coste == lote.costeUnitario) {
            val costeAntes = if (noSeSabia) Cents.ZERO else stock.ultimoCosteEn(anteriores) ?: Cents.ZERO
            if (costeAntes != p.coste) stock.actualizar(p.copy(coste = costeAntes))
        }
        val gastos = gastado.map { LineaEscandallo(it.productoId, Milesimas(-it.cantidad.value)) }
        val datos = datosDe(lote.copy(id = contrario.id), p.unidad) + ("gastos" to datosEscandallo(gastos))
        auditoria.registrar(nuevoEvento(ids, ahora, actor, TipoEvento.STOCK_ELABORACION_DESHECHA, TipoEntidad.PRODUCTO_STOCK, p.id, datos))
    }
}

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

    /** Si [DeshacerLote] puede con el último lote: lo hay y el producto no se ha movido ni ha cambiado de coste después. */
    suspend fun sePuedeDeshacer(productoId: String): Boolean = stock.loteQueSePuedeDeshacer(productoId) != null
}
