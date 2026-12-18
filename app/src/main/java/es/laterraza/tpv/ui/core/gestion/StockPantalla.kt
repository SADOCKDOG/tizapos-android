package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/** La etiqueta de prueba de unas existencias negativas, que se pintan en rojo. */
internal const val ETIQUETA_NEGATIVAS = "existencias-negativas"

/** La etiqueta de prueba de la cabecera de cada grupo de la lista. */
internal const val ETIQUETA_CABECERA_FAMILIA = "cabecera-familia"

/** La etiqueta de prueba del chip de una familia, [SIN_FAMILIA_ID] o, con null, «Todas». */
internal fun etiquetaChipFamilia(id: String?) = "chip-familia-${id ?: "todas"}"

/**
 * Gestión › Stock: la lista de productos (nombre, existencias, coste, valor y «Bajo mínimos») agrupada por familia
 * (con «Sin familia» al final), con un buscador, un chip por familia, «Ocultar los de baja» y el valor del almacén al
 * pie. En «Más», «Familias», «Proveedores» y «Ubicaciones» abren la lista de cada maestro con la que se clasifica el stock. Tocar un producto abre su ficha con el libro; desde ella se
 * apuntan entradas, correcciones y mermas, se cambian los datos y se da de baja o se recupera ([StockDialogos]).
 * «Importar géneros», también en «Más», da de alta a cero los géneros del `generos.json` de la tablet, tras una vista previa.
 *
 * «Recuento», «Recuentos» y «Mermas» abren su pantalla en lugar de la lista, dentro de la misma pestaña (Gestión no
 * navega entre pantallas): es un estado de [StockViewModel] ([VistaStock.subpantalla]), y «Volver» deja la lista.
 */
@Composable
fun StockPantalla(vm: StockViewModel, recuento: RecuentoViewModel, mermas: MermasViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    // Se consulta al abrir la pestaña, no al arrancar la app, y se deja de mirar al salir.
    DisposableEffect(Unit) {
        vm.abrir()
        onDispose { vm.cerrar() }
    }

    when (v.subpantalla) {
        SubpantallaStock.LISTA -> Lista(v, vm)
        SubpantallaStock.RECUENTO -> RecuentoPantalla(recuento, alVolver = vm::volverALista, alTerminar = vm::volverALista)
        SubpantallaStock.RECUENTOS -> RecuentosPantalla(mermas, alVolver = vm::volverALista)
        SubpantallaStock.MERMAS -> MermasPantalla(mermas, alVolver = vm::volverALista)
    }
}

/** La lista de productos, con sus botones, su total y la ficha. */
@Composable
private fun Lista(v: VistaStock, vm: StockViewModel) {
    Column(Modifier.widthIn(max = 1000.dp).fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                // Dos filas: con los botones de recuento y mermas, una sola fila dejaba el buscador sin ancho.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        OutlinedTextField(
                            v.busqueda, vm::buscar,
                            label = { Text("Buscar por nombre") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            Modifier.heightIn(min = 48.dp).toggleable(v.ocultarBaja, role = Role.Checkbox, onValueChange = vm::cambiarOcultarBaja),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(v.ocultarBaja, onCheckedChange = null)
                            Text("Ocultar los de baja", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    FiltroFamilias(v, vm)
                    // Lo del día a día a la vista y lo demás en «Más»: con ocho botones la lista empezaba al pie de la pantalla.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = vm::nuevo, modifier = Modifier.height(56.dp)) { Text("Añadir producto") }
                        OutlinedButton(onClick = vm::verRecuento, modifier = Modifier.height(56.dp)) { Text("Recuento") }
                        OutlinedButton(onClick = vm::verRecuentos, modifier = Modifier.height(56.dp)) { Text("Recuentos") }
                        OutlinedButton(onClick = vm::verMermas, modifier = Modifier.height(56.dp)) { Text("Mermas") }
                        MenuMas(vm)
                    }
                }
            }
            item { Cabecera() }
            if (v.productos.isEmpty()) {
                item { Text("No hay productos dados de alta", style = MaterialTheme.typography.bodyMedium) }
            } else if (v.visibles.isEmpty()) {
                if (v.busqueda.isBlank() && v.familiaFiltro == null) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("Todos los productos están dados de baja", style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { vm.cambiarOcultarBaja(false) }) { Text("Mostrarlos") }
                        }
                    }
                } else {
                    val texto = when {
                        v.busqueda.isNotBlank() -> "Ningún producto coincide con la búsqueda"
                        v.familiaFiltro == SIN_FAMILIA_ID -> "No hay productos sin familia"
                        else -> "No hay productos en esta familia"
                    }
                    item { Text(texto, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            // La clave es la posición: el nombre de una familia puede repetir el de «Sin familia».
            v.grupos.forEachIndexed { posicion, (familia, filas) ->
                item(key = "grupo-$posicion") {
                    Text(
                        familia,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).testTag(ETIQUETA_CABECERA_FAMILIA),
                    )
                    HorizontalDivider()
                }
                items(filas, key = { it.producto.id }) { fila ->
                    FilaProducto(fila, alTocar = { vm.verFicha(fila.producto.id) })
                    HorizontalDivider()
                }
            }
        }
        HorizontalDivider()
        Text(
            "Valor del almacén: ${v.valorAlmacen.format()}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(16.dp),
        )
    }

    StockDialogos(v, vm)
}

/** «Más ▾»: lo que se usa de vez en cuando, importar géneros y las listas con las que se clasifica el stock. */
@Composable
private fun MenuMas(vm: StockViewModel) {
    var abierto by remember { mutableStateOf(false) }
    val opciones = listOf(
        "Importar géneros" to vm::importarGeneros,
        "Familias" to { vm.verMaestros(TipoMaestroStock.FAMILIA) },
        "Proveedores" to { vm.verMaestros(TipoMaestroStock.PROVEEDOR) },
        "Ubicaciones" to { vm.verMaestros(TipoMaestroStock.UBICACION) },
    )
    Box {
        OutlinedButton(onClick = { abierto = true }, modifier = Modifier.height(56.dp)) { Text("Más ▾") }
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }, modifier = Modifier.dialogoDeTablet()) {
            opciones.forEach { (texto, accion) ->
                DropdownMenuItem(
                    text = { Text(texto) },
                    onClick = {
                        abierto = false
                        accion()
                    },
                )
            }
        }
    }
}

/** «Todas», un chip por familia con productos y, si los hay sin familia, «Sin familia»: filtran la lista. Van en una fila que se desliza. */
@Composable
private fun FiltroFamilias(v: VistaStock, vm: StockViewModel) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            v.familiaFiltro == null, onClick = { vm.filtrarFamilia(null) }, label = { Text("Todas") },
            modifier = Modifier.testTag(etiquetaChipFamilia(null)),
        )
        v.familiasConProductos.forEach { f ->
            FilterChip(
                v.familiaFiltro == f.id, onClick = { vm.filtrarFamilia(f.id) }, label = { Text(f.nombre) },
                modifier = Modifier.testTag(etiquetaChipFamilia(f.id)),
            )
        }
        if (v.haySinFamilia) {
            FilterChip(
                v.familiaFiltro == SIN_FAMILIA_ID, onClick = { vm.filtrarFamilia(SIN_FAMILIA_ID) }, label = { Text(SIN_FAMILIA) },
                modifier = Modifier.testTag(etiquetaChipFamilia(SIN_FAMILIA_ID)),
            )
        }
    }
}

/** Columnas: producto, existencias, coste, valor y la marca. */
@Composable
private fun RowScope.Celda(texto: String, peso: Float, color: Color = Color.Unspecified, negrita: Boolean = false, modifier: Modifier = Modifier) {
    Text(
        texto,
        color = color,
        fontWeight = if (negrita) FontWeight.SemiBold else null,
        style = MaterialTheme.typography.bodyLarge,
        modifier = modifier.weight(peso),
    )
}

@Composable
private fun Cabecera() {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Celda("Producto", 3f, negrita = true)
        Celda("Existencias", 2f, negrita = true)
        Celda("Coste", 2f, negrita = true)
        Celda("Valor", 2f, negrita = true)
        Celda("", 2f)
    }
}

@Composable
private fun FilaProducto(fila: FilaStock, alTocar: () -> Unit) {
    val p = fila.producto
    val apagado = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = alTocar).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Celda(p.nombre, 3f, color = if (p.activo) Color.Unspecified else apagado, negrita = p.activo)
        Celda(
            fila.textoExistencias, 2f,
            color = if (fila.negativas) MaterialTheme.colorScheme.error else Color.Unspecified,
            negrita = fila.negativas,
            modifier = if (fila.negativas) Modifier.testTag(ETIQUETA_NEGATIVAS) else Modifier,
        )
        Celda(fila.textoCoste, 2f)
        Celda(fila.valor.format(), 2f)
        when {
            !p.activo -> Celda("De baja", 2f, color = apagado)
            fila.bajoMinimos -> Celda("Bajo mínimos", 2f, color = MaterialTheme.colorScheme.error, negrita = true)
            else -> Celda("", 2f)
        }
    }
}
