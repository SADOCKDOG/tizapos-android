package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.border
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.horaMinuto
import java.time.DayOfWeek
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

private val LETRAS = listOf("L", "M", "X", "J", "V", "S", "D")
private val DIAS = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")

@Composable
fun CalendarioPantalla(vm: CalendarioViewModel) {
    val v by vm.estado.collectAsState()
    val cal = v.calendario ?: return
    val carta = v.carta ?: return

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1.2f).padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = vm::nueva) { Text("Nueva franja") }
                v.franja?.let { f -> TextButton(onClick = { vm.editar(f.id) }) { Text("Editar ${f.nombre}") } }
            }
            Row(Modifier.weight(1f)) {
                DayOfWeek.entries.forEachIndexed { i, dia ->
                    Column(Modifier.weight(1f).padding(2.dp).verticalScroll(rememberScrollState())) {
                        Text(DIAS[i], style = MaterialTheme.typography.labelMedium)
                        cal.normales.filter { dia in it.dias }.forEach { f ->
                            BloqueFranja(f, elegida = f.id == v.elegida) { vm.elegir(f.id) }
                        }
                    }
                }
            }
            BloqueFranja(cal.fueraDeServicio, elegida = cal.fueraDeServicio.id == v.elegida) { vm.elegir(cal.fueraDeServicio.id) }
        }
        VerticalDivider()
        Column(Modifier.weight(1f).padding(8.dp)) {
            val f = v.franja ?: return@Column
            Text("No disponibles en esta franja", style = MaterialTheme.typography.titleMedium)
            CopiarDe(cal.franjas.filter { it.id != f.id }) { vm.copiarDe(it) }
            LazyColumn {
                carta.familias.filter { it.activa }.sortedBy { it.familia.orden }.forEach { fam ->
                    val platos = carta.platos.filter { it.activo && it.producto.familiaId == fam.familia.id }.sortedBy { it.producto.orden }
                    item(key = "f-" + fam.familia.id) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(fam.familia.nombre, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Switch(platos.none { it.producto.id in f.noDisponibles }, { si -> vm.cambiarFamilia(fam.familia.id, !si) })
                        }
                    }
                    items(platos, key = { "p-" + it.producto.id }) { p ->
                        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.producto.nombre, modifier = Modifier.weight(1f))
                            Switch(p.producto.id !in f.noDisponibles, { si -> vm.cambiarNoDisponible(p.producto.id, !si) })
                        }
                    }
                }
            }
        }
    }

    v.ficha?.let { FichaFranja(it, v.errores.associate { e -> e.campo to e.texto }, vm) }
    if (v.descartar) DescartarCambios(v.original?.nombre?.ifBlank { null } ?: "la franja nueva", alSeguir = vm::seguirEditando, alDescartar = vm::descartarFicha)
}

@Composable
private fun BloqueFranja(f: Franja, elegida: Boolean, alTocar: () -> Unit) {
    Surface(
        color = if (elegida) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).clickable(onClick = alTocar),
    ) {
        Column(Modifier.padding(4.dp)) {
            Text(f.nombre, style = MaterialTheme.typography.labelLarge)
            if (!f.fueraDeServicio) Text("${horaMinuto(f.inicioMin)}–${horaMinuto(f.finMin)}", style = MaterialTheme.typography.labelSmall)
            if (!f.conCocina) Text("sin cocina", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun CopiarDe(otras: List<Franja>, alCopiar: (String) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { abierto = true }) { Text("Copiar de…") }
        DropdownMenu(abierto, { abierto = false }, modifier = Modifier.dialogoDeTablet()) {
            otras.forEach { o -> DropdownMenuItem(text = { Text(o.nombre) }, onClick = { abierto = false; alCopiar(o.id) }) }
        }
    }
}

/** «H:mm» o «HH:mm» a minutos; nulo si no se entiende. */
internal fun minutosDe(texto: String): Int? {
    val partes = texto.trim().split(":")
    if (partes.size != 2) return null
    val h = partes[0].toIntOrNull() ?: return null
    val m = partes[1].toIntOrNull() ?: return null
    return if (h in 0..23 && m in 0..59) h * 60 + m else null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FichaFranja(f: Franja, errores: Map<String, String>, vm: CalendarioViewModel) {
    var inicio by remember(f.id) { mutableStateOf(horaMinuto(f.inicioMin)) }
    var fin by remember(f.id) { mutableStateOf(horaMinuto(f.finMin)) }
    AlertDialog(
        onDismissRequest = vm::pedirCerrarFicha,
        title = { Text(if (f.id.isEmpty()) "Nueva franja" else f.nombre) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(f.nombre, { vm.cambiarFicha(f.copy(nombre = it)) }, label = { Text("Nombre") },
                    isError = "nombre" in errores, supportingText = errores["nombre"]?.let { { Text(it) } }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = if (f.fueraDeServicio) ImeAction.Done else ImeAction.Next),
                    keyboardActions = KeyboardActions(onDone = { vm.guardarFicha() }))
                if (!f.fueraDeServicio) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DayOfWeek.entries.forEachIndexed { i, d ->
                            FilterChip(d in f.dias, { vm.cambiarFicha(f.copy(dias = if (d in f.dias) f.dias - d else f.dias + d)) }, label = { Text(LETRAS[i]) })
                        }
                    }
                    errores["dias"]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(inicio, { inicio = it; minutosDe(it)?.let { m -> vm.cambiarFicha(f.copy(inicioMin = m)) } },
                            label = { Text("Desde") }, singleLine = true, modifier = Modifier.width(120.dp), isError = minutosDe(inicio) == null,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
                        OutlinedTextField(fin, { fin = it; minutosDe(it)?.let { m -> vm.cambiarFicha(f.copy(finMin = m)) } },
                            label = { Text("Hasta") }, singleLine = true, modifier = Modifier.width(120.dp), isError = minutosDe(fin) == null,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { if (minutosDe(inicio) != null && minutosDe(fin) != null) vm.guardarFicha() }))
                    }
                    if (minutosDe(inicio) == null || minutosDe(fin) == null) {
                        Text("Escribe las horas como 13:00", color = MaterialTheme.colorScheme.error)
                    }
                    errores["horas"]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(f.conCocina, { vm.cambiarFicha(f.copy(conCocina = it)) })
                        Text("Con cocina")
                    }
                }
            }
        },
        confirmButton = {
            // Una hora que no se lee no se guarda en silencio como la anterior.
            val horasBien = f.fueraDeServicio || (minutosDe(inicio) != null && minutosDe(fin) != null)
            TextButton(onClick = vm::guardarFicha, enabled = horasBien) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = vm::pedirCerrarFicha) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}
