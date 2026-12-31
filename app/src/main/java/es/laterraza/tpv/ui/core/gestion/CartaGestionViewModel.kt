package es.laterraza.tpv.ui.core.gestion

import android.util.Log
import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.application.FamiliaGestion
import es.laterraza.tpv.application.gestion.FALTA_REFERENCIA
import es.laterraza.tpv.application.gestion.REFERENCIA_NO_SE_QUITA
import es.laterraza.tpv.application.gestion.platosQueUsan
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.carta.avisos
import es.laterraza.tpv.domain.carta.bloqueoBajaFamilia
import es.laterraza.tpv.domain.carta.bloqueoBajaNombreFormato
import es.laterraza.tpv.domain.carta.bloqueoBajaPase
import es.laterraza.tpv.domain.carta.enUso
import es.laterraza.tpv.domain.carta.erroresNombreFormato
import es.laterraza.tpv.domain.carta.hayQueRevisarAlergenos
import es.laterraza.tpv.domain.carta.normalizar
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.carta.precioEnEuros
import es.laterraza.tpv.domain.inventario.ErrorEscandallo
import es.laterraza.tpv.domain.inventario.FilaMargen
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.MaestroStock
import es.laterraza.tpv.domain.inventario.Margen
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.RENDIMIENTOS
import es.laterraza.tpv.domain.inventario.RENDIMIENTO_TOTAL
import es.laterraza.tpv.domain.inventario.SinReferencia
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.costeDeFormato
import es.laterraza.tpv.domain.inventario.costeEscandallo
import es.laterraza.tpv.domain.inventario.filasDeMargen
import es.laterraza.tpv.domain.inventario.leerCantidad
import es.laterraza.tpv.domain.inventario.margen
import es.laterraza.tpv.domain.inventario.productosSinReferencia
import es.laterraza.tpv.domain.inventario.sinCoste
import es.laterraza.tpv.domain.inventario.textoCantidad
import es.laterraza.tpv.domain.inventario.textoRendimiento
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.cobro.leerImporte
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class TipoBaja { PLATO, FAMILIA, FORMATO, PASE }

sealed interface DialogoCarta {
    data class ConfirmarBaja(val tipo: TipoBaja, val id: String, val nombre: String, val detalle: String?) : DialogoCarta
    data class NoSePuede(val titulo: String, val vinculos: List<String>, val queHacer: String) : DialogoCarta
    data class Descartar(val nombre: String) : DialogoCarta
    data class ConfirmarRenombre(val id: String, val antes: String, val despues: String, val platos: Int) : DialogoCarta
}

/** Ficha de nombre de familia, de maestro de formato o de pase. [enWeb], solo en las familias: «Se ve en la web». */
data class EdicionNombre(
    val tipo: TipoBaja,
    val id: String?,
    val original: String,
    val texto: String,
    val enWebOriginal: Boolean = true,
    val enWeb: Boolean = enWebOriginal,
) {
    val conCambios: Boolean get() = texto != original || enWeb != enWebOriginal
}

/** Aviso por tiempo en espera de un pase, en minutos; el texto vacío quita el aviso. */
data class EdicionAviso(val id: String, val nombre: String, val texto: String)

data class VistaCartaGestion(
    val carta: CartaGestion? = null,
    val familiaId: String? = null,
    val borrador: BorradorPlato? = null,
    val errores: List<ErrorCampo> = emptyList(),
    /** Platos agotados ahora: se marcan y se quitan desde aquí aunque la sesión no pase por la Cuenta. */
    val agotados: Set<String> = emptySet(),
    /** Platos fuera de carta que se ofrecen ahora. */
    val ofrecidos: Set<String> = emptySet(),
    /** El borrador tal como se abrió la ficha, para saber si hay cambios que descartar. */
    val original: BorradorPlato? = null,
    /** Avisos que no impiden guardar (p. ej. coste mayor que el precio). */
    val avisos: List<ErrorCampo> = emptyList(),
    val dialogo: DialogoCarta? = null,
    val edicionNombre: EdicionNombre? = null,
    val verFormatos: Boolean = false,
    val verPases: Boolean = false,
    /** La lista de [sinReferencia], debajo de la ficha que se abra desde ella. */
    val verSinReferencia: Boolean = false,
    /** La lista de [filasDeMargen], debajo de la ficha que se abra desde ella. */
    val verMargenes: Boolean = false,
    val edicionAviso: EdicionAviso? = null,
    /** Los escandallos guardados, por formato. */
    val escandallos: Map<String, List<LineaEscandallo>> = emptyMap(),
    /** Los productos de stock, activos y de baja: dan el nombre y la unidad de cada ingrediente. */
    val stock: List<ProductoStock> = emptyList(),
    /** El coste actual de cada producto de [stock], por id. */
    val costesStock: Map<String, Cents> = emptyMap(),
    /** Las familias de stock, también las de baja y por su orden: agrupan el selector de la referencia. */
    val familiasStock: List<MaestroStock> = emptyList(),
    /** El escandallo que se está editando, encima de la ficha del plato. */
    val edicionEscandallo: EdicionEscandallo? = null,
    /** El alta de un producto de inventario, encima de la referencia: solo existe con ella abierta. */
    val altaInventario: AltaInventario? = null,
    /**
     * Mientras se guarda, la ficha no atiende nada: otro «Guardar» crearía dos productos en un alta, y lo que se
     * cambiara se perdería al cerrarse.
     */
    val guardando: Boolean = false,
    /** Mientras se escribe el CSV de la carta, otro toque en «Exportar carta» no hace nada. */
    val exportando: Boolean = false,
    /** La carta en la web está activada: lo que se vea en la web se publica. */
    val webActiva: Boolean = false,
) {
    /** La marca de la ficha ya no vale: al guardar se quita, salvo que se vuelva a poner. */
    val hayQueRevisarAlergenos: Boolean get() = original?.let { borrador?.hayQueRevisarAlergenos(it) } == true

    /**
     * El plato de la ficha se muestra con todos sus formatos dados de baja: al guardarlo se
     * activarán, y la ficha lo avisa.
     */
    val reactivaFormatos: Boolean
        get() = borrador?.id?.let { id -> carta?.platos?.firstOrNull { it.producto.id == id }?.formatosDeBaja } == true

    /** El producto de la ficha está guardado como fuera de carta: hasta entonces no se puede ofrecer. */
    val sePuedeOfrecer: Boolean
        get() = borrador?.id?.let { id -> carta?.platos?.firstOrNull { it.producto.id == id } }
            ?.let { it.producto.fueraDeCarta && !it.formatosDeBaja } == true

    private fun costeStock(id: String): Cents? = costesStock[id]

    /** Coste calculado con la referencia de la ficha y el coste actual del stock; null sin referencia o si falta algún coste. */
    fun costeCalculado(f: BorradorFormato): Cents? = costeDeFormato(f.referencia.orEmpty(), null, ::costeStock).coste

    /** Nombres de los productos de la referencia del formato que no tienen coste. */
    fun sinCosteDe(f: BorradorFormato): List<String> = nombresSinCoste(f.referencia.orEmpty())

    private fun nombresSinCoste(lineas: List<LineaEscandallo>): List<String> = sinCoste(lineas, ::costeStock).map(::nombreStock)

    private fun nombreStock(id: String): String = stock.firstOrNull { it.id == id }?.nombre ?: id

    /** «Pan 0,1 kg · Patata 0,25 kg (80 %)», o que no tiene. Un producto que ya no está se enseña por su id. */
    fun resumenReferencia(f: BorradorFormato): String =
        f.referencia.orEmpty().joinToString(" · ") { l ->
            stock.firstOrNull { it.id == l.productoStockId }?.let { textoLineaReferencia(l, it) } ?: l.productoStockId
        }.ifEmpty { "Sin referencia a inventario" }

    /**
     * Margen del formato de la ficha: con el coste calculado si tiene referencia y, si no, con el manual. Null si no
     * se sabe el coste entero o el precio no se lee.
     */
    fun margenDe(f: BorradorFormato): Margen? {
        val manual = f.coste.trim().takeIf { it.isNotEmpty() }?.let(::precioEnEuros)
        return margenCon(f.precio, costeDeFormato(f.referencia.orEmpty(), manual, ::costeStock).coste)
    }

    private fun margenCon(precio: String, coste: Cents?): Margen? {
        val b = borrador ?: return null
        return precioEnEuros(precio.trim())?.let { margen(it, VatRate(b.iva), coste) }
    }

    /** Lo que ofrece «Añadir ingrediente»: los productos de stock activos que no están ya en el escandallo. */
    val opcionesIngrediente: List<ProductoStock>
        get() {
            val puestos = edicionEscandallo?.filas.orEmpty().map { it.productoStockId }.toSet()
            return stock.filter { it.activo && it.id !in puestos }.sortedBy { it.nombre.lowercase() }
        }

    /**
     * El selector de la referencia: [opcionesIngrediente] cuyo nombre contiene [busqueda] (sin mirar mayúsculas ni
     * tildes), repartidas por familia y con «Sin familia» al final. Sin familias cargadas, todo va en «Sin familia».
     */
    fun opcionesAgrupadas(busqueda: String): List<Pair<String, List<ProductoStock>>> =
        agruparPorFamilia(opcionesIngrediente.filter { coincideConTexto(it.nombre, busqueda) }, { it.familiaId }, familiasStock)

    /** Lo que se puede vender tal cual: mercancía activa en unidades. «1 ud» de algo en litros no tiene sentido. */
    val mercancia: List<ProductoStock>
        get() = stock.filter { it.activo && it.tipo == TipoArticulo.MERCANCIA && it.unidad == UnidadStock.UD }
            .sortedBy { it.nombre.lowercase() }

    /** El selector de «Desde inventario»: la [mercancia] que coincide con [busqueda], por familia como [opcionesAgrupadas]. */
    fun mercanciaAgrupada(busqueda: String): List<Pair<String, List<ProductoStock>>> =
        agruparPorFamilia(mercancia.filter { coincideConTexto(it.nombre, busqueda) }, { it.familiaId }, familiasStock)

    /** Los productos activos de la carta que tienen algún formato activo. */
    private val productosVigentes: List<Producto>
        // Con [PlatoGestion.formatosDeBaja] los formatos que trae el producto son los de baja.
        get() = carta?.platos.orEmpty().filter { it.activo && !it.formatosDeBaja }.map { it.producto }

    /** Los productos activos de la carta con ese producto de inventario en la referencia guardada de un formato activo. */
    fun enLaCarta(productoStockId: String): List<String> =
        productosVigentes
            .filter { p -> p.formatos.any { f -> escandallos[f.id].orEmpty().any { it.productoStockId == productoStockId } } }
            .map { it.nombre }
            .sortedBy { it.lowercase() }

    /** Los productos activos con algún formato activo sin referencia guardada: lo que haya en la ficha no cuenta. */
    val sinReferencia: List<SinReferencia>
        get() = productosSinReferencia(productosVigentes, escandallos.filterValues { it.isNotEmpty() }.keys)

    /** [sinReferencia] por familia, todo en el orden de la carta; también las de baja, si les queda algún producto activo. */
    val sinReferenciaPorFamilia: List<Pair<FamiliaGestion, List<SinReferencia>>>
        get() {
            val porFamilia = sinReferencia.groupBy { it.producto.familiaId }
            return carta?.familias.orEmpty().sortedBy { it.familia.orden }.mapNotNull { f ->
                porFamilia[f.familia.id]?.let { suyos -> f to suyos.sortedBy { it.producto.orden } }
            }
        }

    /** Los márgenes de lo que se vende, con lo guardado: lo que haya en la ficha no cuenta. */
    val filasDeMargen: List<FilaMargen>
        get() = filasDeMargen(productosVigentes, escandallos, ::costeStock, ::nombreStock)

    /** Lo que se está editando, con las filas cuya cantidad y cuyo rendimiento se leen. */
    private val lineasEdicion: List<LineaEscandallo>
        get() = edicionEscandallo?.filas.orEmpty().mapNotNull(::leerFila)

    private fun leerFila(fila: FilaEscandallo): LineaEscandallo? {
        val unidad = stock.firstOrNull { it.id == fila.productoStockId }?.unidad ?: return null
        val cantidad = leerCantidad(fila.cantidad.trim(), unidad) ?: return null
        return fila.leerRendimiento(unidad)?.let { LineaEscandallo(fila.productoStockId, cantidad, it) }
    }

    /**
     * Coste calculado de lo que se está editando; las filas que no se leen no cuentan. Null si falta el coste de
     * alguno de sus productos.
     */
    val costeEdicion: Cents? get() = if (sinCosteEdicion.isEmpty()) costeEscandallo(lineasEdicion, ::costeStock) else null

    /** Nombres de los productos de lo que se está editando que no tienen coste, aunque su cantidad aún no se lea. */
    val sinCosteEdicion: List<String>
        get() = nombresSinCoste(edicionEscandallo?.filas.orEmpty().map { LineaEscandallo(it.productoStockId, Milesimas.CERO) })

    /** «Gasta 0,313 kg», lo que sale del almacén por unidad; null si no se pierde nada o la fila aún no se lee. */
    fun gastoDe(fila: FilaEscandallo): String? {
        val linea = leerFila(fila)?.takeIf { it.cantidad.signo > 0 && it.rendimientoMilli < RENDIMIENTO_TOTAL } ?: return null
        val unidad = stock.first { it.id == fila.productoStockId }.unidad
        return "Gasta ${textoCantidad(linea.bruta, unidad)}"
    }

    /** Margen del formato con el escandallo en edición y el precio que tiene la ficha. */
    val margenEdicion: Margen?
        get() {
            val d = edicionEscandallo ?: return null
            val f = borrador?.formatos?.getOrNull(d.indice) ?: return null
            return margenCon(f.precio, costeEdicion)
        }
}

/**
 * Una fila del escandallo en edición: el producto de stock y, tal como se escriben, la cantidad, sin la unidad, y el
 * rendimiento, en tanto por ciento.
 */
data class FilaEscandallo(
    val productoStockId: String,
    val cantidad: String,
    val rendimiento: String = textoRendimiento(RENDIMIENTO_TOTAL),
    /** El rendimiento con el que se abrió, en milésimas: si no es un tanto por ciento entero, se conserva sin tocarlo. */
    val rendimientoAbierto: Int = RENDIMIENTO_TOTAL,
) {
    /** En milésimas; en blanco es el 100 % y en «ud», siempre. Null si no es un entero entre 1 y 100. */
    fun leerRendimiento(unidad: UnidadStock): Int? {
        val texto = rendimiento.trim()
        if (!unidad.admiteDecimales || texto.isEmpty()) return RENDIMIENTO_TOTAL
        val milli = if (texto == textoRendimiento(rendimientoAbierto)) rendimientoAbierto
        else texto.takeIf { t -> t.length <= 3 && t.all { it in '0'..'9' } }?.let { it.toInt() * 10 }
        return milli?.takeIf { it in RENDIMIENTOS }
    }
}

/** El campo de los errores del rendimiento de una fila; los de la cantidad van con el id del producto. */
fun campoRendimiento(productoStockId: String): String = "$productoStockId.rendimiento"

/** El escandallo de un formato mientras se edita. Los errores van con el id del producto de stock como campo ([campoRendimiento]). */
data class EdicionEscandallo(
    /** La posición del formato en el borrador: uno nuevo no tiene id. */
    val indice: Int,
    /** «Plato · Formato». */
    val titulo: String,
    val filas: List<FilaEscandallo>,
    val errores: List<ErrorCampo> = emptyList(),
)

/** Un producto de inventario que se da de alta desde la referencia, sin existencias: lo demás se completa en Stock. */
data class AltaInventario(
    val nombre: String,
    /** Obligatoria; null = sin elegir. */
    val familiaId: String? = null,
    val tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA,
    val unidad: UnidadStock = UnidadStock.UD,
    /** En blanco es 0: la ficha avisa de que falta. */
    val coste: String = "",
    val errores: List<ErrorCampo> = emptyList(),
    val guardando: Boolean = false,
)

/** La referencia de la mercancía: se vende una unidad de lo que se compra. */
private val UNA_UNIDAD = Milesimas(1_000)

/** «Patata 0,25 kg (80 %)»; al 100 %, «Patata 0,25 kg». */
internal fun textoLineaReferencia(l: LineaEscandallo, p: ProductoStock): String =
    "${p.nombre} ${textoCantidad(l.cantidad, p.unidad)}" +
        if (l.rendimientoMilli == RENDIMIENTO_TOTAL) "" else " (${textoRendimiento(l.rendimientoMilli)} %)"

/** «Coste: 0,24 € (calculado)». */
fun textoCosteCalculado(coste: Cents): String = "Coste: ${coste.format()} (calculado)"

/** «Coste sin completar: falta el de Pan, Jamón». */
fun textoCosteSinCompletar(nombres: List<String>): String = "Coste sin completar: falta el de ${nombres.joinToString(", ")}"

/** Lo que se espera a que la lista de stock traiga un producto recién creado. */
internal const val ESPERA_LISTA_STOCK_MS = 5_000L

/** El producto de inventario existe, pero la lista no ha llegado a tiempo para añadirlo a la referencia. */
internal fun textoCreadoSinAnadir(nombre: String): String =
    "«$nombre» ya está creado en Stock, pero no se ha podido añadir: elígelo en «Añadir producto de inventario»"

internal val BorradorFormato.tieneReferencia: Boolean get() = !referencia.isNullOrEmpty()

/** El coste manual solo queda para los formatos ya guardados que siguen sin referencia: uno nuevo la exige. */
internal val BorradorFormato.conCosteManual: Boolean get() = id != null && !tieneReferencia

/** «Margen: 1,26 € · 84 %». */
fun textoMargen(m: Margen): String = "Margen: ${textoImporteYPorcentaje(m)}"

/** «1,26 € · 84 %». */
internal fun textoImporteYPorcentaje(m: Margen): String = "${m.importe.format()} · ${m.porcentaje} %"

const val TEXTO_FORMATO_RECHAZADO = "Este formato no se puede guardar: quítalo y añádelo de nuevo"

/** Un formato rechazado por su id (de otro plato o repetido) trae un UUID en el texto: no se enseña. */
private val CAMPO_FORMATO = Regex("""formato\.\d+""")

private fun paraLaPantalla(e: ErrorCampo) =
    if (CAMPO_FORMATO.matches(e.campo)) e.copy(texto = TEXTO_FORMATO_RECHAZADO) else e

private enum class Hecho(val masculino: String, val femenino: String) {
    GUARDADO("guardado", "guardada"),
    BAJA("dado de baja", "dada de baja"),
    RECUPERADO("recuperado", "recuperada"),
}

/** «Plato «Croquetas» guardado», «Familia «Bebidas» dada de baja», «Formato «Caña» recuperado». */
private fun textoHecho(tipo: TipoBaja, nombre: String, hecho: Hecho) = when (tipo) {
    TipoBaja.PLATO -> "Producto «$nombre» ${hecho.masculino}"
    TipoBaja.FAMILIA -> "Familia «$nombre» ${hecho.femenino}"
    TipoBaja.FORMATO -> "Formato «$nombre» ${hecho.masculino}"
    TipoBaja.PASE -> "Pase «$nombre» ${hecho.masculino}"
}

class CartaGestionViewModel(
    private val casos: CasosGestion,
    /** Cada minuto: lo agotado y lo ofrecido caducan a las 6:00 sin que nadie toque nada. */
    tic: Flow<Long>,
    webActiva: Flow<Boolean>,
) : VistaModeloBase() {

    private val local = MutableStateFlow(VistaCartaGestion())

    /** Los agotados vigentes desde que se abre la pantalla; los que caducan a las 6:00 se filtran por hora en [estado]. */
    private val agotados = casos.agotados.observarVigentes(casos.reloj.ahora())

    /** Los agotados con lo que se ofrece hoy, que caduca igual; se repiten con cada tic. */
    private val delDia = combine(
        agotados, casos.ofertas.observarVigentes(casos.reloj.ahora()), tic,
    ) { ag, ofertas, _ -> ag to ofertas }

    /** Los productos de stock y su coste actual, sin sus existencias: así no se reemite con cada venta. */
    private val stock = casos.consultarStock.observar()
        .map { l -> l.map { it.producto } to l.associate { it.producto.id to it.costeActual } }.distinctUntilChanged()

    /** Las familias de stock con los productos: el selector de la referencia los agrupa; sin ellas, todo es «Sin familia». */
    private val stockYFamilias = combine(stock, casos.maestrosStock.observar(TipoMaestroStock.FAMILIA)) { (productos, costes), familias ->
        Triple(productos, costes, familias)
    }

    val estado: StateFlow<VistaCartaGestion> = combine(
        casos.gestionCarta.observar(), local, delDia, casos.consultarEscandallos.observar(), stockYFamilias,
    ) { carta, l, (ag, ofertas), escandallos, (productosStock, costes, familias) ->
        l.copy(
            carta = carta,
            agotados = ag.filter { it.vigente(casos.reloj.ahora()) }.map { it.productoId }.toSet(),
            ofrecidos = ofertas.filter { it.vigente(casos.reloj.ahora()) }.map { it.productoId }.toSet(),
            familiaId = l.familiaId ?: carta.familias.minByOrNull { it.familia.orden }?.familia?.id,
            escandallos = escandallos,
            stock = productosStock,
            costesStock = costes,
            familiasStock = familias,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCartaGestion())

    init {
        // Al completar el último se cierra de verdad: solo con ocultarla, un pendiente nuevo la volvería a abrir.
        viewModelScope.launch { webActiva.collect { activa -> fijar { it.copy(webActiva = activa) } } }
        viewModelScope.launch {
            estado.collect { if (it.verSinReferencia && it.sinReferencia.isEmpty()) cerrarSinReferencia() }
        }
    }

    fun elegirFamilia(id: String) { local.value = local.value.copy(familiaId = id) }

    /** Con [platoId] nulo, un plato nuevo en la familia elegida, con los datos de la familia. */
    fun editar(platoId: String?) {
        val v = estado.value
        val carta = v.carta ?: return
        val b = if (platoId != null) {
            val guardado = BorradorPlato.desde((carta.platos.firstOrNull { it.producto.id == platoId } ?: return).producto)
            guardado.copy(formatos = guardado.formatos.map { it.copy(referencia = v.escandallos[it.id]) })
        } else {
            borradorNuevo(carta, v.familiaId, "plato")
        }
        abrirFicha(b)
    }

    /** Un producto nuevo con el nombre de esa mercancía y 1 ud de ella como referencia: falta ponerle el precio. */
    fun nuevoDesdeInventario(productoStockId: String) {
        val v = estado.value
        val carta = v.carta ?: return
        val p = v.mercancia.firstOrNull { it.id == productoStockId } ?: return
        val nuevo = borradorNuevo(carta, v.familiaId, "unidad")
        val referencia = listOf(LineaEscandallo(p.id, UNA_UNIDAD))
        abrirFicha(nuevo.copy(nombre = p.nombre, formatos = nuevo.formatos.map { it.copy(referencia = referencia) }))
    }

    /**
     * Lo que propone un producto nuevo en [familiaId]: el puesto y el pase de otro de la familia y un formato sin precio,
     * el que se llama [formato] (ya normalizado); si no lo hay, «Plato» o el primero.
     */
    private fun borradorNuevo(carta: CartaGestion, familiaId: String?, formato: String): BorradorPlato {
        val vecino = carta.platos.firstOrNull { it.producto.familiaId == familiaId }?.producto
        val maestro = carta.nombresFormato.filter { it.activo }.let { activos ->
            activos.firstOrNull { normalizar(it.nombre) == formato }
                ?: activos.firstOrNull { normalizar(it.nombre) == "plato" }
                ?: activos.minByOrNull { it.orden }
        }
        return BorradorPlato(
            null, "", familiaId.orEmpty(),
            vecino?.puestoId ?: carta.puestos.firstOrNull()?.id.orEmpty(),
            vecino?.paseId?.takeIf { id -> carta.pases.any { it.id == id && it.activo } }
                ?: carta.pases.filter { it.activo }.minByOrNull { it.orden }?.id.orEmpty(),
            10, listOf(BorradorFormato(null, maestro?.id.orEmpty(), "")), emptySet(),
            descripcion = "", fueraDeCarta = false, alergenosRevisados = false,
        )
    }

    /** Abre la ficha con [b], que queda también como original: cancelar sin tocar nada no pregunta. */
    private fun abrirFicha(b: BorradorPlato) = fijar { it.copy(borrador = b, original = b, avisos = b.avisos(), errores = emptyList()) }

    private fun fijar(cambio: (VistaCartaGestion) -> VistaCartaGestion) { local.value = cambio(local.value) }

    private fun nombreDe(tipo: TipoBaja, id: String): String? {
        val c = estado.value.carta ?: return null
        return when (tipo) {
            TipoBaja.PLATO -> c.platos.firstOrNull { it.producto.id == id }?.producto?.nombre
            TipoBaja.FAMILIA -> c.familias.firstOrNull { it.familia.id == id }?.familia?.nombre
            TipoBaja.FORMATO -> c.nombresFormato.firstOrNull { it.id == id }?.nombre
            TipoBaja.PASE -> c.pases.firstOrNull { it.id == id }?.nombre
        }
    }

    private fun noSePuede(e: ErrorCuenta.EnUso) =
        fijar { it.copy(dialogo = DialogoCarta.NoSePuede(e.titulo, e.vinculos, e.queHacer)) }

    fun pedirBaja(tipo: TipoBaja, id: String) = lanzar {
        val nombre = nombreDe(tipo, id) ?: return@lanzar
        // Lo que se sabe con la carta en pantalla se bloquea antes de preguntar; lo demás, al confirmar.
        val carta = estado.value.carta ?: return@lanzar
        val bloqueo = when (tipo) {
            TipoBaja.FORMATO -> bloqueoBajaNombreFormato(id, platosQueUsan(carta, id))
            TipoBaja.FAMILIA -> bloqueoBajaFamilia(carta.platos.filter { it.activo && it.producto.familiaId == id }.map { it.producto })
            // Las cuentas abiertas no están en pantalla: esas líneas se comprueban al confirmar.
            TipoBaja.PASE -> bloqueoBajaPase(
                id, carta.platos.filter { it.activo }.map { it.producto }, emptyList(), { "" }, carta.pases.count { it.activo },
            )
            TipoBaja.PLATO -> null
        }
        bloqueo?.let { noSePuede(it.enUso(nombre)); return@lanzar }
        val detalle = when (tipo) {
            TipoBaja.PLATO -> casos.calendario.calendario().normales
                .filter { id !in it.noDisponibles }
                .map { it.nombre }
                .takeIf { it.isNotEmpty() }
                ?.let { "Se ofrece ahora en " + it.dropLast(1).joinToString(", ").let { a -> if (a.isEmpty()) it.last() else "$a y ${it.last()}" } }
            TipoBaja.FORMATO, TipoBaja.PASE -> "No lo usa ningún producto activo"
            TipoBaja.FAMILIA -> null
        }
        fijar { it.copy(dialogo = DialogoCarta.ConfirmarBaja(tipo, id, nombre, detalle)) }
    }

    fun confirmarBaja() = lanzar {
        val d = local.value.dialogo as? DialogoCarta.ConfirmarBaja ?: return@lanzar
        fijar { it.copy(dialogo = null) }
        try {
            when (d.tipo) {
                TipoBaja.PLATO -> casos.darDeBajaPlato(d.id)
                TipoBaja.FAMILIA -> casos.darDeBajaFamilia(d.id)
                TipoBaja.FORMATO -> casos.darDeBajaNombreFormato(d.id)
                TipoBaja.PASE -> casos.darDeBajaPase(d.id)
            }
            avisar(textoHecho(d.tipo, d.nombre, Hecho.BAJA))
        } catch (e: ErrorCuenta.EnUso) {
            noSePuede(e)
        }
    }

    fun cerrarDialogo() = fijar { it.copy(dialogo = null) }

    fun cerrarFicha() = fijar {
        it.copy(borrador = null, original = null, errores = emptyList(), avisos = emptyList(), dialogo = null).sinReferencia()
    }

    fun pedirCerrarFicha() {
        val v = local.value
        if (v.guardando) return
        val n = v.edicionNombre
        if (v.borrador != null && v.borrador.copy(revisadosAhora = false) != v.original) {
            fijar { it.copy(dialogo = DialogoCarta.Descartar(v.original?.nombre?.ifBlank { null } ?: "el producto nuevo")) }
        } else if (n != null && n.conCambios) {
            fijar { it.copy(dialogo = DialogoCarta.Descartar(n.original.ifBlank { "el nombre nuevo" })) }
        } else {
            descartar()
        }
    }

    fun descartar() {
        if (local.value.guardando) return
        fijar {
            it.copy(
                borrador = null, original = null, errores = emptyList(), avisos = emptyList(), dialogo = null, edicionNombre = null,
            ).sinReferencia()
        }
    }

    /** Los errores de los formatos van por posición: si cambia su orden o su número, se quitan para no quedar junto a otro. */
    fun cambiarBorrador(b: BorradorPlato) {
        val v = local.value
        if (v.guardando) return
        val movidos = v.borrador != null && seMueven(v.borrador.formatos, b.formatos)
        val errores = v.errores
            .filterNot { movidos && it.campo.startsWith("formato.") }
            // Al marcarlo fuera de carta deja de hacer falta.
            .filterNot { b.fueraDeCarta == true && it.texto == FALTA_REFERENCIA }
        fijar { it.copy(borrador = b, avisos = b.avisos(), errores = errores) }
    }

    /** Si cambian el número o el orden. Escribir en uno no es moverlo: la lista deja de tener los mismos formatos. */
    private fun seMueven(antes: List<BorradorFormato>, ahora: List<BorradorFormato>): Boolean =
        antes.size != ahora.size ||
            (antes != ahora && antes.groupingBy { it }.eachCount() == ahora.groupingBy { it }.eachCount())

    fun guardar() {
        val v = local.value
        val b = v.borrador ?: return
        if (v.guardando) return
        fijar { it.copy(guardando = true) }
        lanzar {
            try {
                casos.guardarPlato(sinReferenciasIntactas(b, v.original))
                cerrarFicha()
                avisar(textoHecho(TipoBaja.PLATO, b.nombre.trim(), Hecho.GUARDADO))
            } catch (e: ErrorCuenta.DatosNoValidos) {
                fijar { it.copy(errores = e.errores.map(::paraLaPantalla)) }
            } catch (e: ErrorCuenta.EnUso) {
                // Los vínculos se miran con los datos ya comprobados: los errores de un intento anterior ya no valen.
                fijar { it.copy(errores = emptyList()) }
                noSePuede(e)
            } finally {
                fijar { it.copy(guardando = false) }
            }
        }
    }

    /**
     * [b] con null («no se ha tocado») en las referencias que siguen como al abrir la ficha: la que se leyó entonces
     * puede no ser ya la guardada. Solo en los formatos guardados: uno nuevo tiene que llevar la suya.
     */
    private fun sinReferenciasIntactas(b: BorradorPlato, original: BorradorPlato?): BorradorPlato {
        val leidas = original?.formatos.orEmpty().filter { it.id != null }.associate { it.id to it.referencia }
        return b.copy(formatos = b.formatos.map { if (it.id in leidas && it.referencia == leidas[it.id]) it.copy(referencia = null) else it })
    }

    // --- Referencia a inventario del formato ---

    /** Abre la referencia del formato que está en la posición [indice] de la ficha, con lo que lleva en ella. */
    fun abrirEscandallo(indice: Int) {
        if (local.value.guardando) return
        val v = estado.value
        val b = local.value.borrador ?: return
        val f = b.formatos.getOrNull(indice) ?: return
        val nombreFormato = v.carta?.nombresFormato?.firstOrNull { it.id == f.nombreId }?.nombre.orEmpty()
        val titulo = listOf(b.nombre.trim().ifEmpty { "Nuevo producto" }, nombreFormato).filter { it.isNotEmpty() }.joinToString(" · ")
        val filas = f.referencia.orEmpty().map { l ->
            FilaEscandallo(l.productoStockId, textoEditable(l.cantidad), textoRendimiento(l.rendimientoMilli), l.rendimientoMilli)
        }
        // Un alta a medias era de la referencia anterior: si siguiera, su producto caería en esta.
        fijar { it.copy(edicionEscandallo = EdicionEscandallo(indice, titulo, filas), altaInventario = null) }
    }

    fun cerrarEscandallo() = fijar { it.sinReferencia() }

    /** Con la ventana de la referencia se cierra también el alta que tuviera encima. */
    private fun VistaCartaGestion.sinReferencia() = copy(edicionEscandallo = null, altaInventario = null)

    private fun cambiarFilas(cambio: (List<FilaEscandallo>) -> List<FilaEscandallo>) = fijar { v ->
        v.copy(edicionEscandallo = v.edicionEscandallo?.let { d -> d.copy(filas = cambio(d.filas), errores = emptyList()) })
    }

    /** Añade una fila vacía; solo con un producto de los que ofrece `opcionesIngrediente`. */
    fun anadirIngrediente(productoStockId: String) {
        if (estado.value.opcionesIngrediente.none { it.id == productoStockId }) return
        cambiarFilas { it + FilaEscandallo(productoStockId, "") }
    }

    fun quitarIngrediente(productoStockId: String) = cambiarFilas { filas -> filas.filter { it.productoStockId != productoStockId } }

    fun cambiarCantidadIngrediente(productoStockId: String, texto: String) = cambiarFilas { filas ->
        filas.map { if (it.productoStockId == productoStockId) it.copy(cantidad = texto) else it }
    }

    fun cambiarRendimientoIngrediente(productoStockId: String, texto: String) = cambiarFilas { filas ->
        filas.map { if (it.productoStockId == productoStockId) it.copy(rendimiento = texto) else it }
    }

    /**
     * Deja la referencia en la ficha, sin escribir en la base: la guarda [guardar] con el producto. Las cantidades se
     * leen aquí con [leerCantidad] («Cantidad no válida» en su fila), y el rendimiento igual, así que el borrador solo
     * lleva lo leído. Sin filas, el formato vuelve a quedar sin referencia, salvo que ya tuviera una guardada: esa no se
     * puede quitar.
     */
    fun aceptarEscandallo() {
        val v = local.value
        val d = v.edicionEscandallo ?: return
        val b = v.borrador ?: return
        val f = b.formatos.getOrNull(d.indice) ?: return
        val productos = estado.value.stock.associateBy { it.id }
        val errores = mutableListOf<ErrorCampo>()
        val lineas = d.filas.mapNotNull { fila ->
            val p = productos[fila.productoStockId]
            val cantidad = p?.let { leerCantidad(fila.cantidad.trim(), it.unidad) }?.takeIf { it.signo > 0 }
            if (cantidad == null) errores += ErrorCampo(fila.productoStockId, MENSAJE_CANTIDAD)
            val rendimiento = p?.let { fila.leerRendimiento(it.unidad) }
            if (p != null && rendimiento == null) {
                errores += ErrorCampo(campoRendimiento(p.id), ErrorEscandallo.RendimientoNoValido(p.id, p.nombre).mensaje)
            }
            if (cantidad == null || rendimiento == null) null else LineaEscandallo(fila.productoStockId, cantidad, rendimiento)
        }
        val teniaGuardada = v.original?.formatos?.any { it.id != null && it.id == f.id && it.tieneReferencia } == true
        if (d.filas.isEmpty() && teniaGuardada) errores += ErrorCampo(CAMPO_GENERAL, REFERENCIA_NO_SE_QUITA)
        if (errores.isNotEmpty()) {
            fijar { it.copy(edicionEscandallo = d.copy(errores = errores)) }
            return
        }
        // Sin líneas, null y no una lista vacía: así la ficha queda como se abrió y no pregunta por descartar.
        val formatos = b.formatos.mapIndexed { i, x -> if (i == d.indice) x.copy(referencia = lineas.ifEmpty { null }) else x }
        cambiarBorrador(b.copy(formatos = formatos))
        fijar { it.sinReferencia().copy(errores = it.errores.filter { e -> e.campo != "formato.${d.indice}.referencia" }) }
    }

    // --- Alta de un producto de inventario desde la referencia ---

    /** «Crear producto de inventario» del selector, con el [nombre] que se había buscado. Solo con la referencia abierta. */
    fun abrirAltaInventario(nombre: String) = fijar { v ->
        if (v.edicionEscandallo == null || v.altaInventario?.guardando == true) v
        else v.copy(altaInventario = AltaInventario(nombre.trim()))
    }

    fun cambiarAltaInventario(a: AltaInventario) = fijar { v ->
        if (v.altaInventario == null || v.altaInventario.guardando) v
        else v.copy(altaInventario = a.copy(errores = emptyList(), guardando = false))
    }

    fun cerrarAltaInventario() = fijar { v -> if (v.altaInventario?.guardando == true) v else v.copy(altaInventario = null) }

    /**
     * Da de alta el producto en Stock, sin existencias, y lo añade a la referencia. Se guarda en el momento: si luego se
     * descarta la ficha, el producto se queda.
     *
     * Mientras trabaja nadie cambia el alta, así que [enCurso] sigue siendo el mismo objeto; si ya no lo es, se cerró la
     * referencia (o se abrió otra) y a esa no se le añade nada.
     */
    fun guardarAltaInventario() {
        val d = local.value.altaInventario ?: return
        if (d.guardando) return
        val coste = if (d.coste.isBlank()) Cents.ZERO else leerImporte(d.coste)
        if (coste == null) {
            fijar { it.copy(altaInventario = d.copy(errores = listOf(ErrorCampo("coste", MENSAJE_COSTE)))) }
            return
        }
        val enCurso = d.copy(errores = emptyList(), guardando = true)
        fijar { it.copy(altaInventario = enCurso) }
        lanzar {
            try {
                val id = casos.altaProductoStock(d.nombre, d.unidad, coste, Milesimas.CERO, minimo = null, familiaId = d.familiaId, tipo = d.tipo)
                avisar("Producto de inventario «${d.nombre.trim()}» creado")
                anadirRecienCreado(id, enCurso)
            } catch (e: ErrorCuenta.DatosNoValidos) {
                fallarAlta(enCurso, e.errores)
            } catch (e: ErrorCuenta) {
                fallarAlta(enCurso, listOf(ErrorCampo(CAMPO_GENERAL, e.message ?: MENSAJE_FALLO_INESPERADO)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("CartaGestionViewModel", "Fallo inesperado al crear un producto de inventario", e)
                fallarAlta(enCurso, listOf(ErrorCampo(CAMPO_GENERAL, MENSAJE_FALLO_INESPERADO)))
            } finally {
                if (esLaDeAhora(enCurso)) fijar { it.copy(altaInventario = d) }
            }
        }
    }

    private fun esLaDeAhora(enCurso: AltaInventario) = local.value.altaInventario === enCurso

    /**
     * [anadirIngrediente] solo admite los productos de la lista, y el recién creado puede no haber llegado aún: se espera
     * a que llegue. Si tarda demasiado se dice en la referencia, porque el producto ya existe y repetir el alta fallaría.
     */
    private suspend fun anadirRecienCreado(id: String, enCurso: AltaInventario) {
        val haLlegado = withTimeoutOrNull(ESPERA_LISTA_STOCK_MS) { estado.first { v -> v.stock.any { it.id == id } } } != null
        if (!esLaDeAhora(enCurso)) return
        fijar { it.copy(altaInventario = null) }
        if (haLlegado) {
            anadirIngrediente(id)
        } else {
            val aviso = ErrorCampo(CAMPO_GENERAL, textoCreadoSinAnadir(enCurso.nombre.trim()))
            fijar { v -> v.copy(edicionEscandallo = v.edicionEscandallo?.copy(errores = listOf(aviso))) }
        }
    }

    /** Los errores, en el alta; si ya se cerró, en el aviso general. */
    private fun fallarAlta(enCurso: AltaInventario, errores: List<ErrorCampo>) {
        if (esLaDeAhora(enCurso)) fijar { it.copy(altaInventario = enCurso.copy(errores = errores, guardando = false)) }
        else avisar(errores.first().texto)
    }

    fun recuperar(id: String) = lanzar {
        val nombre = nombreDe(TipoBaja.PLATO, id).orEmpty()
        try { casos.recuperarPlato(id); avisar(textoHecho(TipoBaja.PLATO, nombre, Hecho.RECUPERADO)) } catch (e: ErrorCuenta.EnUso) { noSePuede(e) }
    }

    fun marcarAgotado(id: String, nombre: String) = lanzar { casos.marcarAgotado(id, nombre) }
    fun quitarAgotado(id: String, nombre: String) = lanzar { casos.quitarAgotado(id, nombre) }
    fun ofrecerHoy(id: String, nombre: String) = lanzar { casos.ofrecerHoy(id, nombre) }
    fun dejarDeOfrecer(id: String, nombre: String) = lanzar { casos.dejarDeOfrecer(id, nombre) }

    fun recuperarFamilia(id: String) = lanzar {
        val nombre = nombreDe(TipoBaja.FAMILIA, id).orEmpty()
        try { casos.recuperarFamilia(id); avisar(textoHecho(TipoBaja.FAMILIA, nombre, Hecho.RECUPERADO)) } catch (e: ErrorCuenta.EnUso) { noSePuede(e) }
    }

    fun recuperarFormato(id: String) = lanzar {
        val nombre = nombreDe(TipoBaja.FORMATO, id).orEmpty()
        try { casos.recuperarNombreFormato(id); avisar(textoHecho(TipoBaja.FORMATO, nombre, Hecho.RECUPERADO)) } catch (e: ErrorCuenta.EnUso) { noSePuede(e) }
    }
    fun moverFormato(id: String, arriba: Boolean) = lanzar { casos.moverNombreFormato(id, arriba) }
    fun abrirFormatos() = fijar { it.copy(verFormatos = true) }
    fun cerrarFormatos() = fijar { it.copy(verFormatos = false) }

    fun recuperarPase(id: String) = lanzar {
        val nombre = nombreDe(TipoBaja.PASE, id).orEmpty()
        try { casos.recuperarPase(id); avisar(textoHecho(TipoBaja.PASE, nombre, Hecho.RECUPERADO)) } catch (e: ErrorCuenta.EnUso) { noSePuede(e) }
    }
    fun moverPase(id: String, arriba: Boolean) = lanzar { casos.moverPase(id, arriba) }
    /** «Sale al enviar» vale para lo que se envíe desde ahora; lo que ya espera se marcha a mano. */
    fun cambiarMarchaPase(id: String, marcha: Boolean) = lanzar {
        val p = estado.value.carta?.pases?.firstOrNull { it.id == id } ?: return@lanzar
        casos.guardarPase(id, p.nombre, marcha, p.avisoMinutos)
    }
    fun abrirAviso(id: String) {
        val p = estado.value.carta?.pases?.firstOrNull { it.id == id } ?: return
        fijar { it.copy(edicionAviso = EdicionAviso(id, p.nombre, p.avisoMinutos?.toString().orEmpty()), errores = emptyList()) }
    }
    fun cambiarAviso(texto: String) {
        if (texto.length <= 3 && texto.all { it.isDigit() }) fijar { v -> v.copy(edicionAviso = v.edicionAviso?.copy(texto = texto)) }
    }
    fun cerrarAviso() = fijar { it.copy(edicionAviso = null, errores = emptyList()) }
    fun quitarAviso() = escribirAviso(null)
    fun guardarAviso() = escribirAviso(local.value.edicionAviso?.texto?.toIntOrNull())

    private fun escribirAviso(minutos: Int?) = lanzar {
        val a = local.value.edicionAviso ?: return@lanzar
        val p = estado.value.carta?.pases?.firstOrNull { it.id == a.id } ?: return@lanzar
        try {
            casos.guardarPase(p.id, p.nombre, p.marchaAlEnviar, minutos)
            cerrarAviso()
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { it.copy(errores = e.errores) }
        }
    }

    /** Guarda la carta en Descargas y avisa con el nombre del fichero. */
    fun exportarCarta() {
        // Se marca antes de lanzar, en el mismo hilo: un segundo toque ya la ve ocupada.
        if (local.value.exportando) return
        fijar { it.copy(exportando = true) }
        lanzar {
            try {
                avisar("Guardado en Descargas: ${casos.exportarCarta.guardarCsv()}")
            } finally {
                fijar { it.copy(exportando = false) }
            }
        }
    }

    fun abrirPases() = fijar { it.copy(verPases = true) }
    fun cerrarPases() = fijar { it.copy(verPases = false) }
    fun abrirSinReferencia() {
        if (estado.value.sinReferencia.isNotEmpty()) fijar { it.copy(verSinReferencia = true, verMargenes = false) }
    }
    fun cerrarSinReferencia() = fijar { it.copy(verSinReferencia = false) }

    /** Una sola lista a la vez: con las dos no se sabría a cuál se vuelve al cerrar la ficha. */
    fun abrirMargenes() = fijar { it.copy(verMargenes = true, verSinReferencia = false) }
    fun cerrarMargenes() = fijar { it.copy(verMargenes = false) }

    fun editarNombre(tipo: TipoBaja, id: String?) {
        val actual = id?.let { nombreDe(tipo, it) }.orEmpty()
        val enWeb = tipo != TipoBaja.FAMILIA ||
            estado.value.carta?.familias?.firstOrNull { it.familia.id == id }?.familia?.enWeb ?: true
        fijar { it.copy(edicionNombre = EdicionNombre(tipo, id, actual, actual, enWeb), errores = emptyList()) }
    }

    fun cambiarNombre(texto: String) = fijar { v -> v.copy(edicionNombre = v.edicionNombre?.copy(texto = texto)) }

    fun cambiarEnWeb(enWeb: Boolean) = fijar { v -> v.copy(edicionNombre = v.edicionNombre?.copy(enWeb = enWeb)) }

    fun guardarNombre() = lanzar {
        val n = local.value.edicionNombre ?: return@lanzar
        val carta = estado.value.carta
        if (n.tipo == TipoBaja.FORMATO && n.id != null && n.texto.trim() != n.original && carta != null) {
            val usan = platosQueUsan(carta, n.id).size
            if (usan > 0) {
                // Antes de preguntar, el nombre tiene que valer: si no, el error va al campo.
                val otros = carta.nombresFormato.filter { it.activo && it.id != n.id }.map { it.nombre }
                val errores = erroresNombreFormato(n.texto, otros)
                if (errores.isNotEmpty()) {
                    fijar { it.copy(errores = errores) }
                    return@lanzar
                }
                fijar { it.copy(dialogo = DialogoCarta.ConfirmarRenombre(n.id, n.original, n.texto.trim(), usan)) }
                return@lanzar
            }
        }
        escribirNombre(n)
    }

    fun confirmarRenombre() = lanzar {
        val n = local.value.edicionNombre ?: return@lanzar
        fijar { it.copy(dialogo = null) }
        escribirNombre(n)
    }

    private suspend fun escribirNombre(n: EdicionNombre) {
        try {
            when (n.tipo) {
                TipoBaja.FAMILIA -> { casos.guardarFamilia(n.id, n.texto, enWeb = n.enWeb); avisar(textoHecho(n.tipo, n.texto.trim(), Hecho.GUARDADO)) }
                TipoBaja.FORMATO -> { casos.guardarNombreFormato(n.id, n.texto); avisar(textoHecho(n.tipo, n.texto.trim(), Hecho.GUARDADO)) }
                TipoBaja.PASE -> {
                    val p = n.id?.let { id -> estado.value.carta?.pases?.firstOrNull { it.id == id } }
                    casos.guardarPase(n.id, n.texto, p?.marchaAlEnviar ?: false, p?.avisoMinutos)
                    avisar(textoHecho(n.tipo, n.texto.trim(), Hecho.GUARDADO))
                }
                TipoBaja.PLATO -> Unit
            }
            fijar { it.copy(edicionNombre = null, errores = emptyList()) }
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { it.copy(errores = e.errores) }
        }
    }
}
