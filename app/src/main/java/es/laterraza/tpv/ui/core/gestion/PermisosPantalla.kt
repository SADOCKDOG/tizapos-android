package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

@Composable
fun PermisosPantalla(vm: GestionViewModel) {
    val permitido by vm.camarerosMarcanAgotado.collectAsState()
    val minutos by vm.minutosCierre.collectAsState()
    val interruptores by vm.ajustesPermisos.collectAsState()
    val minutosTablet by vm.minutosSesionTablet.collectAsState()
    val errores by vm.erroresPin.collectAsState()
    val cambiado by vm.pinCambiado.collectAsState()
    var cambiando by remember { mutableStateOf(false) }
    // Se cierra solo cuando el PIN se cambia bien; si hay errores, la ficha sigue abierta para corregirlos.
    LaunchedEffect(cambiado) { cambiando = false }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Los camareros pueden marcar agotado", modifier = Modifier.weight(1f))
            Switch(permitido, vm::cambiarPermiso)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Cerrar Gestión tras")
            SesionEncargado.MINUTOS_POSIBLES.forEach { m ->
                FilterChip(selected = m == minutos, onClick = { vm.cambiarCierre(m) }, label = { Text("$m min") })
            }
            Text("sin uso")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Los camareros pueden cobrar", modifier = Modifier.weight(1f))
            Switch(interruptores.camarerosCobran, vm::cambiarCamarerosCobran)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Los camareros pueden abrir el cajón sin cobrar", modifier = Modifier.weight(1f))
            Switch(interruptores.camarerosAbrenCajon, vm::cambiarCamarerosAbrenCajon)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Cerrar la sesión de la tablet tras")
            SesionEncargado.MINUTOS_POSIBLES.forEach { m ->
                FilterChip(selected = m == minutosTablet, onClick = { vm.cambiarMinutosSesionTablet(m) }, label = { Text("$m min") })
            }
        }
        Button(onClick = { vm.limpiarErroresPin(); cambiando = true }) { Text("Cambiar PIN") }
    }
    if (cambiando) {
        val ocupado by vm.verificando.collectAsState()
        var actual by remember { mutableStateOf("") }
        var nuevo by remember { mutableStateOf("") }
        var repetido by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { vm.limpiarErroresPin(); cambiando = false },
            title = { Text("Cambiar PIN") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple("PIN actual", actual) { s: String -> actual = s },
                        Triple("PIN nuevo", nuevo) { s: String -> nuevo = s },
                        Triple("Repite el PIN nuevo", repetido) { s: String -> repetido = s },
                    ).forEachIndexed { i, (etiqueta, valor, alCambiar) ->
                        val error = errores.firstOrNull { it.campo == listOf("actual", "pin", "repetido")[i] }?.texto
                        OutlinedTextField(
                            valor, { v -> alCambiar(v.filter { it.isDigit() }.take(6)) }, label = { Text(etiqueta) },
                            singleLine = true, isError = error != null, supportingText = error?.let { { Text(it) } },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                                imeAction = if (i == 2) ImeAction.Done else ImeAction.Next,
                            ),
                            keyboardActions = KeyboardActions(onDone = { if (!ocupado) vm.cambiarPin(actual, nuevo, repetido) }),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.cambiarPin(actual, nuevo, repetido) }, enabled = !ocupado) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { vm.limpiarErroresPin(); cambiando = false }) { Text("Cancelar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
}
