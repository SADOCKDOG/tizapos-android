package es.laterraza.tpv.ui.core.gestion

import android.util.Log
import es.laterraza.tpv.application.inventario.DetalleMovimiento
import es.laterraza.tpv.application.inventario.ProductoConExistencias
import es.laterraza.tpv.application.inventario.ResultadoVistaPrevia
import es.laterraza.tpv.application.inventario.ResumenImportacion
import es.laterraza.tpv.application.inventario.textoCosteStock
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.ErrorElaboracion
import es.laterraza.tpv.domain.inventario.EstadoCoste
import es.laterraza.tpv.domain.inventario.GeneroFichero
import es.laterraza.tpv.domain.inventario.MaestroStock
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.VistaPreviaGeneros
import es.laterraza.tpv.domain.inventario.leerCantidad
import es.laterraza.tpv.domain.inventario.textoCantidad
import es.laterraza.tpv.domain.inventario.textoNumero
import es.laterraza.tpv.domain.inventario.trasEntrada
import es.laterraza.tpv.domain.inventario.ultimaCompraTras
import es.laterraza.tpv.domain.inventario.valorMovimiento
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.cobro.leerImporte
import java.text.Collator
import java.text.Normalizer
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import es.laterraza.tpv.domain.inventario.bajoMinimos as estaBajoMinimos
import es.laterraza.tpv.domain.inventario.costeActual as costeActualDe
import es.laterraza.tpv.domain.inventario.valor as valorDe

/** Lo que se dice de una cantidad que no se puede leer: más de tres decimales, decimales en ud o no es un número. */
internal const val MENSAJE_CANTIDAD = "Cantidad no válida"

/** Lo que se dice de un coste que no se puede leer. */
internal const val MENSAJE_COSTE = "Escribe un importe en euros, por ejemplo 1,20"

/** Lo que se dice si la corrección no dice si suma o resta. */
internal const val MENSAJE_SIGNO = "Elige si se suma o se resta"

/** Lo que se dice si la merma no tiene motivo: no hay ninguno marcado de partida. */
internal const val MENSAJE_MOTIVO = "Elige un motivo"

/** «+12 ud», «-0,5 kg» o «0 kg»: la cantidad de un movimiento con su signo. La usa también el Registro. */
internal fun textoConSigno(cantidad: Milesimas, unidad: UnidadStock): String =
    (if (cantidad.value > 0) "+" else "") + textoCantidad(cantidad, unidad)

/** Un coste a 0 es que no se sabe. */
internal const val SIN_COSTE = "Sin coste"

private fun textoCosteOSinCoste(coste: Cents, unidad: UnidadStock): String =
    if (coste.isPositive()) textoCosteStock(coste, unidad) else SIN_COSTE

/** Una cantidad tal como se teclearía, sin la unidad: «1,25» o «12». */
internal fun textoEditable(cantidad: Milesimas): String = textoNumero(cantidad)

/** Una fila de Gestión › Stock: el producto con sus existencias y lo que se enseña de él. */
data class FilaStock(
    val producto: ProductoStock,
    val existencias: Milesimas,
    val costeActual: Cents,
    /** Ver [ProductoConExistencias.costeMedio]. */
    val costeMedio: Cents? = null,
) {
    /** «1,25 kg». */
    val textoExistencias: String get() = textoCantidad(existencias, producto.unidad)

    /** El coste actual: «0,80 €/kg» o «Sin coste». */
    val textoCoste: String get() = textoCosteOSinCoste(costeActual, producto.unidad)

    private val esElaboracion: Boolean get() = producto.tipo == TipoArticulo.ELABORACION_PROPIA

    /**
     * «Coste medio: 1,50 €/ud · Última compra: 2,00 €/ud» («Último lote» en una elaboración propia), «Coste: 2,00 €/ud»
     * si coinciden o «Sin coste».
     */
    val textoCosteFicha: String
        get() = when {
            !costeActual.isPositive() -> SIN_COSTE
            costeActual == producto.coste -> "Coste: $textoCoste"
            else -> "Coste medio: $textoCoste · ${if (esElaboracion) "Último lote" else "Última compra"}: ${textoCosteStock(producto.coste, producto.unidad)}"
        }

    /** Cómo quedaría el coste tras una entrada de [cantidad] a [coste]; null si no cambia. */
    fun avisoEntrada(cantidad: Milesimas, coste: Cents): String? {
        val estado = EstadoCoste(existencias, costeMedio).trasEntrada(cantidad, coste, producto.coste)
        val despues = costeActualDe(estado, ultimaCompraTras(coste, anterior = producto.coste))
        return when {
            despues == costeActual -> null
            !costeActual.isPositive() -> "El coste será ${textoCosteStock(despues, producto.unidad)}"
            else -> "${nombreCoste()} pasará de ${costeActual.format()} a ${textoCosteStock(despues, producto.unidad)}"
        }
    }

    /** Lo mismo para una entrada a 0 €, diciendo también si el coste no cambia. */
    fun avisoRegalo(cantidad: Milesimas): String = avisoEntrada(cantidad, Cents.ZERO) ?: when {
        !costeActual.isPositive() -> "El producto seguirá sin coste"
        costeMedio != null -> "${nombreCoste()} seguirá en $textoCoste"
        else -> "${nombreCoste()} seguirá en $textoCoste, ${if (esElaboracion) "el del último lote" else "el de la última compra"}"
    }

    /** Sin media, el coste actual es el de la última compra. */
    private fun nombreCoste() = if (costeMedio != null) "El coste medio" else "El coste"

    /** Existencias × coste actual, al céntimo; 0 con existencias negativas. */
    val valor: Cents get() = valorDe(existencias, costeActual)

    /** Solo en los activos: uno de baja no se repone. */
    val bajoMinimos: Boolean get() = producto.activo && estaBajoMinimos(existencias, producto.minimo)

    /** Se enseñan en rojo. */
    val negativas: Boolean get() = existencias.value < 0
}

/** Un apunte del libro, con sus textos ya escritos. */
data class LineaLibro(
    val fecha: String,
    /**
     * «Existencia inicial», «Entrada», «Corrección», «Venta · T-000123» («Venta» si no se encuentra la venta),
     * «Merma · Rotura», «Merma · Anulación · Rotura o caída · I1» (con la nota de la merma automática), «Recuento»,
     * «Coste cambiado», «Elaboración» o «Elaboración deshecha», estos dos tanto en lo elaborado como en lo gastado.
     */
    val tipo: String,
    /** Con signo y unidad: «+5 kg», «-0,5 kg»; null en un cambio de coste, que no mueve existencias. */
    val cantidad: String?,
    /**
     * «1,30 €/kg» en la existencia inicial, las entradas, las ventas, las correcciones y los cambios de coste (a 0, en la
     * inicial, los cambios y las elaboraciones, «Sin coste»); en las mermas y los recuentos, su valor («0,60 €»); null en
     * las ventas y correcciones que no lo saben y en una elaboración deshecha.
     */
    val coste: String?,
    /** El motivo y la nota, o null si no lleva ninguno (la nota de una merma automática ya va en [tipo]). */
    val detalle: String?,
    val quien: String,
    /** En un lote, «Con: Aceite 1 L, Ajo 0,1 kg»; en uno deshecho, «Vuelve al inventario: …»; null en lo demás. */
    val gastado: String? = null,
) {
    /** La línea principal: «Entrada · +5 kg · 1,30 €/kg» o «Venta · T-000123 · -0,4 L». */
    val titulo: String get() = listOfNotNull(tipo, cantidad, coste).joinToString(" · ")
}

/** Movimientos por página del libro de la ficha (spec §6). */
internal const val PAGINA_LIBRO = 50

/**
 * La ficha de un producto: sus datos, «Se usa en» («Plato · Formato» de los escandallos que lo llevan) y su libro,
 * del más reciente al más antiguo, de 50 en 50; [hayMas] mientras la última página llegó llena («Ver más»).
 */
data class FichaStock(
    val fila: FilaStock,
    val libro: List<LineaLibro>,
    val usadoEn: List<String> = emptyList(),
    val hayMas: Boolean = false,
    /** Lo que salió en el último lote, si se puede deshacer; null si no. */
    val loteADeshacer: Milesimas? = null,
)

data class AltaStockDialogo(
    val nombre: String = "",
    val unidad: UnidadStock = UnidadStock.UD,
    val coste: String = "",
    val inicial: String = "",
    val minimo: String = "",
    /** La clasificación: la familia es obligatoria (null = sin elegir); el proveedor y la ubicación son opcionales. */
    val familiaId: String? = null,
    val tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA,
    val proveedorId: String? = null,
    val ubicacionId: String? = null,
    val errores: List<ErrorCampo> = emptyList(),
    val guardando: Boolean = false,
)

data class EntradaStockDialogo(
    val cantidad: String = "",
    /** Rellenado con lo último que se pagó, no con la media: es lo que se suele volver a pagar. */
    val coste: String = "",
    val nota: String = "",
    val errores: List<ErrorCampo> = emptyList(),
    val guardando: Boolean = false,
    /** Con coste 0 se pregunta antes de guardar. */
    val confirmarSinCoste: Boolean = false,
)

data class CorreccionStockDialogo(
    /** true suma, false resta; null hasta que se elige. */
    val sumar: Boolean? = null,
    val cantidad: String = "",
    val motivo: MotivoCorreccionStock = MotivoCorreccionStock.ERROR,
    val nota: String = "",
    val errores: List<ErrorCampo> = emptyList(),
    val guardando: Boolean = false,
)

data class MermaStockDialogo(
    val cantidad: String = "",
    /** Ninguno marcado de partida: hay que elegirlo. */
    val motivo: MotivoMermaStock? = null,
    val nota: String = "",
    val errores: List<ErrorCampo> = emptyList(),
    val guardando: Boolean = false,
)

/** Lo que se dice si el fichero de géneros no se puede leer: un fallo del disco, no un fichero mal escrito. */
internal const val MENSAJE_LEER_GENEROS = "No se ha podido leer el fichero de géneros"

/**
 * El diálogo «Importar géneros». Mientras se lee el fichero, [vistaPrevia] es null; luego lleva lo que dio la vista
 * previa y, tras «Importar», el [resumen]. [fallo] es un error inesperado (del disco o de la base) o de permiso: se dice
 * dentro del diálogo, que taparía el aviso general.
 */
data class ImportacionDialogo(
    val vistaPrevia: ResultadoVistaPrevia? = null,
    val importando: Boolean = false,
    val resumen: ResumenImportacion? = null,
    val fallo: String? = null,
) {
    private val vista: VistaPreviaGeneros? get() = (vistaPrevia as? ResultadoVistaPrevia.Lista)?.vista

    /** Los géneros que se darían de alta, si el fichero es válido. */
    val nuevos: List<GeneroFichero> get() = vista?.nuevos.orEmpty()

    /** Las entradas del fichero que reclasificarían un producto de la tablet. */
    val aReclasificar: List<GeneroFichero> get() = vista?.aReclasificar?.mapNotNull { it.fichero }.orEmpty()

    /**
     * Hay algo que dar de alta o reclasificar, no ha fallado nada, aún no se ha importado y el fichero no nombra
     * familias ni ubicaciones que no existan: con alguna desconocida no se importa nada.
     */
    val sePuedeImportar: Boolean
        get() = (nuevos.isNotEmpty() || aReclasificar.isNotEmpty()) && vista?.hayDesconocidas != true &&
            resumen == null && fallo == null && !importando
}

/** Lo que enseña Gestión › Stock: la lista (con su ficha y diálogos) o una de las pantallas que salen de ella. */
enum class SubpantallaStock { LISTA, RECUENTO, RECUENTOS, MERMAS }

/** Nombre, coste, mínimo y clasificación (con la de ahora de partida): la unidad no se cambia. */
data class CambiarStockDialogo(
    val nombre: String,
    val coste: String,
    val minimo: String,
    val familiaId: String? = null,
    val tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA,
    val proveedorId: String? = null,
    val ubicacionId: String? = null,
    val errores: List<ErrorCampo> = emptyList(),
    val guardando: Boolean = false,
    /** El texto que se puso en [coste] al abrir: si sigue igual, el coste no se toca. */
    val costeAlAbrir: String = coste,
)

/** Dar de alta o cambiar el nombre de un maestro: [id] es null en uno nuevo. [error] es lo que dijo el caso de uso. */
data class EdicionMaestro(
    val id: String?,
    val texto: String,
    val error: String? = null,
    val guardando: Boolean = false,
)

/**
 * La lista de familias, proveedores o ubicaciones. [edicion] es el diálogo del nombre, encima de la lista; [error] es
 * lo que rechazó una baja, una recuperación o un cambio de orden (la lista sigue abierta).
 */
data class MaestrosDialogo(
    val tipo: TipoMaestroStock,
    val edicion: EdicionMaestro? = null,
    val error: String? = null,
)

/** El chip «Sin familia» del filtro: no es el id de ninguna familia. */
internal const val SIN_FAMILIA_ID = "sin-familia"

data class VistaStock(
    /** Todos: los activos por nombre y, al final, los de baja. */
    val productos: List<FilaStock> = emptyList(),
    val busqueda: String = "",
    val ocultarBaja: Boolean = false,
    val ficha: FichaStock? = null,
    val alta: AltaStockDialogo? = null,
    /** La ventana «Elaborar», sobre la elaboración propia de la ficha. */
    val elaborar: ElaborarStockDialogo? = null,
    /** Se está preguntando «¿Deshacer el último lote?». */
    val confirmarDeshacer: Boolean = false,
    val entrada: EntradaStockDialogo? = null,
    val correccion: CorreccionStockDialogo? = null,
    val merma: MermaStockDialogo? = null,
    val cambiar: CambiarStockDialogo? = null,
    /** Se está preguntando «¿Dar de baja?» sobre el producto de la ficha. */
    val confirmarBaja: Boolean = false,
    /**
     * Lo que ha fallado en la ficha (dar de baja, recuperar, «Ver más» o un guardado cuyo diálogo ya se cerró): se
     * enseña dentro de la ficha, que taparía el aviso general, y se borra al cerrarla o con la acción siguiente.
     */
    val errorFicha: String? = null,
    /** La lista o, en su lugar, el recuento, los recuentos pasados o el informe de mermas. */
    val subpantalla: SubpantallaStock = SubpantallaStock.LISTA,
    /** «Importar géneros»: la vista previa del fichero y, tras importar, el resumen. */
    val importacion: ImportacionDialogo? = null,
    /** Todos los maestros, también los de baja y por su orden. */
    val familias: List<MaestroStock> = emptyList(),
    val proveedores: List<MaestroStock> = emptyList(),
    val ubicaciones: List<MaestroStock> = emptyList(),
    /** El chip marcado: null = «Todas», [SIN_FAMILIA_ID] o el id de una familia. */
    val familiaFiltro: String? = null,
    /** La lista de familias, proveedores o ubicaciones, si está abierta. */
    val maestros: MaestrosDialogo? = null,
) {
    /** Los de ese tipo, por su orden. */
    fun listaDe(tipo: TipoMaestroStock): List<MaestroStock> = when (tipo) {
        TipoMaestroStock.FAMILIA -> familias
        TipoMaestroStock.PROVEEDOR -> proveedores
        TipoMaestroStock.UBICACION -> ubicaciones
    }

    /** Cómo quedará el coste con la entrada que se está escribiendo; null si falta algo por leer o no cambia. */
    val avisoEntrada: String?
        get() {
            val fila = ficha?.fila ?: return null
            // Mientras se guarda, la ficha puede llevar ya la entrada y se contaría dos veces.
            val d = entrada?.takeUnless { it.guardando } ?: return null
            val cantidad = leerCantidad(d.cantidad.trim(), fila.producto.unidad)?.takeIf { it.value > 0 } ?: return null
            return leerImporte(d.coste)?.let { fila.avisoEntrada(cantidad, it) }
        }

    /** Lo que se pregunta antes de guardar una entrada a 0 €. */
    val preguntaRegalo: String
        get() {
            val fila = ficha?.fila
            val cantidad = fila?.let { leerCantidad(entrada?.cantidad.orEmpty().trim(), it.producto.unidad) }
            return listOfNotNull("¿Entrada sin coste?", cantidad?.let { fila.avisoRegalo(it) }).joinToString(" ")
        }

    private fun sinFamilia(familiaId: String?) = familiaId == null || familias.none { it.id == familiaId }

    /** Los productos que se enseñarían sin el buscador ni el chip: sin los de baja si se ocultan. */
    private val sinOcultos: List<FilaStock> get() = if (ocultarBaja) productos.filter { it.producto.activo } else productos

    /** Las familias que tienen algún producto de los que se enseñan y la marcada: son los chips del filtro. */
    val familiasConProductos: List<MaestroStock>
        get() = familias.filter { f -> f.id == familiaFiltro || sinOcultos.any { it.producto.familiaId == f.id } }

    /** Hay productos sin familia (o con una que no se conoce) de los que se enseñan, o está marcado: sale «Sin familia». */
    val haySinFamilia: Boolean
        get() = familiaFiltro == SIN_FAMILIA_ID || sinOcultos.any { sinFamilia(it.producto.familiaId) }

    /** Hay un diálogo de guardar abierto (alta, elaborar, entrada, corrección, merma o cambiar datos). */
    val hayDialogo: Boolean
        get() = alta != null || elaborar != null || entrada != null || correccion != null || merma != null || cambiar != null

    /** Los que se enseñan: los que casan con el buscador y el chip de la familia y, si se ocultan, sin los de baja. */
    val visibles: List<FilaStock>
        get() = productos.filter {
            (!ocultarBaja || it.producto.activo) && coincideConTexto(it.producto.nombre, busqueda) && enElFiltro(it.producto.familiaId)
        }

    private fun enElFiltro(familiaId: String?) = when (familiaFiltro) {
        null -> true
        SIN_FAMILIA_ID -> sinFamilia(familiaId)
        else -> familiaId == familiaFiltro
    }

    /** [visibles] por familia, con su cabecera. */
    val grupos: List<Pair<String, List<FilaStock>>>
        get() = agruparPorFamilia(visibles, { it.producto.familiaId }, familias)

    /** La suma del valor de los activos, con el buscador o sin él. */
    val valorAlmacen: Cents
        get() = productos.filter { it.producto.activo }.fold(Cents.ZERO) { total, f -> total + f.valor }
}

private val ESPANOL: Locale = Locale.forLanguageTag("es-ES")

/** En minúsculas y sin tildes ni diéresis, para buscar. */
internal fun sinTildes(texto: String): String =
    Normalizer.normalize(texto, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(ESPANOL)

/** Por nombre, sin distinguir mayúsculas ni tildes; los de baja al final. */
private fun ordenados(productos: List<FilaStock>): List<FilaStock> {
    val collator = Collator.getInstance(ESPANOL).apply { strength = Collator.PRIMARY }
    return productos.sortedWith(compareBy<FilaStock> { !it.producto.activo }.thenComparator { a, b -> collator.compare(a.producto.nombre, b.producto.nombre) })
}

private val FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/**
 * Gestión › Stock: la lista de productos con sus existencias, su coste, su valor y la marca «Bajo mínimos», con un
 * buscador y el valor del almacén al pie; el alta; y la ficha con su libro, desde donde se apuntan entradas y
 * correcciones, se cambian los datos y se da de baja o se recupera. Solo se ve dentro de Gestión (el encargado).
 *
 * Como en [ClientesViewModel], crear el ViewModel no consulta nada; la pestaña empieza a mirar al abrirse ([abrir])
 * y deja de hacerlo al cerrarse ([cerrar]). La lista y la ficha se refrescan solas con cada cambio.
 *
 * Los diálogos llevan `guardando`: mientras trabajan, guardar no hace nada y la pantalla desactiva el botón.
 */
class StockViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaStock())
    val estado: StateFlow<VistaStock> = _estado.asStateFlow()

    private var carga: Job? = null
    private var cargaFicha: Job? = null
    private var cargaImportacion: Job? = null
    private var cargaMaestros: Job? = null

    /** La lectura del último lote que abre la ventana «Elaborar». */
    private var cargaElaborar: Job? = null

    /**
     * Cuenta las ventanas «Elaborar» abiertas. Al salir de la pestaña se cierran aunque estén guardando: con él, ese
     * guardado no cierra ni pone sus errores en otra que se haya abierto después.
     */
    private var ventanaElaborar = 0

    /** La acción de la lista de maestros que está en marcha: mientras dure, otro toque no hace nada. */
    private var accionMaestroEnCurso: Job? = null

    /** Al abrir la pestaña: empieza a mirar los productos. */
    fun abrir() {
        if (carga != null) return
        carga = lanzar {
            casos.consultarStock.observar().collect { lista ->
                _estado.update { it.copy(productos = ordenados(lista.map(::fila))) }
            }
        }
        cargaMaestros = lanzar {
            combine(
                casos.maestrosStock.observar(TipoMaestroStock.FAMILIA),
                casos.maestrosStock.observar(TipoMaestroStock.PROVEEDOR),
                casos.maestrosStock.observar(TipoMaestroStock.UBICACION),
            ) { familias, proveedores, ubicaciones -> Triple(familias, proveedores, ubicaciones) }.collect { (f, p, u) ->
                _estado.update { it.copy(familias = f, proveedores = p, ubicaciones = u) }
            }
        }
    }

    /** Al salir de la pestaña deja de mirar y cierra la ficha y los diálogos. */
    fun cerrar() {
        carga?.cancel()
        carga = null
        cargaFicha?.cancel()
        cargaFicha = null
        cargaElaborar?.cancel()
        cargaElaborar = null
        cargaImportacion?.cancel()
        cargaImportacion = null
        cargaMaestros?.cancel()
        cargaMaestros = null
        accionMaestroEnCurso?.cancel()
        accionMaestroEnCurso = null
        idFicha = null
        movimientosFicha = emptyList()
        _estado.update {
            it.copy(
                ficha = null, alta = null, elaborar = null, confirmarDeshacer = false, entrada = null, correccion = null, merma = null, cambiar = null, confirmarBaja = false,
                errorFicha = null, subpantalla = SubpantallaStock.LISTA, importacion = null, maestros = null,
            )
        }
    }

    // --- Subpantallas ---

    /** «Recuento»: el recuento abierto o uno nuevo, en lugar de la lista. */
    fun verRecuento() = _estado.update { it.copy(subpantalla = SubpantallaStock.RECUENTO) }

    /** «Recuentos»: los confirmados. */
    fun verRecuentos() = _estado.update { it.copy(subpantalla = SubpantallaStock.RECUENTOS) }

    /** «Mermas»: el informe. */
    fun verMermas() = _estado.update { it.copy(subpantalla = SubpantallaStock.MERMAS) }

    fun volverALista() = _estado.update { it.copy(subpantalla = SubpantallaStock.LISTA) }

    private fun fila(p: ProductoConExistencias) = FilaStock(p.producto, p.existencias, p.costeActual, p.costeMedio)

    fun buscar(texto: String) = _estado.update { it.copy(busqueda = texto) }

    fun cambiarOcultarBaja(ocultar: Boolean) = _estado.update { it.copy(ocultarBaja = ocultar) }

    /** Un chip del filtro: una familia, [SIN_FAMILIA_ID] o null para «Todas». */
    fun filtrarFamilia(id: String?) = _estado.update { it.copy(familiaFiltro = id) }

    /**
     * Guarda con el diálogo marcado como ocupado: [marcar] lo pone `guardando` (o devuelve false si no hay diálogo o
     * ya está guardando), [bloque] llama al caso de uso y [error] deja en el diálogo los errores y lo libera.
     */
    private fun guardar(marcar: () -> Boolean, error: (List<ErrorCampo>) -> Unit, bloque: suspend () -> Unit) {
        if (!marcar()) return
        lanzar {
            try {
                bloque()
            } catch (e: ErrorCuenta.DatosNoValidos) {
                error(e.errores)
            } catch (e: ErrorCuenta) {
                error(listOf(ErrorCampo(CAMPO_GENERAL, e.message ?: MENSAJE_FALLO_INESPERADO)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Se avisa una sola vez: en el diálogo si sigue abierto y, si no, en el aviso general.
                Log.e("StockViewModel", "Fallo inesperado en un caso de uso", e)
                if (_estado.value.hayDialogo) error(listOf(ErrorCampo(CAMPO_GENERAL, MENSAJE_FALLO_INESPERADO))) else fallarEnFicha(MENSAJE_FALLO_INESPERADO)
            }
        }
    }

    /** Un fallo de la ficha se enseña dentro de ella; sin ficha abierta, en el aviso general. */
    private fun fallarEnFicha(texto: String) {
        var enFicha = false
        _estado.update { v -> if (v.ficha != null) v.copy(errorFicha = texto).also { enFicha = true } else v }
        if (!enFicha) avisar(texto)
    }

    /** Una acción nueva en la ficha borra el error de la anterior. */
    private fun limpiarErrorFicha() = _estado.update { it.copy(errorFicha = null) }

    /** Como [lanzar], pero lo que falla se dice en la ficha ([fallarEnFicha]). */
    private fun lanzarEnFicha(bloque: suspend () -> Unit): Job {
        limpiarErrorFicha()
        return lanzar {
            try {
                bloque()
            } catch (e: ErrorCuenta) {
                fallarEnFicha(e.message ?: MENSAJE_FALLO_INESPERADO)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("StockViewModel", "Fallo inesperado en la ficha", e)
                fallarEnFicha(MENSAJE_FALLO_INESPERADO)
            }
        }
    }

    // --- Alta ---

    fun nuevo() = _estado.update { it.copy(alta = AltaStockDialogo()) }

    fun cambiarAlta(d: AltaStockDialogo) = _estado.update { v ->
        v.copy(alta = v.alta?.let { d.copy(errores = emptyList(), guardando = it.guardando) })
    }

    fun cerrarAlta() = _estado.update { it.copy(alta = null) }

    fun guardarAlta() {
        val d = _estado.value.alta ?: return
        if (d.guardando) return
        val coste = leerImporte(d.coste)
        val inicial = leerCantidad(d.inicial.trim(), d.unidad)
        val minimo = if (d.minimo.isBlank()) null else leerCantidad(d.minimo.trim(), d.unidad)
        val errores = buildList {
            if (coste == null) add(ErrorCampo("coste", MENSAJE_COSTE))
            if (inicial == null) add(ErrorCampo("inicial", MENSAJE_CANTIDAD))
            if (d.minimo.isNotBlank() && minimo == null) add(ErrorCampo("minimo", MENSAJE_CANTIDAD))
        }
        if (errores.isNotEmpty()) {
            _estado.update { it.copy(alta = d.copy(errores = errores)) }
            return
        }
        guardar(
            marcar = { marcarAlta() },
            error = { e -> _estado.update { it.copy(alta = it.alta?.copy(errores = e, guardando = false)) } },
        ) {
            casos.altaProductoStock(d.nombre, d.unidad, coste!!, inicial!!, minimo, d.familiaId, d.tipo, d.proveedorId, d.ubicacionId)
            avisar("Producto dado de alta")
            cerrarAlta()
        }
    }

    private fun marcarAlta(): Boolean {
        var marcado = false
        _estado.update { v ->
            val d = v.alta
            if (d == null || d.guardando) v else v.copy(alta = d.copy(guardando = true)).also { marcado = true }
        }
        return marcado
    }

    // --- Importar géneros ---

    /** «Importar géneros»: abre el diálogo y lee la vista previa del fichero, sin escribir nada. */
    fun importarGeneros() {
        var abierto = false
        _estado.update { v -> if (v.importacion != null) v else v.copy(importacion = ImportacionDialogo()).also { abierto = true } }
        if (!abierto) return
        cargaImportacion = lanzarEnImportacion(MENSAJE_LEER_GENEROS) {
            val vistaPrevia = casos.previsualizarGeneros()
            _estado.update { v -> v.copy(importacion = v.importacion?.copy(vistaPrevia = vistaPrevia)) }
        }
    }

    /**
     * «Importar»: da de alta los nuevos de la vista previa, reclasifica los que lo piden y deja el resumen en el diálogo. Se marca `importando` al
     * primer toque, así que dos toques importan una sola vez. La lista se refresca sola con las altas.
     */
    fun confirmarImportacion() {
        var nuevos: List<GeneroFichero> = emptyList()
        var aReclasificar: List<GeneroFichero> = emptyList()
        var marcado = false
        _estado.update { v ->
            val d = v.importacion
            if (d == null || !d.sePuedeImportar) v
            else v.copy(importacion = d.copy(importando = true)).also {
                nuevos = d.nuevos
                aReclasificar = d.aReclasificar
                marcado = true
            }
        }
        if (!marcado) return
        lanzarEnImportacion(MENSAJE_FALLO_INESPERADO) {
            val resumen = casos.importarGeneros(nuevos, aReclasificar)
            _estado.update { v -> v.copy(importacion = v.importacion?.copy(importando = false, resumen = resumen)) }
        }
    }

    /** «Cancelar» o «Cerrar». Mientras se importa no se cierra: el resumen tiene que llegar. */
    fun cerrarImportacion() {
        if (_estado.value.importacion?.importando == true) return
        cargaImportacion?.cancel()
        cargaImportacion = null
        _estado.update { it.copy(importacion = null) }
    }

    /**
     * Como [lanzar], pero lo que falla se dice dentro del diálogo de importación: un `ErrorCuenta` con su texto y
     * cualquier otra excepción (un fallo de disco al leer el fichero, de la base al dar de alta) con [textoFallo].
     */
    private fun lanzarEnImportacion(textoFallo: String, bloque: suspend () -> Unit): Job = lanzar {
        try {
            bloque()
        } catch (e: ErrorCuenta) {
            fallarImportacion(e.message ?: MENSAJE_FALLO_INESPERADO)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("StockViewModel", "Fallo inesperado al importar géneros", e)
            fallarImportacion(textoFallo)
        }
    }

    private fun fallarImportacion(texto: String) =
        _estado.update { v -> v.copy(importacion = v.importacion?.copy(importando = false, fallo = texto)) }

    // --- Ficha ---

    /**
     * El libro de la ficha abierta tal como se ha cargado ([movimientosFicha], de [idFicha]). La carga y «Ver más» van
     * de uno en uno ([cargandoLibro]): «Ver más» pide la página de detrás del último que hay, y si a la vez llega un
     * movimiento nuevo, la recarga no deja huecos.
     */
    private var idFicha: String? = null
    private var movimientosFicha: List<MovimientoStock> = emptyList()
    private val cargandoLibro = Mutex()
    private var nombresEmpleados: Map<String, String> = emptyMap()

    /** Todos los productos por id, también los de baja: nombran lo gastado en los lotes. */
    private var productosPorId: Map<String, ProductoStock> = emptyMap()

    /** Número de ticket por id de venta: no cambia nunca, así que cada venta se busca una sola vez. */
    private val tickets = HashMap<String, String?>()

    /**
     * Abre la ficha del producto y la sigue: se refresca con cada movimiento o cambio. Carga los 50 movimientos más
     * recientes; tras «Ver más», al refrescar vuelve a cargar tantos como había.
     */
    fun verFicha(productoId: String) {
        cargaFicha?.cancel()
        cargaElaborar?.cancel()
        idFicha = productoId
        movimientosFicha = emptyList()
        limpiarErrorFicha()
        cargaFicha = lanzar {
            nombresEmpleados = casos.empleados.todos().associate { it.id to it.nombre }
            casos.consultarStock.observar().collect { lista ->
                productosPorId = lista.associate { it.producto.id to it.producto }
                val p = lista.firstOrNull { it.producto.id == productoId } ?: return@collect
                cargandoLibro.withLock {
                    val limite = maxOf(PAGINA_LIBRO, movimientosFicha.size)
                    val movimientos = casos.consultarStock.libro(productoId, limite)
                    val usadoEn = casos.consultarStock.usadoEn(productoId)
                    val libro = lineas(movimientos, p.producto.unidad)
                    // El lote que se puede deshacer es el último movimiento del libro.
                    val lote = movimientos.firstOrNull()?.takeIf { p.producto.activo && casos.consultarElaboracion.sePuedeDeshacer(productoId) }
                    if (idFicha != productoId) return@withLock
                    movimientosFicha = movimientos
                    val ficha = FichaStock(fila(p), libro, usadoEn, hayMas = movimientos.size == limite, loteADeshacer = lote?.cantidad)
                    _estado.update { it.copy(ficha = ficha, confirmarDeshacer = it.confirmarDeshacer && lote != null) }
                }
            }
        }
    }

    /** «Ver más»: añade la página siguiente al libro. Si llega con menos de 50, no queda nada más. */
    fun verMas() {
        val productoId = idFicha ?: return
        if (_estado.value.ficha?.hayMas != true) return
        lanzarEnFicha {
            cargandoLibro.withLock {
                val ultimo = movimientosFicha.lastOrNull() ?: return@withLock
                val pagina = casos.consultarStock.libro(productoId, PAGINA_LIBRO, antesDe = ultimo)
                val unidad = _estado.value.ficha?.fila?.producto?.unidad ?: return@withLock
                val nuevas = lineas(pagina, unidad)
                if (idFicha != productoId) return@withLock
                movimientosFicha = movimientosFicha + pagina
                _estado.update { v ->
                    v.copy(ficha = v.ficha?.let { it.copy(libro = it.libro + nuevas, hayMas = pagina.size == PAGINA_LIBRO) })
                }
            }
        }
    }

    fun cerrarFicha() {
        cargaFicha?.cancel()
        cargaFicha = null
        cargaElaborar?.cancel()
        cargaElaborar = null
        idFicha = null
        movimientosFicha = emptyList()
        _estado.update { it.copy(ficha = null, elaborar = null, confirmarDeshacer = false, entrada = null, correccion = null, merma = null, cambiar = null, confirmarBaja = false, errorFicha = null) }
    }

    /**
     * Las líneas de unos movimientos. El número de ticket de las ventas sale de la venta (`SaleRepository.venta`): una
     * consulta por venta que aún no se ha visto, no por fila, y ninguna si la página no tiene ventas. Lo gastado en los
     * lotes se lee de una vez para toda la página.
     */
    private suspend fun lineas(movimientos: List<MovimientoStock>, unidad: UnidadStock): List<LineaLibro> {
        movimientos.mapNotNull { it.ventaId }.distinct().filter { it !in tickets }.forEach { id ->
            tickets[id] = casos.ventas.venta(id)?.ticket
        }
        val elaboraciones = movimientos.filter { it.tipo == TipoMovimientoStock.PRODUCCION }.map { it.id }
        val detalles = if (elaboraciones.isEmpty()) emptyMap() else casos.stock.detalles(elaboraciones)
        return movimientos.map { linea(it, unidad, detalles[it.id].orEmpty()) }
    }

    /** «Aceite 1 L, Ajo 0,1 kg»: lo que se gastó o lo que vuelve, sin signo. */
    private fun textoGastos(gastos: List<DetalleMovimiento>): String = gastos.joinToString(", ") { d ->
        val cantidad = Milesimas(Math.abs(d.cantidad.value))
        productosPorId[d.productoId]?.let { "${it.nombre} ${textoCantidad(cantidad, it.unidad)}" } ?: d.productoId
    }

    /** [gastos], los detalles de [m]: solo los lleva lo elaborado, al apuntarse o al deshacerse. */
    private fun linea(m: MovimientoStock, unidad: UnidadStock, gastos: List<DetalleMovimiento>): LineaLibro {
        // Un lote suma lo elaborado y resta lo gastado; deshacerlo, al revés.
        val deshecha = m.tipo == TipoMovimientoStock.PRODUCCION && (m.cantidad.value > 0) == gastos.isEmpty()
        // La merma automática lleva en la nota el motivo de anulación y la mesa («Rotura o caída · I1»): va en el título.
        val anulacion = m.tipo == TipoMovimientoStock.MERMA && m.motivoMerma == MotivoMermaStock.ANULACION
        return LineaLibro(
            fecha = Instant.ofEpochMilli(m.ts).atZone(casos.zona).format(FECHA_HORA),
            tipo = when (m.tipo) {
                TipoMovimientoStock.INICIAL -> "Existencia inicial"
                TipoMovimientoStock.ENTRADA -> "Entrada"
                TipoMovimientoStock.CORRECCION -> "Corrección"
                TipoMovimientoStock.VENTA -> listOfNotNull("Venta", m.ventaId?.let { tickets[it] }).joinToString(" · ")
                TipoMovimientoStock.MERMA ->
                    listOfNotNull("Merma", m.motivoMerma?.texto, m.nota.takeIf { anulacion }).joinToString(" · ")
                TipoMovimientoStock.RECUENTO -> "Recuento"
                TipoMovimientoStock.COSTE -> "Coste cambiado"
                TipoMovimientoStock.PRODUCCION -> if (deshecha) "Elaboración deshecha" else "Elaboración"
            },
            cantidad = if (m.tipo == TipoMovimientoStock.COSTE) null else textoConSigno(m.cantidad, unidad),
            coste = when (m.tipo) {
                TipoMovimientoStock.MERMA, TipoMovimientoStock.RECUENTO -> valorMovimiento(m.cantidad, m.costeUnitario).format()
                // Guardan 0 si no se sabía.
                TipoMovimientoStock.VENTA, TipoMovimientoStock.CORRECCION ->
                    m.costeUnitario?.takeIf { it.isPositive() }?.let { textoCosteStock(it, unidad) }
                TipoMovimientoStock.INICIAL -> m.costeUnitario?.let { textoCosteOSinCoste(it, unidad) }
                TipoMovimientoStock.COSTE -> textoCosteOSinCoste(m.costeUnitario ?: Cents.ZERO, unidad)
                TipoMovimientoStock.PRODUCCION ->
                    if (deshecha) null else textoCosteOSinCoste(m.costeUnitario ?: Cents.ZERO, unidad)
                else -> m.costeUnitario?.let { textoCosteStock(it, unidad) }
            },
            detalle = listOfNotNull(m.motivo?.texto, m.nota.takeUnless { anulacion }).joinToString(" · ").ifEmpty { null },
            quien = nombresEmpleados[m.porId] ?: m.porId,
            gastado = if (gastos.isEmpty()) null else (if (deshecha) "Vuelve al inventario: " else "Con: ") + textoGastos(gastos),
        )
    }

    /** La ficha abierta si el producto está activo: uno de baja solo se recupera. */
    private fun activa(): ProductoStock? = _estado.value.ficha?.fila?.producto?.takeIf { it.activo }

    /** «Dar de baja» en la ficha: antes de nada pregunta. */
    fun pedirBaja() {
        activa() ?: return
        _estado.update { it.copy(confirmarBaja = true, errorFicha = null) }
    }

    fun cancelarBaja() = _estado.update { it.copy(confirmarBaja = false) }

    /** Tras «¿Dar de baja?»: la pregunta se cierra al primer toque, así que dos toques dan de baja una sola vez. */
    fun darDeBaja() {
        var confirmada = false
        _estado.update { v -> if (v.confirmarBaja) v.copy(confirmarBaja = false).also { confirmada = true } else v }
        if (!confirmada) return
        val p = activa() ?: return
        lanzarEnFicha {
            casos.bajaProductoStock(p.id)
            avisar("Producto dado de baja")
        }
    }

    fun recuperar() {
        val p = _estado.value.ficha?.fila?.producto?.takeUnless { it.activo } ?: return
        lanzarEnFicha {
            casos.recuperarProductoStock(p.id)
            avisar("Producto recuperado")
        }
    }

    // --- Elaborar ---

    /** «Elaborar»: abre la ventana con lo que llevó el último lote, o vacía si es el primero. */
    fun pedirElaborar() {
        val p = activa()?.takeIf { it.tipo == TipoArticulo.ELABORACION_PROPIA } ?: return
        if (cargaElaborar?.isActive == true) return
        cargaElaborar = lanzarEnFicha {
            val anterior = casos.consultarElaboracion.ultimo(p.id)
            ventanaElaborar++
            val lineas = anterior?.gastos.orEmpty().mapNotNull { g ->
                productosPorId[g.productoId]?.let { LineaElaborar(it.id, it.nombre, it.unidad, textoEditable(g.cantidad), delLoteAnterior = true) }
            }
            _estado.update { v ->
                // Mientras se leía se ha podido abrir otra cosa: no se pone encima.
                if (v.hayDialogo || v.confirmarBaja || v.confirmarDeshacer || v.ficha?.fila?.producto?.id != p.id) v
                else v.copy(elaborar = ElaborarStockDialogo(anterior?.salen?.let(::textoEditable).orEmpty(), lineas, anterior = anterior))
            }
        }
    }

    /** Un cambio en la ventana. Quita los errores que cumplen [corrige] y el que no es de ningún campo; los demás siguen. */
    private fun cambiarElaborar(corrige: (String) -> Boolean, cambio: (ElaborarStockDialogo) -> ElaborarStockDialogo) = _estado.update { v ->
        v.copy(elaborar = v.elaborar?.let { d -> cambio(d).copy(errores = d.errores.filterNot { it.campo == CAMPO_GENERAL || corrige(it.campo) }) })
    }

    fun cambiarSalen(texto: String) = cambiarElaborar({ it == "salen" }) { it.copy(salen = texto) }

    fun cambiarNotaLote(texto: String) = cambiarElaborar({ it == "nota" }) { it.copy(nota = texto) }

    fun cambiarGasto(productoId: String, cantidad: String) = cambiarElaborar({ it == etiquetaGasto(productoId) }) { d ->
        d.copy(lineas = d.lineas.map { if (it.productoId == productoId) it.copy(cantidad = cantidad) else it })
    }

    fun quitarGasto(productoId: String) = cambiarElaborar({ it == etiquetaGasto(productoId) }) { d ->
        d.copy(lineas = d.lineas.filter { it.productoId != productoId })
    }

    /** «Añadir producto de inventario»: abre el selector. Ni abrirlo ni cerrarlo corrige nada: los errores siguen. */
    fun elegirGasto() = _estado.update { v -> v.copy(elaborar = v.elaborar?.copy(eligiendo = true)) }

    fun cerrarSelectorGasto() = _estado.update { v -> v.copy(elaborar = v.elaborar?.copy(eligiendo = false)) }

    /** El elegido en el selector, sin cantidad; el propio producto o uno ya puesto no se añaden. */
    fun anadirGasto(productoId: String) {
        val p = productosPorId[productoId] ?: return
        cambiarElaborar({ it == "gastos" }) { d ->
            val sobra = productoId == idFicha || d.lineas.any { it.productoId == productoId }
            d.copy(lineas = if (sobra) d.lineas else d.lineas + LineaElaborar(p.id, p.nombre, p.unidad, ""), eligiendo = false)
        }
    }

    /** «Ajustar cantidades»: lo del lote anterior, en proporción a lo que ha salido ahora. */
    fun ajustarGastos() {
        val p = activa() ?: return
        val ajustadas = _estado.value.elaborar?.ajustadas(p.unidad) ?: return
        val corregidas = ajustadas.filter { it.delLoteAnterior }.map { etiquetaGasto(it.productoId) }
        cambiarElaborar({ it in corregidas }) { it.copy(lineas = ajustadas) }
    }

    /** «Cancelar»: mientras se guarda no se cierra, porque el lote se apuntaría igual. */
    fun cerrarElaborar() = _estado.update { v -> if (v.elaborar?.guardando == true) v else v.copy(elaborar = null) }

    fun guardarElaborar() {
        val p = activa() ?: return
        val d = _estado.value.elaborar ?: return
        if (d.guardando) return
        val salen = leerCantidad(d.salen.trim(), p.unidad)
        val gastos = d.lineas.map { it.leer() }
        val errores = buildList {
            if (d.salen.isBlank() || salen == Milesimas.CERO) add(ErrorCampo("salen", ErrorElaboracion.CANTIDAD.mensaje))
            else if (salen == null) add(ErrorCampo("salen", MENSAJE_CANTIDAD))
            if (d.lineas.isEmpty()) add(ErrorCampo("gastos", ErrorElaboracion.SIN_GASTOS.mensaje))
            d.lineas.zip(gastos).filter { it.second == null }.forEach { (l, _) -> add(ErrorCampo(etiquetaGasto(l.productoId), MENSAJE_CANTIDAD)) }
        }
        if (errores.isNotEmpty()) {
            _estado.update { it.copy(elaborar = d.copy(errores = errores)) }
            return
        }
        val ventana = ventanaElaborar
        fun esLaMia() = ventana == ventanaElaborar && _estado.value.elaborar != null
        guardar(
            marcar = { marcarElaborar() },
            error = { e ->
                if (esLaMia()) _estado.update { it.copy(elaborar = it.elaborar?.copy(errores = e, guardando = false)) }
                else fallarEnFicha(e.first().texto)
            },
        ) {
            casos.elaborar(p.id, salen!!, gastos.filterNotNull(), d.nota)
            avisar("Lote apuntado")
            if (esLaMia()) _estado.update { it.copy(elaborar = null) }
        }
    }

    private fun marcarElaborar(): Boolean {
        var marcado = false
        _estado.update { v ->
            val d = v.elaborar
            if (d == null || d.guardando) v else v.copy(elaborar = d.copy(guardando = true)).also { marcado = true }
        }
        return marcado
    }

    /** «Deshacer el último lote»: antes de nada pregunta. */
    fun pedirDeshacerLote() {
        activa() ?: return
        _estado.update { v -> if (v.ficha?.loteADeshacer == null) v else v.copy(confirmarDeshacer = true, errorFicha = null) }
    }

    fun cancelarDeshacerLote() = _estado.update { it.copy(confirmarDeshacer = false) }

    /** Tras la pregunta, que se cierra al primer toque: dos toques deshacen un solo lote. */
    fun deshacerLote() {
        var confirmado = false
        _estado.update { v -> if (v.confirmarDeshacer) v.copy(confirmarDeshacer = false).also { confirmado = true } else v }
        if (!confirmado) return
        val p = activa() ?: return
        lanzarEnFicha {
            casos.deshacerLote(p.id)
            avisar("Lote deshecho")
        }
    }

    // --- Entrada ---

    fun pedirEntrada() {
        val p = activa() ?: return
        _estado.update { it.copy(entrada = EntradaStockDialogo(coste = textoEuros(p.coste)), errorFicha = null) }
    }

    fun cambiarEntrada(d: EntradaStockDialogo) = _estado.update { v ->
        v.copy(entrada = v.entrada?.let { d.copy(errores = emptyList(), guardando = it.guardando, confirmarSinCoste = it.confirmarSinCoste) })
    }

    fun cerrarEntrada() = _estado.update { it.copy(entrada = null) }

    fun cancelarSinCoste() = _estado.update { v -> v.copy(entrada = v.entrada?.copy(confirmarSinCoste = false)) }

    /** Tras «¿Entrada sin coste?»: guarda con coste 0. */
    fun confirmarSinCoste() = guardarEntrada(sinCosteConfirmado = true)

    fun guardarEntrada() = guardarEntrada(sinCosteConfirmado = false)

    private fun guardarEntrada(sinCosteConfirmado: Boolean) {
        val p = activa() ?: return
        val d = _estado.value.entrada ?: return
        if (d.guardando) return
        val cantidad = leerCantidad(d.cantidad.trim(), p.unidad)
        val coste = leerImporte(d.coste)
        val errores = buildList {
            if (cantidad == null) add(ErrorCampo("cantidad", MENSAJE_CANTIDAD))
            if (coste == null) add(ErrorCampo("coste", MENSAJE_COSTE))
        }
        if (errores.isNotEmpty()) {
            _estado.update { it.copy(entrada = d.copy(errores = errores, confirmarSinCoste = false)) }
            return
        }
        if (coste!!.isZero() && !sinCosteConfirmado) {
            _estado.update { it.copy(entrada = d.copy(confirmarSinCoste = true)) }
            return
        }
        guardar(
            marcar = { marcarEntrada() },
            error = { e -> _estado.update { it.copy(entrada = it.entrada?.copy(errores = e, guardando = false)) } },
        ) {
            casos.entradaDeMercancia(p.id, cantidad!!, coste, d.nota)
            avisar("Entrada guardada")
            cerrarEntrada()
        }
    }

    private fun marcarEntrada(): Boolean {
        var marcado = false
        _estado.update { v ->
            val d = v.entrada
            if (d == null || d.guardando) v else v.copy(entrada = d.copy(guardando = true, confirmarSinCoste = false)).also { marcado = true }
        }
        return marcado
    }

    // --- Corrección ---

    fun pedirCorreccion() {
        activa() ?: return
        _estado.update { it.copy(correccion = CorreccionStockDialogo(), errorFicha = null) }
    }

    fun cambiarCorreccion(d: CorreccionStockDialogo) = _estado.update { v ->
        v.copy(correccion = v.correccion?.let { d.copy(errores = emptyList(), guardando = it.guardando) })
    }

    fun cerrarCorreccion() = _estado.update { it.copy(correccion = null) }

    fun guardarCorreccion() {
        val p = activa() ?: return
        val d = _estado.value.correccion ?: return
        if (d.guardando) return
        val cantidad = leerCantidad(d.cantidad.trim(), p.unidad)
        val errores = buildList {
            if (d.sumar == null) add(ErrorCampo("signo", MENSAJE_SIGNO))
            if (cantidad == null) add(ErrorCampo("cantidad", MENSAJE_CANTIDAD))
        }
        if (errores.isNotEmpty()) {
            _estado.update { it.copy(correccion = d.copy(errores = errores)) }
            return
        }
        val conSigno = if (d.sumar == true) cantidad!! else Milesimas(-cantidad!!.value)
        guardar(
            marcar = { marcarCorreccion() },
            error = { e -> _estado.update { it.copy(correccion = it.correccion?.copy(errores = e, guardando = false)) } },
        ) {
            casos.corregirStock(p.id, conSigno, d.motivo, d.nota)
            avisar("Corrección guardada")
            cerrarCorreccion()
        }
    }

    private fun marcarCorreccion(): Boolean {
        var marcado = false
        _estado.update { v ->
            val d = v.correccion
            if (d == null || d.guardando) v else v.copy(correccion = d.copy(guardando = true)).also { marcado = true }
        }
        return marcado
    }

    // --- Merma ---

    fun pedirMerma() {
        activa() ?: return
        _estado.update { it.copy(merma = MermaStockDialogo(), errorFicha = null) }
    }

    fun cambiarMerma(d: MermaStockDialogo) = _estado.update { v ->
        v.copy(merma = v.merma?.let { d.copy(errores = emptyList(), guardando = it.guardando) })
    }

    fun cerrarMerma() = _estado.update { it.copy(merma = null) }

    /** «Apuntar»: la cantidad en positivo; el caso de uso la apunta en negativo. Los errores se quedan en el diálogo. */
    fun guardarMerma() {
        val p = activa() ?: return
        val d = _estado.value.merma ?: return
        if (d.guardando) return
        val cantidad = leerCantidad(d.cantidad.trim(), p.unidad)
        val errores = buildList {
            if (cantidad == null) add(ErrorCampo("cantidad", MENSAJE_CANTIDAD))
            if (d.motivo == null) add(ErrorCampo("motivo", MENSAJE_MOTIVO))
        }
        if (errores.isNotEmpty()) {
            _estado.update { it.copy(merma = d.copy(errores = errores)) }
            return
        }
        guardar(
            marcar = { marcarMerma() },
            error = { e -> _estado.update { it.copy(merma = it.merma?.copy(errores = e, guardando = false)) } },
        ) {
            casos.mermaDeStock(p.id, cantidad!!, d.motivo!!, d.nota)
            avisar("Merma apuntada")
            cerrarMerma()
        }
    }

    private fun marcarMerma(): Boolean {
        var marcado = false
        _estado.update { v ->
            val d = v.merma
            if (d == null || d.guardando) v else v.copy(merma = d.copy(guardando = true)).also { marcado = true }
        }
        return marcado
    }

    // --- Cambiar datos ---

    fun pedirCambiar() {
        val p = activa() ?: return
        _estado.update {
            it.copy(
                cambiar = CambiarStockDialogo(
                    p.nombre, textoEuros(it.ficha?.fila?.costeActual ?: p.coste), p.minimo?.let { m -> textoEditable(m) }.orEmpty(),
                    p.familiaId, p.tipo, p.proveedorId, p.ubicacionId,
                ),
                errorFicha = null,
            )
        }
    }

    fun cambiarDatos(d: CambiarStockDialogo) = _estado.update { v ->
        v.copy(cambiar = v.cambiar?.let { d.copy(errores = emptyList(), guardando = it.guardando, costeAlAbrir = it.costeAlAbrir) })
    }

    fun cerrarCambiar() = _estado.update { it.copy(cambiar = null) }

    fun guardarCambiar() {
        val p = activa() ?: return
        val d = _estado.value.cambiar ?: return
        if (d.guardando) return
        // Se compara lo escrito, no el importe: el coste puede haber cambiado con el diálogo abierto.
        val tocado = d.coste.trim() != d.costeAlAbrir
        val coste = if (tocado) leerImporte(d.coste) else null
        val minimo = if (d.minimo.isBlank()) null else leerCantidad(d.minimo.trim(), p.unidad)
        val errores = buildList {
            if (tocado && coste == null) add(ErrorCampo("coste", MENSAJE_COSTE))
            if (d.minimo.isNotBlank() && minimo == null) add(ErrorCampo("minimo", MENSAJE_CANTIDAD))
        }
        if (errores.isNotEmpty()) {
            _estado.update { it.copy(cambiar = d.copy(errores = errores)) }
            return
        }
        guardar(
            marcar = { marcarCambiar() },
            error = { e -> _estado.update { it.copy(cambiar = it.cambiar?.copy(errores = e, guardando = false)) } },
        ) {
            casos.cambiarProductoStock(p.id, d.nombre, coste, minimo, d.familiaId, d.tipo, d.proveedorId, d.ubicacionId)
            avisar("Datos guardados")
            cerrarCambiar()
        }
    }

    private fun marcarCambiar(): Boolean {
        var marcado = false
        _estado.update { v ->
            val d = v.cambiar
            if (d == null || d.guardando) v else v.copy(cambiar = d.copy(guardando = true)).also { marcado = true }
        }
        return marcado
    }

    // --- Familias, proveedores y ubicaciones ---

    /** «Familias», «Proveedores» o «Ubicaciones»: abre la lista del tipo. */
    fun verMaestros(tipo: TipoMaestroStock) = _estado.update { it.copy(maestros = MaestrosDialogo(tipo)) }

    fun cerrarMaestros() = _estado.update { it.copy(maestros = null) }

    /** «+ Nueva …»: el diálogo del nombre, vacío. */
    fun nuevoMaestro() = editarMaestro(null)

    /** «Cambiar nombre»: el diálogo del nombre, con el de ahora. */
    fun renombrarMaestro(id: String) = editarMaestro(id)

    private fun editarMaestro(id: String?) = _estado.update { v ->
        val d = v.maestros ?: return@update v
        val texto = id?.let { i -> v.listaDe(d.tipo).firstOrNull { it.id == i }?.nombre }.orEmpty()
        v.copy(maestros = d.copy(edicion = EdicionMaestro(id, texto), error = null))
    }

    fun cambiarNombreMaestro(texto: String) = _estado.update { v ->
        val d = v.maestros ?: return@update v
        val e = d.edicion ?: return@update v
        if (e.guardando) v else v.copy(maestros = d.copy(edicion = e.copy(texto = texto, error = null)))
    }

    fun cancelarEdicionMaestro() = _estado.update { v -> v.copy(maestros = v.maestros?.copy(edicion = null)) }

    /** «Guardar» del nombre: alta o cambio de nombre. Lo que rechaza el caso de uso se dice dentro del diálogo del nombre. */
    fun guardarMaestro() {
        var tipo: TipoMaestroStock? = null
        var edicion: EdicionMaestro? = null
        _estado.update { v ->
            val d = v.maestros
            val e = d?.edicion
            if (d == null || e == null || e.guardando) v
            else v.copy(maestros = d.copy(edicion = e.copy(guardando = true))).also { tipo = d.tipo; edicion = e }
        }
        val t = tipo ?: return
        val e = edicion ?: return
        lanzar {
            try {
                if (e.id == null) casos.altaMaestroStock(t, e.texto) else casos.renombrarMaestroStock(t, e.id, e.texto)
                _estado.update { v -> v.copy(maestros = v.maestros?.copy(edicion = null)) }
            } catch (x: ErrorCuenta) {
                val texto = (x as? ErrorCuenta.DatosNoValidos)?.errores?.firstOrNull()?.texto ?: x.message ?: MENSAJE_FALLO_INESPERADO
                fallarEdicionMaestro(texto)
            } catch (x: CancellationException) {
                throw x
            } catch (x: Exception) {
                Log.e("StockViewModel", "Fallo inesperado al guardar un maestro", x)
                fallarEdicionMaestro(MENSAJE_FALLO_INESPERADO)
            }
        }
    }

    private fun fallarEdicionMaestro(texto: String) = _estado.update { v ->
        v.copy(maestros = v.maestros?.let { d -> d.copy(edicion = d.edicion?.copy(error = texto, guardando = false)) })
    }

    fun bajaMaestro(id: String) = accionMaestro { tipo -> casos.bajaMaestroStock(tipo, id) }

    fun recuperarMaestro(id: String) = accionMaestro { tipo -> casos.recuperarMaestroStock(tipo, id) }

    /** «↑» y «↓»: un puesto en la lista del tipo. */
    fun moverMaestro(id: String, subir: Boolean) = accionMaestro { tipo -> casos.ordenarMaestroStock(tipo, id, subir) }

    /** Una acción de la lista, de una en una (otro toque mientras corre se ignora; se libera al terminar, fallar, cancelarse o cerrar la pestaña); lo que rechaza (por ejemplo, una baja de un maestro en uso) se dice dentro de la lista. */
    private fun accionMaestro(bloque: suspend (TipoMaestroStock) -> Unit) {
        if (accionMaestroEnCurso?.isActive == true) return
        val tipo = _estado.value.maestros?.tipo ?: return
        _estado.update { v -> v.copy(maestros = v.maestros?.copy(error = null)) }
        accionMaestroEnCurso = lanzar {
            try {
                bloque(tipo)
            } catch (x: ErrorCuenta) {
                fallarListaMaestros(x.message ?: MENSAJE_FALLO_INESPERADO)
            } catch (x: CancellationException) {
                throw x
            } catch (x: Exception) {
                Log.e("StockViewModel", "Fallo inesperado en la lista de maestros", x)
                fallarListaMaestros(MENSAJE_FALLO_INESPERADO)
            }
        }
    }

    private fun fallarListaMaestros(texto: String) = _estado.update { v -> v.copy(maestros = v.maestros?.copy(error = texto)) }
}
