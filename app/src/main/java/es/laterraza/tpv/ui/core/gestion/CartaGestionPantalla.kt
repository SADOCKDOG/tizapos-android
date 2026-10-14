package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.CargaCarta
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.nombre

@Composable
fun CartaGestionPantalla(vm: CartaGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    val carta = v.carta ?: return
    var familiaEditada by remember { mutableStateOf<Pair<String?, String>?>(null) }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(260.dp).fillMaxHeight().padding(8.dp)) {
            TextButton(onClick = { familiaEditada = null to "" }) { Text("Nueva familia") }
            LazyColumn {
                items(carta.familias.sortedBy { it.familia.orden }, key = { it.familia.id }) { f ->
                    // El nombre va en su propia línea: al lado de los botones no cabía y se partía («Bebi-das»).
                    Column(Modifier.fillMaxWidth().clickable { vm.elegirFamilia(f.familia.id) }.padding(8.dp)) {
                        Text(
                            f.familia.nombre,
                            color = if (f.activa) Color.Unspecified else MaterialTheme.colorScheme.outline,
                            fontWeight = if (f.familia.id == v.familiaId) FontWeight.Bold else null,
                        )
                        Row {
                            TextButton(onClick = { familiaEditada = f.familia.id to f.familia.nombre }) { Text("Nombre") }
                            if (f.activa) TextButton(onClick = { vm.bajaFamilia(f.familia.id) }) { Text("Baja") }
                            else TextButton(onClick = { vm.recuperarFamilia(f.familia.id) }) { Text("Recuperar") }
                        }
                    }
                }
            }
        }
        VerticalDivider()
        Column(Modifier.weight(1f).fillMaxHeight().padding(8.dp)) {
            TextButton(onClick = { vm.editar(null) }, enabled = v.familiaId != null) { Text("Nuevo plato") }
            LazyColumn {
                items(
                    carta.platos.filter { it.producto.familiaId == v.familiaId }.sortedBy { it.producto.orden },
                    key = { it.producto.id },
                ) { p ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.editar(p.producto.id) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            p.producto.nombre,
                            color = if (p.activo) Color.Unspecified else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.weight(1f),
                        )
                        if (p.activo) {
                            if (p.producto.id in v.agotados) {
                                Text("Agotado", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                                TextButton(onClick = { vm.quitarAgotado(p.producto.id, p.producto.nombre) }) { Text("Ya hay otra vez") }
                            } else {
                                TextButton(onClick = { vm.marcarAgotado(p.producto.id, p.producto.nombre) }) { Text("Marcar agotado") }
                            }
                        }
                        if (p.activo) TextButton(onClick = { vm.darDeBaja(p.producto.id) }) { Text("Dar de baja") }
                        else TextButton(onClick = { vm.recuperar(p.producto.id) }) { Text("Recuperar") }
                    }
                }
            }
        }
    }

    v.borrador?.let { b -> FichaPlato(b, v.errores, v.reactivaFormatos, carta, vm) }
    familiaEditada?.let { (id, nombre) ->
        var texto by remember(id) { mutableStateOf(nombre) }
        AlertDialog(
            onDismissRequest = { familiaEditada = null },
            title = { Text(if (id == null) "Nueva familia" else "Nombre de la familia") },
            text = { OutlinedTextField(texto, { texto = it }, label = { Text("Nombre") }, singleLine = true) },
            confirmButton = {
                TextButton(
                    enabled = texto.isNotBlank(),
                    onClick = { vm.guardarFamilia(id, texto); familiaEditada = null },
                ) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { familiaEditada = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun FichaPlato(
    b: BorradorPlato,
    errores: List<ErrorCampo>,
    reactivaFormatos: Boolean,
    carta: CartaGestion,
    vm: CartaGestionViewModel,
) {
    fun error(campo: String) = errores.firstOrNull { it.campo == campo }?.texto
    AlertDialog(
        onDismissRequest = vm::cerrarFicha,
        title = { Text(if (b.id == null) "Nuevo plato" else b.nombre) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (reactivaFormatos) {
                    Text(
                        "Este plato tenía todos los formatos dados de baja; al guardar se activarán.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Campo("Nombre", b.nombre, error("nombre")) { vm.cambiarBorrador(b.copy(nombre = it)) }
                Elegir("Familia", carta.familias.map { it.familia.id to it.familia.nombre }, b.familiaId, error("familia")) { vm.cambiarBorrador(b.copy(familiaId = it)) }
                Elegir("Puesto", carta.puestos.map { it.id to it.nombre }, b.puestoId, error("puesto")) { vm.cambiarBorrador(b.copy(puestoId = it)) }
                Elegir("Pase", carta.pases.map { it.id to it.nombre }, b.paseId, error("pase")) { vm.cambiarBorrador(b.copy(paseId = it)) }
                Elegir("IVA", CargaCarta.IVA_ADMITIDOS.map { it.toString() to "$it %" }, b.iva.toString(), error("iva")) { vm.cambiarBorrador(b.copy(iva = it.toInt())) }
                Text("Formatos", style = MaterialTheme.typography.titleSmall)
                error("formatos")?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                b.formatos.forEachIndexed { i, f ->
                    fun cambiar(nuevo: BorradorFormato) =
                        vm.cambiarBorrador(b.copy(formatos = b.formatos.toMutableList().also { it[i] = nuevo }))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Campo("Nombre", f.nombre, error("formato.$i.nombre"), Modifier.weight(1f)) { cambiar(f.copy(nombre = it)) }
                        Campo("Precio (€)", f.precio, error("formato.$i.precio"), Modifier.weight(1f)) { cambiar(f.copy(precio = it)) }
                        Campo("Coste (€)", f.coste, error("formato.$i.coste"), Modifier.weight(1f)) { cambiar(f.copy(coste = it)) }
                        TextButton(onClick = {
                            if (i > 0) vm.cambiarBorrador(b.copy(formatos = b.formatos.toMutableList().also { l -> l.add(i - 1, l.removeAt(i)) }))
                        }) { Text("↑") }
                        TextButton(onClick = { vm.cambiarBorrador(b.copy(formatos = b.formatos.filterIndexed { j, _ -> j != i })) }) { Text("Quitar") }
                    }
                    error("formato.$i")?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
                TextButton(onClick = { vm.cambiarBorrador(b.copy(formatos = b.formatos + BorradorFormato(null, "", ""))) }) { Text("Añadir formato") }
                Text("Alérgenos", style = MaterialTheme.typography.titleSmall)
                Alergeno.TODOS.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(a in b.alergenos, { si -> vm.cambiarBorrador(b.copy(alergenos = if (si) b.alergenos + a else b.alergenos - a)) })
                        Text(a.nombre)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::guardar) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarFicha) { Text("Cancelar") } },
    )
}

@Composable
private fun Campo(etiqueta: String, valor: String, error: String?, modifier: Modifier = Modifier, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        valor, alCambiar, label = { Text(etiqueta) }, singleLine = true, isError = error != null,
        supportingText = error?.let { { Text(it) } }, modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Elegir(etiqueta: String, opciones: List<Pair<String, String>>, elegido: String, error: String?, alElegir: (String) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(abierto, { abierto = it }) {
        OutlinedTextField(
            opciones.firstOrNull { it.first == elegido }?.second.orEmpty(), {}, readOnly = true,
            label = { Text(etiqueta) }, isError = error != null, supportingText = error?.let { { Text(it) } },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(abierto, { abierto = false }) {
            opciones.forEach { (id, nombre) -> DropdownMenuItem(text = { Text(nombre) }, onClick = { alElegir(id); abierto = false }) }
        }
    }
}
