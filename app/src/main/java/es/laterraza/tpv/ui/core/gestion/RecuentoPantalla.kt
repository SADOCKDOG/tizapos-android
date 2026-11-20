package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/** La etiqueta de prueba de una diferencia negativa, que se pinta en rojo. */
internal const val ETIQUETA_DIFERENCIA_NEGATIVA = "diferencia-negativa"

/** La etiqueta de prueba del campo de cantidad de un producto en el recuento. */
internal fun etiquetaCampoRecuento(productoId: String) = "recuento-$productoId"

/**
 * Gestión › Stock › Recuento: los productos activos con su unidad y un campo para lo contado, sin las existencias del
 * TPV. Cada campo se guarda al salir de él. «Ver diferencias» enseña lo contado frente al TPV; confirmar o descartar
 * terminan el recuento y vuelven a Stock ([alTerminar]). [alVolver] vuelve a Stock dejando el recuento abierto.
 */
@Composable
fun RecuentoPantalla(vm: RecuentoViewModel, alVolver: () -> Unit, alTerminar: () -> Unit) {
    val v by vm.estado.collectAsStateWithLifecycle()
    // Se empieza (o se retoma) el recuento al abrir la pantalla, no al arrancar la app.
    DisposableEffect(Unit) {
        vm.abrir()
        onDispose { vm.cerrar() }
    }
    LaunchedEffect(v.terminado) { if (v.terminado) alTerminar() }

    Column(Modifier.widthIn(max = 1000.dp).fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TextButton(onClick = alVolver) { Text("Volver") }
            Text("Recuento del almacén", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        }
        val d = v.diferencias
        if (d == null) Contar(v, vm) else Diferencias(d, vm)
    }

    if (v.confirmarDescarte) {
        AlertDialog(
            onDismissRequest = vm::cancelarDescarte,
            title = { Text("Descartar recuento") },
            text = { Text("¿Descartar el recuento? Lo escrito se pierde.") },
            confirmButton = { Button(onClick = vm::descartar) { Text("Descartar") } },
            dismissButton = { TextButton(onClick = vm::cancelarDescarte) { Text("Cancelar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
    v.diferencias?.takeIf { it.confirmar }?.let { d ->
        AlertDialog(
            onDismissRequest = vm::cancelarConfirmar,
            title = { Text("Confirmar recuento") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(d.textoConfirmar)
                    d.avisoCuentasAbiertas?.let { AvisoCuentasAbiertas(it) }
                }
            },
            confirmButton = { Button(onClick = vm::confirmar) { Text("Confirmar") } },
            dismissButton = { TextButton(onClick = vm::cancelarConfirmar) { Text("Cancelar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
}

/** La lista para contar: buscador, una fila por producto y los botones. */
@Composable
private fun Contar(v: VistaRecuento, vm: RecuentoViewModel) {
    Column {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                OutlinedTextField(
                    v.busqueda, vm::buscar,
                    label = { Text("Buscar por nombre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (v.recuentoId != null && v.filas.isEmpty()) {
                item { Text("No hay productos activos que contar", style = MaterialTheme.typography.bodyMedium) }
            } else if (v.recuentoId != null && v.visibles.isEmpty()) {
                item { Text("Ningún producto coincide con la búsqueda", style = MaterialTheme.typography.bodyMedium) }
            }
            items(v.visibles, key = { it.productoId }) { fila ->
                FilaContar(fila, vm)
                HorizontalDivider()
            }
        }
        HorizontalDivider()
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::verDiferencias, enabled = v.recuentoId != null) { Text("Ver diferencias") }
            OutlinedButton(onClick = vm::pedirDescarte, enabled = v.recuentoId != null) { Text("Descartar recuento") }
        }
    }
}

@Composable
private fun FilaContar(fila: FilaRecuento, vm: RecuentoViewModel) {
    // Se guarda cuando el campo pierde el foco que tenía, no al pintarse por primera vez sin él.
    val conFoco = remember { BooleanArray(1) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(fila.nombre, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(3f))
        OutlinedTextField(
            fila.texto, { vm.escribir(fila.productoId, it) },
            label = { Text("Contado") },
            suffix = { Text(fila.unidad.texto) },
            isError = fila.error != null,
            supportingText = fila.error?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier
                .weight(2f)
                .testTag(etiquetaCampoRecuento(fila.productoId))
                .onFocusChanged {
                    if (conFoco[0] && !it.isFocused) vm.salirDelCampo(fila.productoId)
                    conFoco[0] = it.isFocused
                },
        )
    }
}

/** Columnas: producto, contado, teórico, diferencia y valor. */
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

/** La cabecera y las filas de unas diferencias; la usan «Ver diferencias» y el detalle de un recuento pasado. */
@Composable
internal fun TablaDiferencias(filas: List<FilaDiferencia>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Celda("Producto", 3f, negrita = true)
            Celda("Contado", 2f, negrita = true)
            Celda("Teórico", 2f, negrita = true)
            Celda("Diferencia", 2f, negrita = true)
            Celda("Valor", 2f, negrita = true)
        }
        HorizontalDivider()
        filas.forEach { f ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val rojo = if (f.negativa) MaterialTheme.colorScheme.error else Color.Unspecified
                    Celda(f.nombre, 3f, negrita = true)
                    Celda(f.contado, 2f)
                    Celda(f.teorico, 2f)
                    Celda(
                        f.diferencia, 2f, color = rojo, negrita = f.negativa,
                        modifier = if (f.negativa) Modifier.testTag(ETIQUETA_DIFERENCIA_NEGATIVA) else Modifier,
                    )
                    Celda(f.valor, 2f, color = rojo)
                }
                if (f.cambio) {
                    Text(
                        "Ha cambiado mientras contabas: cuéntalo otra vez o confirma",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            HorizontalDivider()
        }
    }
}

/** El aviso de las cuentas abiertas con lo servido sin cobrar, en el color de error. */
@Composable
private fun AvisoCuentasAbiertas(texto: String, modifier: Modifier = Modifier) {
    Text(texto, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge, modifier = modifier)
}

/** «Ver diferencias»: el aviso de cuentas abiertas, las de los contados, los no contados, el total y los botones. */
@Composable
private fun Diferencias(d: DiferenciasVista, vm: RecuentoViewModel) {
    Column {
        d.avisoCuentasAbiertas?.let { AvisoCuentasAbiertas(it, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (d.filas.isEmpty()) Text("No has contado ningún producto", style = MaterialTheme.typography.bodyMedium)
            else TablaDiferencias(d.filas)
            if (d.noContados.isNotEmpty()) {
                Text("No contados: ${d.noContados.size}", style = MaterialTheme.typography.titleSmall)
                Text(d.noContados.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
            }
        }
        HorizontalDivider()
        Text(
            "Total: ${d.total.format()}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp),
        )
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::volverAContar) { Text("Volver a contar") }
            Button(onClick = vm::pedirConfirmar, enabled = !d.confirmando) { Text("Confirmar") }
        }
    }
}
