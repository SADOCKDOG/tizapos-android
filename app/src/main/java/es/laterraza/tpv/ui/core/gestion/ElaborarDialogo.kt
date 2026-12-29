package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.application.inventario.LoteAnterior
import es.laterraza.tpv.application.inventario.textoCosteStock
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.inventario.Gasto
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.ajustar
import es.laterraza.tpv.domain.inventario.costeEscandallo
import es.laterraza.tpv.domain.inventario.costeLote
import es.laterraza.tpv.domain.inventario.leerCantidad
import es.laterraza.tpv.domain.inventario.textoCantidad
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/** La etiqueta de prueba de «Cantidad que ha salido». */
internal const val ETIQUETA_SALEN = "elaborar-salen"

/** El campo de error de un producto gastado, el mismo que da el caso de uso; es también la etiqueta de prueba de su cantidad. */
internal fun etiquetaGasto(productoId: String) = "gasto-$productoId"

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

/** Un producto gastado en el lote, con la cantidad tal como se escribe. */
data class LineaElaborar(
    val productoId: String,
    val nombre: String,
    val unidad: UnidadStock,
    val cantidad: String,
    /** Vino del lote anterior: «Ajustar cantidades» solo cambia estas. */
    val delLoteAnterior: Boolean = false,
) {
    /** Lo gastado, o null si la cantidad no se lee. */
    fun leer(): Gasto? = leerCantidad(cantidad.trim(), unidad)?.let { Gasto(productoId, it) }
}

/** La ventana «Elaborar»: cuánto ha salido del lote y lo que se ha gastado; de partida, lo del lote [anterior]. */
data class ElaborarStockDialogo(
    val salen: String = "",
    val lineas: List<LineaElaborar> = emptyList(),
    val nota: String = "",
    val anterior: LoteAnterior? = null,
    /** El selector de productos está abierto. */
    val eligiendo: Boolean = false,
    val errores: List<ErrorCampo> = emptyList(),
    val guardando: Boolean = false,
) {
    /**
     * Las líneas ajustadas a lo que ha salido, siempre desde el lote anterior; null si no hay nada que ajustar: todas las
     * que vienen de él tienen ya lo que les toca.
     */
    fun ajustadas(unidad: UnidadStock): List<LineaElaborar>? {
        val lote = anterior ?: return null
        val ahora = leerCantidad(salen.trim(), unidad)?.takeIf { it.value > 0 } ?: return null
        val suyas = lineas.filter { it.delLoteAnterior }.associateBy { it.productoId }
        val gastos = ajustar(lote.gastos.filter { it.productoId in suyas }, lote.salen, ahora) { suyas.getValue(it).unidad }
            .associateBy { it.productoId }
        // Se compara lo que dice cada una, no cómo está escrito: «0,10» ya es 0,1.
        if (suyas.values.all { it.leer() == gastos[it.productoId] }) return null
        return lineas.map { l ->
            if (l.delLoteAnterior) l.copy(cantidad = gastos[l.productoId]?.let { textoEditable(it.cantidad) } ?: l.cantidad) else l
        }
    }
}

/** «Ajo», «Ajo y Huevo» o «Ajo, Huevo y Sal». */
private fun enLista(nombres: List<String>): String =
    if (nombres.size < 2) nombres.joinToString() else "${nombres.dropLast(1).joinToString(", ")} y ${nombres.last()}"

/** La ventana si no se está guardando: entonces las existencias pueden llevar ya el lote y se contaría dos veces. */
private val VistaStock.elaborarEditable: ElaborarStockDialogo? get() = elaborar?.takeUnless { it.guardando }

/** Sale «Ajustar cantidades»: algo del lote anterior no va en proporción a lo que ha salido. */
internal val VistaStock.sePuedeAjustar: Boolean
    get() = ficha?.fila?.producto?.let { elaborar?.ajustadas(it.unidad) } != null

/**
 * «Coste del lote: 5,70 € · 4,75 €/kg» con los costes de ahora, o «Coste sin completar: falta el de Ajo y Huevo»; null
 * mientras falte algo por leer.
 */
internal val VistaStock.textoCosteLote: String?
    get() {
        val unidad = ficha?.fila?.producto?.unidad ?: return null
        val d = elaborarEditable?.takeIf { it.lineas.isNotEmpty() } ?: return null
        val salen = leerCantidad(d.salen.trim(), unidad)?.takeIf { it.value > 0 } ?: return null
        val gastos = d.lineas.map { l -> l.leer()?.takeIf { it.cantidad.value > 0 } ?: return null }
        val costes = productos.associate { it.producto.id to it.costeActual }
        fun costeDe(id: String) = costes[id] ?: Cents.ZERO
        val sinCoste = d.lineas.filter { !costeDe(it.productoId).isPositive() }.map { it.nombre }
        if (sinCoste.isNotEmpty()) return "Coste sin completar: falta el de ${enLista(sinCoste)}"
        val total = costeEscandallo(gastos.map { LineaEscandallo(it.productoId, it.cantidad) }, ::costeDe) ?: return null
        return "Coste del lote: ${total.format()} · ${textoCosteStock(costeLote(gastos, ::costeDe, salen), unidad)}"
    }

/** Los productos que nombra «Quedará en negativo»: con más, el aviso se comería la ventana. */
private const val NEGATIVOS_A_LA_VISTA = 3

/** «Quedará en negativo: Aceite (-0,4 L)», con «y 2 más» si son muchos: lo que tras el lote está por debajo de 0; null si nada. No impide guardar. */
internal val VistaStock.textoEnNegativo: String?
    get() {
        val existencias = productos.associate { it.producto.id to it.existencias }
        return elaborarEditable?.lineas.orEmpty().mapNotNull { l ->
            val gasto = l.leer()?.cantidad?.takeIf { it.value > 0 } ?: return@mapNotNull null
            val queda = (existencias[l.productoId] ?: Milesimas.CERO) - gasto
            if (queda.value < 0) "${l.nombre} (${textoCantidad(queda, l.unidad)})" else null
        }.takeIf { it.isNotEmpty() }?.let { todos ->
            val resto = todos.size - NEGATIVOS_A_LA_VISTA
            "Quedará en negativo: ${todos.take(NEGATIVOS_A_LA_VISTA).joinToString(", ")}" + if (resto > 0) " y $resto más" else ""
        }
    }

/** Lo que ofrece el selector: los activos que coinciden con [busqueda], menos el propio y los ya puestos, por familia. */
internal fun VistaStock.opcionesParaElaborar(busqueda: String): List<Pair<String, List<ProductoStock>>> {
    val fuera = elaborar?.lineas.orEmpty().map { it.productoId }.toSet() + listOfNotNull(ficha?.fila?.producto?.id)
    val opciones = productos.map { it.producto }.filter { it.activo && it.id !in fuera && coincideConTexto(it.nombre, busqueda) }
    return agruparPorFamilia(opciones, { it.familiaId }, familias)
}

@Composable
private fun TextoError(texto: String) = Text(texto, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)

/** Lo más que ocupan los avisos de la ventana: con el teclado abierto, o con muchos nombres, tiene que caber lo que se escribe. */
private const val PARTE_DE_AVISOS = 0.45f

/** Apuntar un lote de [producto]: lo que ha salido y lo que se ha gastado, con su coste y los avisos mientras se escribe. */
@Composable
internal fun ElaborarDialogo(d: ElaborarStockDialogo, producto: ProductoStock, v: VistaStock, vm: StockViewModel) {
    AlertDialog(
        onDismissRequest = vm::cerrarElaborar,
        // Un toque fuera perdería todo lo escrito.
        properties = SIN_TOQUE_FUERA,
        title = { Text("Elaborar ${producto.nombre}") },
        text = {
            BoxWithConstraints {
                val altoAvisos = maxHeight * PARTE_DE_AVISOS
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) { CamposElaborar(d, producto, v, vm) }
                    AvisosElaborar(d, v, Modifier.heightIn(max = altoAvisos))
                }
            }
        },
        confirmButton = { Button(onClick = vm::guardarElaborar, enabled = !d.guardando) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarElaborar, enabled = !d.guardando) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
    if (d.eligiendo) {
        SelectorProductoInventario(
            opciones = v::opcionesParaElaborar,
            sinOpciones = { busqueda -> if (busqueda.isBlank()) SIN_MAS_PRODUCTOS else NADA_COINCIDE },
            alElegir = vm::anadirGasto,
            alCerrar = vm::cerrarSelectorGasto,
        )
    }
}

/** Lo que se escribe del lote: es lo que se desplaza. */
@Composable
private fun CamposElaborar(d: ElaborarStockDialogo, producto: ProductoStock, v: VistaStock, vm: StockViewModel) {
    Campo(
        d.salen, vm::cambiarSalen, "Cantidad que ha salido", d.errores.de("salen"),
        numerico = true, sufijo = producto.unidad.texto, modifier = Modifier.testTag(ETIQUETA_SALEN),
    )
    if (v.sePuedeAjustar) {
        OutlinedButton(onClick = vm::ajustarGastos, modifier = Modifier.heightIn(min = 48.dp)) { Text("Ajustar cantidades") }
    }
    Text("Lo que lleva", style = MaterialTheme.typography.titleSmall)
    d.anterior?.deBaja?.takeIf { it.isNotEmpty() }?.let {
        Text("Ya no está en el inventario: ${it.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium)
    }
    val sinGastos = d.errores.de("gastos")
    if (sinGastos != null) TextoError(sinGastos)
    else if (d.lineas.isEmpty()) Text("Añade lo que lleva", style = MaterialTheme.typography.bodyMedium)
    d.lineas.forEach { LineaGasto(it, d.errores.de(etiquetaGasto(it.productoId)), vm) }
    OutlinedButton(onClick = vm::elegirGasto, modifier = Modifier.heightIn(min = 48.dp)) { Text("Añadir producto de inventario") }
    Campo(d.nota, vm::cambiarNotaLote, "Nota (opcional)", d.errores.de("nota"))
}

/** Lo que tiene que estar siempre a la vista: si no se ha guardado, el coste y lo que queda en negativo. */
@Composable
private fun AvisosElaborar(d: ElaborarStockDialogo, v: VistaStock, modifier: Modifier) {
    val error = if (d.errores.isEmpty()) null else d.errores.de(CAMPO_GENERAL) ?: AVISO_SIN_GUARDAR
    val coste = v.textoCosteLote
    val negativo = v.textoEnNegativo
    if (error == null && coste == null && negativo == null) return
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        error?.let { TextoError(it) }
        coste?.let { Text(it, fontWeight = FontWeight.SemiBold) }
        negativo?.let { TextoError(it) }
    }
}

/** El nombre, en su línea: al lado de la cantidad y con la letra grande quedaba en una columna de letras. */
@Composable
private fun LineaGasto(l: LineaElaborar, error: String?, vm: StockViewModel) {
    Column {
        Text(l.nombre)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Campo(
                l.cantidad, { vm.cambiarGasto(l.productoId, it) }, "Cantidad", error, numerico = true, sufijo = l.unidad.texto,
                modifier = Modifier.weight(1f).testTag(etiquetaGasto(l.productoId)),
            )
            TextButton(onClick = { vm.quitarGasto(l.productoId) }) { Text("Quitar", maxLines = 1) }
        }
    }
}

/** Deshacer mueve las existencias de varios productos: se pregunta antes, diciendo qué se quita. */
@Composable
internal fun ConfirmarDeshacerLote(producto: ProductoStock, salieron: Milesimas, vm: StockViewModel) {
    AlertDialog(
        onDismissRequest = vm::cancelarDeshacerLote,
        title = { Text("¿Deshacer el último lote?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Se quitan ${textoCantidad(salieron, producto.unidad)} de ${producto.nombre} y vuelve al inventario lo que se gastó.")
                // Un recuento posterior ya corrigió esas existencias: al devolverlas, sobrarían.
                Text("Si has contado después alguno de esos productos, revisa sus existencias.")
            }
        },
        confirmButton = { Button(onClick = vm::deshacerLote) { Text("Deshacer") } },
        dismissButton = { TextButton(onClick = vm::cancelarDeshacerLote) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}
