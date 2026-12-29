package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.ErrorStock
import es.laterraza.tpv.domain.inventario.EstadoCoste
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.costePorFijar
import es.laterraza.tpv.domain.inventario.erroresProducto
import es.laterraza.tpv.domain.inventario.motivosMermaAMano
import es.laterraza.tpv.domain.inventario.textoCantidad
import es.laterraza.tpv.domain.inventario.ultimaCompraTras
import es.laterraza.tpv.domain.inventario.valorMovimiento
import es.laterraza.tpv.domain.money.Cents
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

/**
 * Un producto de stock con sus existencias (la suma, con signo, de su libro) y lo que cuesta ahora una unidad: la media
 * de compra o, si no hay existencias o no se sabe, `producto.coste`, el de la última compra.
 */
data class ProductoConExistencias(
    val producto: ProductoStock,
    val existencias: Milesimas,
    val costeActual: Cents,
    /** La media de compra de lo que hay; null si no hay existencias o no se sabe, y entonces vale la última compra. */
    val costeMedio: Cents? = null,
)

/**
 * Una parte de lo que hay detrás de un movimiento: en un lote elaborado, un producto gastado, con la cantidad en negativo
 * y el coste con que salió. Cuelga del movimiento de lo elaborado ([movimientoId]) y, como el libro, solo se inserta.
 */
data class DetalleMovimiento(
    val id: String,
    val movimientoId: String,
    val productoId: String,
    val cantidad: Milesimas,
    val costeUnitario: Cents?,
)

/**
 * Puerto de los productos de stock y su libro de movimientos. Lo implementa `data/repo`, en memoria en las
 * pruebas: así `application/` no sabe nada de Room.
 *
 * El libro solo admite inserciones: un error se corrige con otro movimiento, nunca editando ni borrando uno
 * anterior. No hay columna de existencias: se calculan sumando el libro. Las transacciones las abre el caso de
 * uso, no el repositorio.
 */
interface StockRepository {
    suspend fun insertar(p: ProductoStock)

    /** Nombre, coste, mínimo y activo. La unidad no se cambia. */
    suspend fun actualizar(p: ProductoStock)

    suspend fun producto(id: String): ProductoStock?

    /** Todos los productos, también los de baja. */
    suspend fun todos(): List<ProductoStock>

    suspend fun insertarMovimiento(m: MovimientoStock)

    /**
     * Una página del libro (la ficha enseña 50 y «Ver más»): los [limite] movimientos más recientes que van detrás de
     * [antesDe], el último de la página anterior (null en la primera). El orden es por `ts` y, con la misma hora, por
     * `id`, los dos de mayor a menor: así ninguno se repite ni se pierde entre páginas.
     */
    suspend fun movimientos(productoId: String, limite: Int, antesDe: MovimientoStock?): List<MovimientoStock>

    /** La suma, con signo, del libro del producto; 0 si no tiene movimientos. */
    suspend fun existencias(productoId: String): Milesimas

    /** Lo que cuesta ahora una unidad del producto (ver [ProductoConExistencias]); null si no existe. */
    suspend fun costeActual(productoId: String): Cents?

    /** Las existencias del producto y su coste medio, según su libro; [EstadoCoste.VACIO] si no tiene movimientos. */
    suspend fun estadoCoste(productoId: String): EstadoCoste

    /** Todos los productos con sus existencias y su coste actual; se reemite al cambiar productos o movimientos. */
    fun observar(): Flow<List<ProductoConExistencias>>

    /** Los movimientos `MERMA` de las jornadas [desde] a [hasta], las dos incluidas, de más antiguo a más reciente. */
    suspend fun mermas(desde: LocalDate, hasta: LocalDate): List<MovimientoStock>

    /**
     * La hora del último movimiento de cada producto de [productoIds]; sin los que no tienen ninguno. Un `COSTE` no
     * cuenta: no mueve existencias, y un recuento diría que el producto se movió después de contarlo.
     */
    suspend fun ultimoMovimientoTs(productoIds: Collection<String>): Map<String, Long>

    /** Guarda los detalles de un movimiento que ya está en el libro. */
    suspend fun insertarDetalles(detalles: List<DetalleMovimiento>)

    /** Los detalles de cada movimiento de [movimientoIds], en el orden en que se guardaron; sin los que no tienen. */
    suspend fun detalles(movimientoIds: Collection<String>): Map<String, List<DetalleMovimiento>>

    /** El último `PRODUCCION` del producto que suma y tiene detalles, por `ts` y, con la misma hora, por `id`; null si no hay. */
    suspend fun ultimoLote(productoId: String): MovimientoStock?
}

/**
 * El coste que guarda una venta, una merma, un recuento o una corrección. Se lee **antes** de insertar el movimiento, que
 * puede dejar el producto sin existencias y cambiarlo. Si no se sabe es 0: nunca impide cobrar ni anular.
 */
internal suspend fun StockRepository.costeParaApuntar(productoId: String): Cents = costeActual(productoId) ?: Cents.ZERO

/**
 * Antes de una entrada o de un lote de [p], a las [ts]: si no se sabe la media de lo que hay pero sí la última compra,
 * apunta un `COSTE` con ella (ver [costePorFijar]). Devuelve la hora que tiene que llevar el movimiento que va detrás.
 */
internal suspend fun StockRepository.fijarCosteDeLoQueHay(
    p: ProductoStock, ts: Long, dia: LocalDate, porId: String, ids: IdGenerator,
): Long {
    val coste = estadoCoste(p.id).costePorFijar(p.coste) ?: return ts
    // El libro ordena por hora y, a igual hora, por un id al azar: el coste va una milésima antes que lo que entra y
    // después del último movimiento, aunque para eso lo que entra tenga que ir algo más tarde.
    val tsCoste = maxOf(ts - 1, (ultimoMovimientoTs(listOf(p.id))[p.id] ?: 0L) + 1)
    insertarMovimiento(
        MovimientoStock(
            ids.nuevo(), p.id, tsCoste, dia, TipoMovimientoStock.COSTE, Milesimas.CERO, coste,
            motivo = null, nota = null, porId = porId,
        ),
    )
    return tsCoste + 1
}

/*
 * Casos de uso del stock (Gestión › Stock). Todos los que escriben exigen al encargado y hacen, en una sola
 * transacción, el cambio y su apunte en el Registro. Los datos que no cuadran se rechazan con
 * `ErrorCuenta.DatosNoValidos`, como en el resto de Gestión: cada `ErrorCampo` lleva el campo («nombre», «coste»,
 * «inicial», «minimo», «cantidad», «motivo» o «nota») y el mensaje de `ErrorStock` (el de «motivo», el suyo). Lo
 * que no es de un campo (un producto de baja, un nombre que choca al recuperar) es `ErrorCuenta.TransicionInvalida`;
 * un id que no existe, `ErrorCuenta.NoEncontrado`.
 *
 * El Registro guarda el id del producto, no su nombre: la línea enseña el nombre de ahora. En los movimientos
 * guarda la cantidad en milésimas («cantidad»), la unidad («unidad», el nombre del enumerado), el coste en
 * céntimos («coste»), el motivo («motivo» en las correcciones y «motivoMerma» en las mermas, el nombre del
 * enumerado), la nota («nota»), el id del movimiento («movimientoId») y, en las mermas, su valor en céntimos
 * («valor»); lo que no lleva, no aparece.
 */

/** Lo que dice el aviso de permiso: «No tienes permiso para gestionar el stock». */
internal const val QUE_STOCK = "gestionar el stock"

/** El campo de la pantalla al que va cada error; [campoCantidad] es «inicial» en el alta y «cantidad» en los movimientos. */
private fun campoDe(error: ErrorStock, campoCantidad: String): String = when (error) {
    ErrorStock.NombreVacio, ErrorStock.NombreLargo, ErrorStock.NombreRepetido -> "nombre"
    ErrorStock.CosteNegativo -> "coste"
    ErrorStock.MinimoNegativo -> "minimo"
    ErrorStock.NotaObligatoria -> "nota"
    ErrorStock.CantidadNoValida, ErrorStock.CantidadCero -> campoCantidad
}

internal fun MutableList<ErrorCampo>.anadir(error: ErrorStock, campoCantidad: String = "cantidad") {
    add(ErrorCampo(campoDe(error, campoCantidad), error.mensaje))
}

internal fun lanzarSiHay(errores: List<ErrorCampo>) {
    if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
}

/** En «ud» las cantidades son enteras: `true` si [cantidad] no lo es. */
internal fun conDecimalesEnUd(cantidad: Milesimas, unidad: UnidadStock): Boolean =
    !unidad.admiteDecimales && cantidad.value % 1000 != 0L

/** Los errores de [erroresProducto] y, en «ud», los de una existencia inicial o un mínimo con decimales. */
private fun erroresDeDatos(
    nombre: String,
    unidad: UnidadStock,
    coste: Cents,
    inicial: Milesimas,
    minimo: Milesimas?,
    todos: List<ProductoStock>,
    ignorarId: String? = null,
): List<ErrorCampo> = buildList {
    erroresProducto(nombre, coste, inicial, minimo, todos, ignorarId).forEach { anadir(it, campoCantidad = "inicial") }
    if (none { it.campo == "inicial" } && conDecimalesEnUd(inicial, unidad)) anadir(ErrorStock.CantidadNoValida, "inicial")
    if (minimo != null && none { it.campo == "minimo" } && conDecimalesEnUd(minimo, unidad)) {
        add(ErrorCampo("minimo", ErrorStock.CantidadNoValida.mensaje))
    }
}

private const val MENSAJE_ELIGE_FAMILIA = "Elige la familia"

/** Los nombres de los maestros de un [tipo] por id, también los de baja, para el Registro. */
private suspend fun MaestrosStockRepository.nombres(tipo: TipoMaestroStock): Map<String, String> =
    todos(tipo).associate { it.id to it.nombre }

/**
 * Los errores de la clasificación en los campos `familia`, `proveedor` y `ubicacion`. Uno que ya tenía el producto
 * ([actual]) se acepta aunque esté de baja; uno nuevo debe existir y estar activo. La familia es obligatoria salvo
 * que [exigirFamilia] sea falso (importación sin familias); ya puesta, no se quita.
 */
private suspend fun erroresDeClasificacion(
    maestros: MaestrosStockRepository,
    familiaId: String?,
    proveedorId: String?,
    ubicacionId: String?,
    actual: ProductoStock?,
    exigirFamilia: Boolean,
): List<ErrorCampo> = buildList {
    suspend fun comprobar(tipo: TipoMaestroStock, campo: String, id: String?, yaTenia: String?, mensaje: String) {
        if (id == null || id == yaTenia) return
        val m = maestros.maestro(tipo, id)
        if (m == null || !m.activo) add(ErrorCampo(campo, mensaje))
    }
    if (familiaId == null && (exigirFamilia || actual?.familiaId != null)) add(ErrorCampo("familia", MENSAJE_ELIGE_FAMILIA))
    comprobar(TipoMaestroStock.FAMILIA, "familia", familiaId, actual?.familiaId, "Esa familia no existe o está de baja")
    comprobar(TipoMaestroStock.PROVEEDOR, "proveedor", proveedorId, actual?.proveedorId, "Ese proveedor no existe o está de baja")
    comprobar(TipoMaestroStock.UBICACION, "ubicacion", ubicacionId, actual?.ubicacionId, "Esa ubicación no existe o está de baja")
}

internal fun notaLimpia(nota: String?): String? = nota?.trim()?.takeIf { it.isNotEmpty() }

/** Con el encargado en Gestión, el producto; si no existe, [ErrorCuenta.NoEncontrado]. */
internal suspend fun StockRepository.paraGestion(sesion: SesionEncargado, id: String): ProductoStock {
    exigirEncargado(sesion, QUE_STOCK)
    return producto(id) ?: throw ErrorCuenta.NoEncontrado("ese producto de stock")
}

/** Un producto de baja no admite movimientos (spec §7) ni cambios; su libro se conserva. */
internal fun ProductoStock.exigirActivo(que: String = "movimientos") {
    if (!activo) throw ErrorCuenta.TransicionInvalida("«$nombre» está dado de baja: no admite $que")
}

/** Los datos de un movimiento para el Registro. */
internal fun datosDe(m: MovimientoStock, unidad: UnidadStock): Map<String, String> = buildMap {
    put("movimientoId", m.id)
    put("cantidad", m.cantidad.value.toString())
    put("unidad", unidad.name)
    m.costeUnitario?.let { put("coste", it.value.toString()) }
    m.motivo?.let { put("motivo", it.name) }
    m.motivoMerma?.let { put("motivoMerma", it.name) }
    m.nota?.let { put("nota", it) }
    // Lo que vale la merma con el coste guardado, en céntimos.
    if (m.tipo == TipoMovimientoStock.MERMA) put("valor", valorMovimiento(m.cantidad, m.costeUnitario).value.toString())
}

/** «1,20 €/kg»: el coste por unidad. */
fun textoCosteStock(coste: Cents, unidad: UnidadStock) = "${coste.format()}/${unidad.texto}"

private fun textoMinimo(minimo: Milesimas?, unidad: UnidadStock) =
    minimo?.let { "Mínimo: ${textoCantidad(it, unidad)}" } ?: "Sin mínimo"

/**
 * Alta de un producto de stock con su existencia inicial, que queda como primer movimiento (`INICIAL`, también
 * con 0) al coste del alta, y con su clasificación: la familia es obligatoria ([exigirFamilia] solo es falso en la
 * importación de géneros sin familia), el tipo de artículo, el proveedor y la ubicación. Devuelve el id del producto.
 */
class AltaProductoStock @Inject constructor(
    private val tx: Transaccion,
    private val stock: StockRepository,
    private val maestros: MaestrosStockRepository,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(
        nombre: String,
        unidad: UnidadStock,
        coste: Cents,
        inicial: Milesimas,
        minimo: Milesimas?,
        familiaId: String?,
        tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA,
        proveedorId: String? = null,
        ubicacionId: String? = null,
        exigirFamilia: Boolean = true,
    ): String =
        tx.ejecutar {
            exigirEncargado(sesion, QUE_STOCK)
            lanzarSiHay(
                erroresDeDatos(nombre, unidad, coste, inicial, minimo, stock.todos()) +
                    erroresDeClasificacion(maestros, familiaId, proveedorId, ubicacionId, actual = null, exigirFamilia = exigirFamilia),
            )
            val actor = sesion.actor()
            val ts = reloj.ahora()
            val producto = ProductoStock(
                ids.nuevo(), nombre.trim(), unidad, coste, minimo, activo = true, creadoTs = ts,
                familiaId = familiaId, tipo = tipo, proveedorId = proveedorId, ubicacionId = ubicacionId,
            )
            stock.insertar(producto)
            val movimiento = MovimientoStock(
                ids.nuevo(), producto.id, ts, jornada.de(ts), TipoMovimientoStock.INICIAL, inicial, coste,
                motivo = null, nota = null, porId = actor.empleadoId,
            )
            stock.insertarMovimiento(movimiento)
            // Los nombres de ahora de la clasificación; el tipo, el nombre del enumerado.
            val datos = datosDe(movimiento, unidad) + listOfNotNull(
                minimo?.let { "minimo" to it.value.toString() },
                familiaId?.let { "familia" to (maestros.nombres(TipoMaestroStock.FAMILIA)[it] ?: it) },
                "tipo" to tipo.name,
                proveedorId?.let { "proveedor" to (maestros.nombres(TipoMaestroStock.PROVEEDOR)[it] ?: it) },
                ubicacionId?.let { "ubicacion" to (maestros.nombres(TipoMaestroStock.UBICACION)[it] ?: it) },
            )
            auditoria.registrar(nuevoEvento(ids, ts, actor, TipoEvento.STOCK_ALTA, TipoEntidad.PRODUCTO_STOCK, producto.id, datos))
            producto.id
        }
}

/**
 * Cambia el nombre, el coste, el mínimo o la clasificación (la unidad no se cambia), con el antes y el después en
 * el Registro: solo lo que cambia. Sin cambios no escribe nada. Un producto de baja no se cambia: primero se
 * recupera.
 *
 * El coste es null si no se toca. Uno distinto del actual pasa a ser el de la última compra y, si hay existencias, el
 * de todo lo que hay: lo apunta en el libro un `COSTE`.
 *
 * Los cuatro datos de la clasificación se pasan siempre (un null no dice «sin cambios»): el proveedor y la ubicación
 * se quitan con null; la familia, una vez puesta, no se quita. Una familia, proveedor o ubicación que el producto ya
 * tiene se acepta aunque esté de baja; solo la que se elige de nuevo debe existir y estar activa.
 */
class CambiarProductoStock @Inject constructor(
    private val tx: Transaccion,
    private val stock: StockRepository,
    private val maestros: MaestrosStockRepository,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(
        id: String,
        nombre: String,
        coste: Cents?,
        minimo: Milesimas?,
        familiaId: String?,
        tipo: TipoArticulo,
        proveedorId: String?,
        ubicacionId: String?,
    ): Unit = tx.ejecutar {
        val p = stock.paraGestion(sesion, id)
        p.exigirActivo(que = "cambios")
        lanzarSiHay(
            erroresDeDatos(nombre, p.unidad, coste ?: Cents.ZERO, Milesimas(0), minimo, stock.todos(), ignorarId = id) +
                erroresDeClasificacion(maestros, familiaId, proveedorId, ubicacionId, actual = p, exigirFamilia = false),
        )
        val costeAntes = stock.costeParaApuntar(id)
        val costeNuevo = coste?.takeIf { it != costeAntes }
        val nuevo = p.copy(
            nombre = nombre.trim(), coste = costeNuevo ?: p.coste, minimo = minimo,
            familiaId = familiaId, tipo = tipo, proveedorId = proveedorId, ubicacionId = ubicacionId,
        )
        if (nuevo == p && costeNuevo == null) return@ejecutar
        val antes = mutableListOf<String>()
        val despues = mutableListOf<String>()
        if (nuevo.nombre != p.nombre) {
            antes += "Nombre: ${p.nombre}"
            despues += "Nombre: ${nuevo.nombre}"
        }
        if (costeNuevo != null) {
            antes += "Coste: ${textoCosteStock(costeAntes, p.unidad)}"
            despues += "Coste: ${textoCosteStock(costeNuevo, p.unidad)}"
        }
        if (nuevo.minimo != p.minimo) {
            antes += textoMinimo(p.minimo, p.unidad)
            despues += textoMinimo(nuevo.minimo, p.unidad)
        }
        if (nuevo.familiaId != p.familiaId) {
            val nombres = maestros.nombres(TipoMaestroStock.FAMILIA)
            antes += "Familia: ${p.familiaId?.let { nombres[it] ?: it } ?: "sin familia"}"
            despues += "Familia: ${nuevo.familiaId?.let { nombres[it] ?: it } ?: "sin familia"}"
        }
        if (nuevo.tipo != p.tipo) {
            antes += "Tipo: ${p.tipo.texto}"
            despues += "Tipo: ${nuevo.tipo.texto}"
        }
        if (nuevo.proveedorId != p.proveedorId) {
            val nombres = maestros.nombres(TipoMaestroStock.PROVEEDOR)
            antes += "Proveedor: ${p.proveedorId?.let { nombres[it] ?: it } ?: "sin proveedor"}"
            despues += "Proveedor: ${nuevo.proveedorId?.let { nombres[it] ?: it } ?: "sin proveedor"}"
        }
        if (nuevo.ubicacionId != p.ubicacionId) {
            val nombres = maestros.nombres(TipoMaestroStock.UBICACION)
            antes += "Ubicación: ${p.ubicacionId?.let { nombres[it] ?: it } ?: "sin ubicación"}"
            despues += "Ubicación: ${nuevo.ubicacionId?.let { nombres[it] ?: it } ?: "sin ubicación"}"
        }
        val actor = sesion.actor()
        val ts = reloj.ahora()
        stock.actualizar(nuevo)
        if (costeNuevo != null && stock.existencias(id).value > 0) {
            stock.insertarMovimiento(
                MovimientoStock(
                    ids.nuevo(), id, ts, jornada.de(ts), TipoMovimientoStock.COSTE, Milesimas.CERO, costeNuevo,
                    motivo = null, nota = null, porId = actor.empleadoId,
                ),
            )
        }
        auditoria.registrar(
            nuevoEvento(
                ids, ts, actor, TipoEvento.STOCK_CAMBIADO, TipoEntidad.PRODUCTO_STOCK, id,
                mapOf("antes" to antes.joinToString(" · "), "despues" to despues.joinToString(" · ")),
            ),
        )
    }
}

/**
 * Baja lógica: nada se borra y el libro se conserva, pero ya no admite movimientos. Un producto que está en algún
 * escandallo no se da de baja: hay que quitarlo antes de esos formatos (spec §5).
 */
class BajaProductoStock @Inject constructor(
    private val tx: Transaccion,
    private val stock: StockRepository,
    private val escandallos: EscandallosRepository,
    private val carta: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        val p = stock.paraGestion(sesion, id)
        if (!p.activo) return@ejecutar
        val usadoEn = nombresDeFormatos(escandallos.formatosQueUsan(id), carta)
        if (usadoEn.isNotEmpty()) throw ErrorCuenta.TransicionInvalida("Quítalo antes de: ${usadoEn.joinToString(", ")}")
        stock.actualizar(p.copy(activo = false))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.STOCK_BAJA, TipoEntidad.PRODUCTO_STOCK, id, emptyMap()))
    }
}

/** Recupera un producto de baja; si otro activo ya usa su nombre, hay que renombrarlo antes. */
class RecuperarProductoStock @Inject constructor(
    private val tx: Transaccion,
    private val stock: StockRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        val p = stock.paraGestion(sesion, id)
        if (p.activo) return@ejecutar
        val todos = stock.todos()
        if (ErrorStock.NombreRepetido in erroresProducto(p.nombre, Cents.ZERO, Milesimas(0), null, todos, ignorarId = id)) {
            val otro = todos.first { it.activo && it.id != id && it.nombre.trim().lowercase() == p.nombre.trim().lowercase() }
            throw ErrorCuenta.TransicionInvalida(
                "Ya hay un producto activo llamado “${otro.nombre}”: cámbiale el nombre a uno de los dos antes de recuperarlo",
            )
        }
        stock.actualizar(p.copy(activo = true))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.STOCK_RECUPERADO, TipoEntidad.PRODUCTO_STOCK, id, emptyMap()))
    }
}

/**
 * Entrada de mercancía: suma [cantidad] (> 0) a las existencias, promedia [costeUnitario] con lo que hay y lo deja como
 * el de la última compra. A 0 (regalo o muestra; pregunta la pantalla) baja la media, pero la última compra no cambia.
 *
 * Si no se sabe la media de lo que hay pero sí la última compra, antes la apunta (ver [fijarCosteDeLoQueHay]);
 * el Registro solo guarda la entrada. Devuelve el id del movimiento de la entrada.
 */
class EntradaDeMercancia @Inject constructor(
    private val tx: Transaccion,
    private val stock: StockRepository,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(productoId: String, cantidad: Milesimas, costeUnitario: Cents, nota: String?): String = tx.ejecutar {
        val p = stock.paraGestion(sesion, productoId)
        p.exigirActivo()
        lanzarSiHay(
            buildList {
                when {
                    cantidad.value == 0L -> anadir(ErrorStock.CantidadCero)
                    cantidad.value < 0 || conDecimalesEnUd(cantidad, p.unidad) -> anadir(ErrorStock.CantidadNoValida)
                }
                if (costeUnitario.value < 0) anadir(ErrorStock.CosteNegativo)
            },
        )
        val actor = sesion.actor()
        val ts = reloj.ahora()
        val dia = jornada.de(ts)
        val tsEntrada = stock.fijarCosteDeLoQueHay(p, ts, dia, actor.empleadoId, ids)
        val m = MovimientoStock(
            ids.nuevo(), p.id, tsEntrada, dia, TipoMovimientoStock.ENTRADA, cantidad, costeUnitario,
            motivo = null, nota = notaLimpia(nota), porId = actor.empleadoId,
        )
        stock.insertarMovimiento(m)
        val ultimaCompra = ultimaCompraTras(costeUnitario, anterior = p.coste)
        if (p.coste != ultimaCompra) stock.actualizar(p.copy(coste = ultimaCompra))
        auditoria.registrar(nuevoEvento(ids, ts, actor, TipoEvento.STOCK_ENTRADA, TipoEntidad.PRODUCTO_STOCK, p.id, datosDe(m, p.unidad)))
        m.id
    }
}

/**
 * Corrección de existencias: [cantidad] con signo y distinta de 0, con su motivo; «Otro» pide nota. Guarda el coste
 * actual del producto, no lo cambia y puede dejar las existencias en negativo. Devuelve el id del movimiento.
 */
class CorregirStock @Inject constructor(
    private val tx: Transaccion,
    private val stock: StockRepository,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(productoId: String, cantidad: Milesimas, motivo: MotivoCorreccionStock, nota: String?): String = tx.ejecutar {
        val p = stock.paraGestion(sesion, productoId)
        p.exigirActivo()
        val limpia = notaLimpia(nota)
        lanzarSiHay(
            buildList {
                when {
                    cantidad.value == 0L -> anadir(ErrorStock.CantidadCero)
                    conDecimalesEnUd(cantidad, p.unidad) -> anadir(ErrorStock.CantidadNoValida)
                }
                if (motivo.pideNota && limpia == null) anadir(ErrorStock.NotaObligatoria)
            },
        )
        val actor = sesion.actor()
        val ts = reloj.ahora()
        val m = MovimientoStock(
            ids.nuevo(), p.id, ts, jornada.de(ts), TipoMovimientoStock.CORRECCION, cantidad, stock.costeParaApuntar(p.id),
            motivo = motivo, nota = limpia, porId = actor.empleadoId,
        )
        stock.insertarMovimiento(m)
        auditoria.registrar(nuevoEvento(ids, ts, actor, TipoEvento.STOCK_CORRECCION, TipoEntidad.PRODUCTO_STOCK, p.id, datosDe(m, p.unidad)))
        m.id
    }
}

/**
 * Merma a mano (spec §3.2): resta [cantidad] (> 0) a las existencias con su motivo, de la lista fija (no
 * «Anulación», que solo la apunta el sistema); «Otro» pide nota. Guarda el coste actual del producto y no lo
 * cambia. Devuelve el id del movimiento.
 */
class MermaDeStock @Inject constructor(
    private val tx: Transaccion,
    private val stock: StockRepository,
    private val jornada: JornadaDeNegocio,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(productoId: String, cantidad: Milesimas, motivo: MotivoMermaStock, nota: String?): String = tx.ejecutar {
        val p = stock.paraGestion(sesion, productoId)
        p.exigirActivo()
        val limpia = notaLimpia(nota)
        lanzarSiHay(
            buildList {
                when {
                    cantidad.value == 0L -> anadir(ErrorStock.CantidadCero)
                    cantidad.value < 0 || conDecimalesEnUd(cantidad, p.unidad) -> anadir(ErrorStock.CantidadNoValida)
                }
                if (motivo !in motivosMermaAMano) add(ErrorCampo("motivo", "Ese motivo no se apunta a mano."))
                if (motivo.pideNota && limpia == null) anadir(ErrorStock.NotaObligatoria)
            },
        )
        val actor = sesion.actor()
        val ts = reloj.ahora()
        val m = MovimientoStock(
            ids.nuevo(), p.id, ts, jornada.de(ts), TipoMovimientoStock.MERMA, Milesimas(-cantidad.value),
            stock.costeParaApuntar(p.id), motivo = null, nota = limpia, porId = actor.empleadoId, motivoMerma = motivo,
        )
        stock.insertarMovimiento(m)
        auditoria.registrar(nuevoEvento(ids, ts, actor, TipoEvento.STOCK_MERMA, TipoEntidad.PRODUCTO_STOCK, p.id, datosDe(m, p.unidad)))
        m.id
    }
}

/** La lista con existencias, el libro de un producto y dónde se usa, para la pantalla. Solo lee. */
class ConsultarStock @Inject constructor(
    private val stock: StockRepository,
    private val escandallos: EscandallosRepository,
    private val carta: GestionCartaRepository,
) {
    fun observar(): Flow<List<ProductoConExistencias>> = stock.observar()

    /**
     * Una página del libro, del más reciente al más antiguo: los [limite] movimientos que van detrás de [antesDe], el
     * último de la página anterior (null en la primera). «Ver más» pide la siguiente con el último que tiene.
     */
    suspend fun libro(productoId: String, limite: Int = 50, antesDe: MovimientoStock? = null): List<MovimientoStock> =
        stock.movimientos(productoId, limite, antesDe)

    /** «Plato · Formato» de los formatos cuyo escandallo lleva el producto, con los nombres de ahora. */
    suspend fun usadoEn(productoId: String): List<String> = nombresDeFormatos(escandallos.formatosQueUsan(productoId), carta)
}
