package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import es.laterraza.tpv.domain.inventario.FilaMargen
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/**
 * «Márgenes de la carta»: una fila por formato, lo que menos deja primero y lo que no tiene margen detrás. Tocar una
 * abre la ficha del producto encima.
 */
@Composable
internal fun MargenesDialogo(v: VistaCartaGestion, vm: CartaGestionViewModel) {
    // [v] cambia con cada letra que se escribe en la ficha: las filas, solo con lo guardado.
    val filas = remember(v.carta, v.escandallos, v.stock, v.costesStock) { v.filasDeMargen }
    var busqueda by remember { mutableStateOf("") }
    val (conMargen, sinMargen) = remember(filas, busqueda) {
        filas.filter { coincideConTexto(it.producto, busqueda) }.partition { it.margen != null }
    }
    val lista = rememberLazyListState()
    // Al buscar se empieza por arriba, que es donde está lo que menos deja.
    LaunchedEffect(busqueda) { lista.scrollToItem(0) }
    AlertDialog(
        onDismissRequest = vm::cerrarMargenes,
        properties = VENTANA_ANCHA,
        title = { Text("Márgenes de la carta") },
        text = {
            BoxWithConstraints {
                val columnas = rememberColumnas(filas, maxWidth)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        busqueda, { busqueda = it }, label = { Text("Buscar") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    CabeceraMargenes(columnas)
                    LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), state = lista) {
                        if (filas.isEmpty()) {
                            item { Text("No hay productos en la carta", style = MaterialTheme.typography.bodyMedium) }
                        } else if (conMargen.isEmpty() && sinMargen.isEmpty()) {
                            item { Text(NADA_COINCIDE, style = MaterialTheme.typography.bodyMedium) }
                        }
                        // Sin clave: al guardar una ficha su fila cambia de sitio, y con clave la lista se iría detrás de ella.
                        items(conMargen) { FilaMargenVista(it, columnas, vm::editar) }
                        if (sinMargen.isNotEmpty()) item { CabeceraGrupo("Sin margen todavía") }
                        items(sinMargen) { FilaMargenVista(it, columnas, vm::editar) }
                    }
                    Text("Margen sobre el precio sin IVA", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::cerrarMargenes) { Text("Cerrar") } },
        // El ancho va fijado y no solo limitado: si no, el diálogo de Material se queda en 560 dp.
        modifier = Modifier.dialogoDeTablet().padding(24.dp).widthIn(max = ANCHO_VENTANA).fillMaxWidth(),
    )
}

/** El ancho de cada columna de importes, y si van debajo del nombre porque a su lado no caben. */
private data class Columnas(val precio: Dp, val coste: Dp, val margen: Dp, val debajo: Boolean)

/** Lo justo para que ningún importe se parta, sea cual sea el tamaño de la letra, en un ancho [disponible]. */
@Composable
private fun rememberColumnas(filas: List<FilaMargen>, disponible: Dp): Columnas {
    val medidor = rememberTextMeasurer()
    val densidad = LocalDensity.current
    val estilo = LocalTextStyle.current
    val estiloCabecera = MaterialTheme.typography.labelLarge
    return remember(filas, disponible, densidad, estilo, estiloCabecera) {
        // Basta con el más largo: las cifras miden todas lo mismo, y el signo menos se cuenta como una.
        fun ancho(cabecera: String, textos: List<String>): Dp {
            val masLargo = textos.maxByOrNull { it.length }.orEmpty().replace('-', '0')
            val px = maxOf(medidor.measure(cabecera, estiloCabecera).size.width, medidor.measure(masLargo, estilo).size.width)
            return with(densidad) { px.toDp() } + 1.dp
        }
        val precio = ancho("Precio", filas.map { it.precio.format() })
        val coste = ancho("Coste", filas.map { textoCoste(it.coste) })
        val margen = ancho("Margen", filas.map(::textoMargenFila))
        val nombreMinimo = with(densidad) { 16.sp.toDp() } * LETRAS_MINIMAS_NOMBRE
        val importes = precio + coste + margen + SEPARACION * 3 + MARGEN_FILA * 2
        Columnas(precio, coste, margen, debajo = disponible - importes < nombreMinimo)
    }
}

private fun textoCoste(coste: Cents?): String = coste?.format() ?: "—"

private fun textoMargenFila(f: FilaMargen): String = f.margen?.let(::textoImporteYPorcentaje) ?: "—"

@Composable
private fun CabeceraMargenes(columnas: Columnas) {
    val estilo = MaterialTheme.typography.labelLarge
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column {
        FilaDeColumnas(
            columnas, listOf("Precio", "Coste", "Margen"),
            importe = { texto, _, ancho -> Importe(texto, ancho, estilo.copy(color = color)) },
        ) { Text("Producto y formato", style = estilo, color = color) }
        HorizontalDivider()
    }
}

@Composable
private fun FilaMargenVista(f: FilaMargen, columnas: Columnas, alTocar: (String) -> Unit) {
    // Por el importe y no por el porcentaje, que en una pérdida de céntimos se redondea a 0.
    val pierde = (f.margen?.importe?.value ?: 0L) < 0
    FilaDeColumnas(
        columnas, listOf(f.precio.format(), textoCoste(f.coste), textoMargenFila(f)),
        Modifier.clickable { alTocar(f.productoId) },
        importe = { texto, posicion, ancho ->
            val color = if (pierde && posicion == 2) MaterialTheme.colorScheme.error else Color.Unspecified
            Importe(texto, ancho, LocalTextStyle.current.merge(color = color))
        },
    ) {
        Text(f.producto)
        Text(if (f.costeAMano) "${f.formato} · coste a mano" else f.formato, style = MaterialTheme.typography.bodySmall)
        if (f.margen == null) {
            Text(
                if (f.falta.isEmpty()) "Sin referencia" else "Falta el coste de ${f.falta.joinToString(", ")}",
                color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    HorizontalDivider()
}

/** El [nombre] y los tres importes a su derecha o, si no caben, debajo. */
@Composable
private fun FilaDeColumnas(
    columnas: Columnas,
    importes: List<String>,
    modifier: Modifier = Modifier,
    importe: @Composable (String, Int, Dp) -> Unit,
    nombre: @Composable () -> Unit,
) {
    val anchos = listOf(columnas.precio, columnas.coste, columnas.margen)
    val fila = modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = MARGEN_FILA, vertical = 4.dp)
    if (columnas.debajo) {
        Column(fila, verticalArrangement = Arrangement.Center) {
            nombre()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(SEPARACION)) {
                importes.forEachIndexed { i, texto -> importe(texto, i, anchos[i]) }
            }
        }
    } else {
        Row(fila, horizontalArrangement = Arrangement.spacedBy(SEPARACION), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { nombre() }
            importes.forEachIndexed { i, texto -> importe(texto, i, anchos[i]) }
        }
    }
}

@Composable
private fun Importe(texto: String, ancho: Dp, estilo: TextStyle) {
    Text(texto, style = estilo, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(ancho))
}

/** Sin el ancho de los demás diálogos, que no da para comparar tres importes; tampoco se cierra tocando fuera. */
private val VENTANA_ANCHA = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)
private val ANCHO_VENTANA = 900.dp
private val SEPARACION = 16.dp
private val MARGEN_FILA = 8.dp

/** Con menos sitio que este, en anchos de letra, el nombre se partiría en demasiadas líneas. */
private const val LETRAS_MINIMAS_NOMBRE = 12
