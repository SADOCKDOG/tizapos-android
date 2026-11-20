package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.inventario.DiferenciaRecuento
import es.laterraza.tpv.domain.inventario.ErrorStock
import es.laterraza.tpv.domain.inventario.EstadoRecuento
import es.laterraza.tpv.domain.inventario.InformeMermas
import es.laterraza.tpv.domain.inventario.LineaRecuento
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.Recuento
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.diferencias
import es.laterraza.tpv.domain.inventario.informeMermas
import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate
import javax.inject.Inject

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

/*
 * Casos de uso de los recuentos (Gestión › Stock › Recuento). Todos exigen al encargado. Que haya un solo recuento
 * abierto lo garantiza `AbrirRecuento`, dentro de la transacción: el esquema no lo impide. Un recuento cerrado, con
 * sus líneas, ya no cambia: quien lo intenta recibe `ErrorCuenta.TransicionInvalida`; un id que no existe,
 * `ErrorCuenta.NoEncontrado`.
 *
 * El Registro guarda el id del recuento. Al confirmar, «contados» (productos con cantidad), «ajustados» (los de
 * diferencia distinta de 0) y «valor» (el total de la diferencia en céntimos, con signo).
 */

/**
 * Diferencias de un recuento, los productos activos sin contar y el valor total de la diferencia (con signo).
 *
 * [cuentasAbiertas] son las cuentas abiertas con alguna línea viva ya enviada (no anulada ni pendiente). Las ventas
 * restan del almacén al cobrar: lo servido y sin cobrar ya no está, pero el teórico aún lo cuenta. Si se confirma con
 * ellas, el recuento lo resta y, al cobrarlas, la venta lo vuelve a restar. Solo se avisa; no se bloquea.
 */
data class ResumenRecuento(
    val diferencias: List<DiferenciaRecuento>,
    val noContados: List<String>,
    val total: Cents,
    val cuentasAbiertas: Int,
)

private const val QUE_RECUENTO = "hacer recuentos"

private suspend fun RecuentosRepository.paraGestion(sesion: SesionEncargado, id: String): Recuento {
    exigirEncargado(sesion, QUE_RECUENTO)
    return recuento(id) ?: throw ErrorCuenta.NoEncontrado("ese recuento")
}

private fun Recuento.exigirAbierto() {
    if (estado != EstadoRecuento.ABIERTO) throw ErrorCuenta.TransicionInvalida("Ese recuento ya está cerrado")
}

/**
 * Lo contado frente al teórico y al coste de ahora, solo de los productos activos (uno de baja ya no se cuenta ni se
 * ajusta, tenga o no línea). Devuelve el resumen y los productos activos por id.
 */
private suspend fun resumenDe(
    recuentos: RecuentosRepository,
    stock: StockRepository,
    cuentas: OrderRepository,
    recuentoId: String,
): Pair<ResumenRecuento, Map<String, ProductoStock>> {
    val activos = stock.todos().filter { it.activo }
    val porId = activos.associateBy { it.id }
    val contadas = recuentos.lineas(recuentoId).filter { it.productoId in porId && it.contado != null }
    val ids = contadas.map { it.productoId }
    val teoricos = ids.associateWith { stock.existencias(it) }
    val costes = ids.associateWith { porId.getValue(it).coste }
    val diferencias = diferencias(contadas, teoricos, costes, stock.ultimoMovimientoTs(ids))
    val noContados = activos.map { it.id }.filter { it !in ids }
    val abiertas = cuentas.abiertas().count { c -> c.lineasVivas.any { it.estado != EstadoLinea.PENDIENTE } }
    return ResumenRecuento(diferencias, noContados, Cents(diferencias.sumOf { it.valor.value }), abiertas) to porId
}

/** Devuelve el recuento abierto o, si no hay, empieza uno (y solo entonces lo apunta en el Registro). */
class AbrirRecuento @Inject constructor(
    private val tx: Transaccion,
    private val recuentos: RecuentosRepository,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(): Recuento = tx.ejecutar {
        exigirEncargado(sesion, QUE_RECUENTO)
        recuentos.abierto()?.let { return@ejecutar it }
        val actor = sesion.actor()
        val ts = reloj.ahora()
        val nuevo = Recuento(ids.nuevo(), EstadoRecuento.ABIERTO, ts, actor.empleadoId, null, null, jornada.de(ts))
        recuentos.insertar(nuevo)
        auditoria.registrar(
            nuevoEvento(ids, ts, actor, TipoEvento.STOCK_RECUENTO_ABIERTO, TipoEntidad.RECUENTO, nuevo.id, emptyMap()),
        )
        nuevo
    }
}

/**
 * Apunta lo contado de un producto activo en un recuento abierto, con la hora de ahora (volver a escribirla la
 * actualiza). [cantidad] `null` borra lo escrito: el producto vuelve a «no contado». Se admite 0; no un negativo ni,
 * en «ud», decimales.
 */
class AnotarRecuento @Inject constructor(
    private val tx: Transaccion,
    private val recuentos: RecuentosRepository,
    private val stock: StockRepository,
    private val sesion: SesionEncargado,
    private val reloj: Clock,
) {
    suspend operator fun invoke(recuentoId: String, productoId: String, cantidad: Milesimas?): Unit = tx.ejecutar {
        recuentos.paraGestion(sesion, recuentoId).exigirAbierto()
        val p = stock.producto(productoId) ?: throw ErrorCuenta.NoEncontrado("ese producto de stock")
        p.exigirActivo(que = "recuentos")
        if (cantidad != null) {
            lanzarSiHay(
                buildList {
                    if (cantidad.value < 0 || conDecimalesEnUd(cantidad, p.unidad)) anadir(ErrorStock.CantidadNoValida)
                },
            )
        }
        recuentos.guardarLinea(LineaRecuento(recuentoId, productoId, cantidad, if (cantidad == null) null else reloj.ahora()))
    }
}

/** Descarta un recuento abierto: queda `DESCARTADO`, no se borra y no ajusta nada. */
class DescartarRecuento @Inject constructor(
    private val tx: Transaccion,
    private val recuentos: RecuentosRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(recuentoId: String): Unit = tx.ejecutar {
        recuentos.paraGestion(sesion, recuentoId).exigirAbierto()
        val actor = sesion.actor()
        val ts = reloj.ahora()
        if (!recuentos.cerrar(recuentoId, EstadoRecuento.DESCARTADO, ts, actor.empleadoId)) {
            throw ErrorCuenta.TransicionInvalida("Ese recuento ya está cerrado")
        }
        auditoria.registrar(
            nuevoEvento(ids, ts, actor, TipoEvento.STOCK_RECUENTO_DESCARTADO, TipoEntidad.RECUENTO, recuentoId, emptyMap()),
        )
    }
}

/**
 * Lo contado frente a lo que dice el TPV ahora, con su valor al coste de ahora. Solo lee: los productos de baja no
 * entran, y los activos sin cantidad salen aparte, en `noContados`.
 */
class DiferenciasRecuento @Inject constructor(
    private val recuentos: RecuentosRepository,
    private val stock: StockRepository,
    private val cuentas: OrderRepository,
    private val sesion: SesionEncargado,
) {
    suspend operator fun invoke(recuentoId: String): ResumenRecuento {
        recuentos.paraGestion(sesion, recuentoId)
        return resumenDe(recuentos, stock, cuentas, recuentoId).first
    }
}

/**
 * Confirma un recuento abierto, en una sola transacción: recalcula las diferencias con el teórico y el coste de este
 * momento, los guarda en cada línea contada, apunta un `RECUENTO` (con signo, al coste de ahora) por cada diferencia
 * distinta de 0 y cierra el recuento como `CONFIRMADO`. Lo no contado no se ajusta. Si el recuento ya no estaba
 * abierto, falla y no queda nada apuntado.
 */
class ConfirmarRecuento @Inject constructor(
    private val tx: Transaccion,
    private val recuentos: RecuentosRepository,
    private val stock: StockRepository,
    private val cuentas: OrderRepository,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(recuentoId: String): ResumenRecuento = tx.ejecutar {
        recuentos.paraGestion(sesion, recuentoId).exigirAbierto()
        val actor = sesion.actor()
        val ts = reloj.ahora()
        val (resumen, productos) = resumenDe(recuentos, stock, cuentas, recuentoId)
        val lineas = recuentos.lineas(recuentoId).associateBy { it.productoId }
        // Las líneas se guardan mientras el recuento sigue abierto: cerrado, ya no se podría.
        for (d in resumen.diferencias) {
            val coste = productos.getValue(d.productoId).coste
            recuentos.guardarLinea(lineas.getValue(d.productoId).copy(teorico = d.teorico, costeUnitario = coste))
            if (d.diferencia.value == 0L) continue
            stock.insertarMovimiento(
                MovimientoStock(
                    ids.nuevo(), d.productoId, ts, jornada.de(ts), TipoMovimientoStock.RECUENTO, d.diferencia, coste,
                    motivo = null, nota = null, porId = actor.empleadoId, recuentoId = recuentoId,
                ),
            )
        }
        if (!recuentos.cerrar(recuentoId, EstadoRecuento.CONFIRMADO, ts, actor.empleadoId)) {
            throw ErrorCuenta.TransicionInvalida("Ese recuento ya está cerrado")
        }
        val datos = mapOf(
            "contados" to resumen.diferencias.size.toString(),
            "ajustados" to resumen.diferencias.count { it.diferencia.value != 0L }.toString(),
            "valor" to resumen.total.value.toString(),
        )
        auditoria.registrar(nuevoEvento(ids, ts, actor, TipoEvento.STOCK_RECUENTO, TipoEntidad.RECUENTO, recuentoId, datos))
        resumen
    }
}

/** Los recuentos confirmados y el detalle de uno (contado, teórico y coste de cada línea). Solo lee. */
class ConsultarRecuentos @Inject constructor(
    private val recuentos: RecuentosRepository,
    private val sesion: SesionEncargado,
) {
    suspend fun confirmados(): List<Recuento> {
        exigirEncargado(sesion, QUE_RECUENTO)
        return recuentos.confirmados()
    }

    suspend fun detalle(id: String): List<LineaRecuento> {
        exigirEncargado(sesion, QUE_RECUENTO)
        return recuentos.lineas(id)
    }
}

/**
 * Informe de mermas de las jornadas [desde] a [hasta], las dos incluidas (spec §5): los nombres de ahora y, para las
 * anulaciones, el texto del motivo del catálogo (si ya no está, su id). Solo lee.
 */
class InformeDeMermas @Inject constructor(
    private val stock: StockRepository,
    private val catalogo: CatalogRepository,
    private val sesion: SesionEncargado,
) {
    suspend operator fun invoke(desde: LocalDate, hasta: LocalDate): InformeMermas {
        exigirEncargado(sesion, "ver las mermas")
        val mermas = stock.mermas(desde, hasta)
        val productos = stock.todos().associateBy { it.id }
        val motivos = mermas.mapNotNull { it.motivoAnulacionId }.distinct()
            .associateWith { catalogo.motivoAnulacion(it)?.texto ?: it }
        return informeMermas(
            movimientos = mermas,
            nombreProducto = { productos[it]?.nombre ?: it },
            unidadDe = { productos[it]?.unidad ?: UnidadStock.UD },
            textoMotivoAnulacion = { motivos[it] ?: it },
        )
    }
}
