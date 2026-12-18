package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.inventario.ErrorEscandallo
import es.laterraza.tpv.domain.inventario.LineaAnulada
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.LineaVendida
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.consumoDeAnulacion
import es.laterraza.tpv.domain.inventario.consumoDeVenta
import es.laterraza.tpv.domain.inventario.erroresEscandallo
import es.laterraza.tpv.domain.venta.Venta
import java.time.LocalDate
import javax.inject.Inject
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

/** Lo que dice el aviso de permiso: «No tienes permiso para cambiar los escandallos». */
private const val QUE_ESCANDALLOS = "cambiar las referencias a inventario"

/**
 * Un escandallo como lo guarda el Registro: `id=milésimas` separados por comas, en el orden del escandallo; vacío si
 * no tiene. Se guarda el id del producto de stock y no su nombre: la línea del Registro enseña el nombre de ahora.
 */
fun datosEscandallo(lineas: List<LineaEscandallo>): String =
    lineas.joinToString(",") { "${it.productoStockId}=${it.cantidad.value}" }

/** Lo contrario de [datosEscandallo]; lo que no se entiende se salta. */
fun leerDatosEscandallo(texto: String?): List<LineaEscandallo> =
    texto.orEmpty().split(",").mapNotNull { trozo ->
        val id = trozo.substringBeforeLast("=", missingDelimiterValue = "")
        val milesimas = trozo.substringAfterLast("=").toLongOrNull()
        if (id.isEmpty() || milesimas == null) null else LineaEscandallo(id, Milesimas(milesimas))
    }

/** La línea del Registro de un escandallo que cambia; la comparten `GuardarEscandallo` y `GuardarPlato`. */
internal fun eventoEscandalloCambiado(
    ids: IdGenerator, ts: Long, actor: Actor, formatoId: String, productoId: String,
    antes: List<LineaEscandallo>, despues: List<LineaEscandallo>,
) = nuevoEvento(
    ids, ts, actor, TipoEvento.ESCANDALLO_CAMBIADO, TipoEntidad.FORMATO, formatoId,
    mapOf("productoId" to productoId, "antes" to datosEscandallo(antes), "despues" to datosEscandallo(despues)),
)

/**
 * Los platos activos de la carta de Gestión, cada uno con sus formatos activos. La carta de Gestión también trae los
 * platos de baja y, en un plato con todos sus formatos de baja, esos formatos (para poder recuperarlos al editarlo);
 * aquí se quitan: un plato o un formato de baja conserva su escandallo, pero no molesta (spec §8).
 */
private suspend fun platosVigentes(carta: GestionCartaRepository): List<Producto> =
    carta.carta().platos.filter { it.activo && !it.formatosDeBaja }.map { it.producto }

/**
 * «Plato · Formato» de cada formato de [formatoIds], con los nombres de ahora, por plato y en el orden de sus
 * formatos. Solo cuentan los platos y los formatos activos ([platosVigentes]).
 */
internal suspend fun nombresDeFormatos(formatoIds: Collection<String>, carta: GestionCartaRepository): List<String> {
    if (formatoIds.isEmpty()) return emptyList()
    val buscados = formatoIds.toSet()
    return platosVigentes(carta).sortedBy { it.nombre }.flatMap { plato ->
        plato.formatos.filter { it.id in buscados }.sortedBy { it.orden }.map { "${plato.nombre} · ${it.nombre}" }
    }
}

/** Las líneas de la cuenta tal como cuentan para descontar: todas, con su anulación (una invitación no lo está). */
fun Cuenta.lineasVendidas(): List<LineaVendida> = lineas.map { LineaVendida(it.formatoId, it.cantidad, anulada = !it.viva) }

/**
 * Guarda el escandallo entero de un formato de la carta (Gestión › Carta): solo el encargado, con las reglas de
 * [erroresEscandallo] y, si cambia, con el antes y el después en el Registro. Una lista vacía quita el escandallo
 * (vuelve el coste manual). Sin cambios no escribe nada.
 *
 * Los errores van en `ErrorCuenta.DatosNoValidos`, cada uno con el id del producto de stock como campo; un formato
 * que no existe, o que está de baja él o su plato, es `ErrorCuenta.NoEncontrado`.
 */
class GuardarEscandallo @Inject constructor(
    private val tx: Transaccion,
    private val escandallos: EscandallosRepository,
    private val stock: StockRepository,
    private val carta: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(formatoId: String, lineas: List<LineaEscandallo>): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE_ESCANDALLOS)
        val formato = platosVigentes(carta).flatMap { it.formatos }.firstOrNull { it.id == formatoId }
            ?: throw ErrorCuenta.NoEncontrado("ese formato")
        val errores = erroresEscandallo(lineas, stock.todos().associateBy { it.id })
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores.map { ErrorCampo(productoDe(it), it.mensaje) })
        val antes = escandallos.escandallo(formatoId)
        if (antes == lineas) return@ejecutar
        escandallos.guardar(formatoId, lineas)
        auditoria.registrar(eventoEscandalloCambiado(ids, reloj.ahora(), sesion.actor(), formatoId, formato.productoId, antes, lineas))
    }

    private fun productoDe(error: ErrorEscandallo): String = when (error) {
        is ErrorEscandallo.CantidadNoValida -> error.productoStockId
        is ErrorEscandallo.ProductoRepetido -> error.productoStockId
        is ErrorEscandallo.ProductoDeBaja -> error.productoStockId
    }
}

/** Los escandallos, para la carta de Gestión. Solo lee. */
class ConsultarEscandallos @Inject constructor(private val escandallos: EscandallosRepository) {
    suspend fun de(formatoId: String): List<LineaEscandallo> = escandallos.escandallo(formatoId)

    fun observar(): Flow<Map<String, List<LineaEscandallo>>> = escandallos.observar()
}

/**
 * Descuenta las existencias de una venta (spec §4). Se llama **dentro** de la transacción del cobro, con cualquier
 * forma de cobro: si el cobro falla, no queda ningún movimiento.
 *
 * Lee el escandallo vigente de cada formato vendido y apunta un movimiento `VENTA` por producto de stock, en negativo,
 * con la suma de todas las líneas no anuladas (también las invitaciones) y el id de la venta. Nunca lanza por el
 * stock: las existencias pueden quedar en negativo y un producto de stock de baja se apunta igual. Un formato sin
 * escandallo no descuenta.
 */
class DescontarVenta @Inject constructor(
    private val stock: StockRepository,
    private val escandallos: EscandallosRepository,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(venta: Venta, lineas: List<LineaVendida>, ts: Long, jornada: LocalDate, porId: String) {
        val vigentes = lineas.filterNot { it.anulada }.map { it.formatoId }.distinct().associateWith { escandallos.escandallo(it) }
        for ((productoId, consumo) in consumoDeVenta(lineas) { vigentes[it].orEmpty() }) {
            stock.insertarMovimiento(
                MovimientoStock(
                    ids.nuevo(), productoId, ts, jornada, TipoMovimientoStock.VENTA, Milesimas(-consumo.value),
                    costeUnitario = null, motivo = null, nota = null, porId = porId, ventaId = venta.id,
                ),
            )
        }
    }
}

/**
 * Apunta la merma de una anulación (spec §3.1). Se llama **dentro** de la transacción de la anulación, con la cuenta
 * de antes de anular: si la anulación falla, no queda ningún movimiento.
 *
 * Lee el escandallo vigente de cada formato gastado y apunta un movimiento `MERMA` por producto de stock, en negativo,
 * con la suma de las líneas que se gastaron, el coste del producto del momento, el motivo de anulación y la cuenta.
 * La nota dice el texto del motivo y la mesa, o «Barra»: nunca el nombre del cliente de barra. Nunca lanza por el
 * stock y un producto de stock de baja se apunta igual. Sin escandallo, o si nada se gastó, no apunta nada.
 */
class MermaDeAnulacion @Inject constructor(
    private val stock: StockRepository,
    private val escandallos: EscandallosRepository,
    private val catalogo: CatalogRepository,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(
        cuenta: Cuenta, lineas: List<LineaAnulada>, motivo: MotivoAnulacion, ts: Long, jornada: LocalDate, porId: String,
    ) {
        val vigentes = lineas.filter { it.seGasto }.map { it.formatoId }.distinct().associateWith { escandallos.escandallo(it) }
        val consumo = consumoDeAnulacion(lineas) { vigentes[it].orEmpty() }
        if (consumo.isEmpty()) return
        val nota = "${motivo.texto} · ${origen(cuenta)}"
        for ((productoId, cantidad) in consumo) {
            stock.insertarMovimiento(
                MovimientoStock(
                    ids.nuevo(), productoId, ts, jornada, TipoMovimientoStock.MERMA, Milesimas(-cantidad.value),
                    costeUnitario = stock.producto(productoId)?.coste, motivo = null, nota = nota, porId = porId,
                    motivoMerma = MotivoMermaStock.ANULACION, motivoAnulacionId = motivo.id, cuentaId = cuenta.id,
                ),
            )
        }
    }

    /** El nombre de la mesa o «Barra». Una mesa que ya no está en la sala se queda en su id. */
    private suspend fun origen(cuenta: Cuenta): String {
        val mesaId = cuenta.mesaId ?: return BARRA
        return catalogo.mesa(mesaId)?.nombre ?: mesaId
    }

    private companion object {
        const val BARRA = "Barra"
    }
}
