package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Gestión › Caja: el fondo fijo (en euros) y la hora a la que empieza la jornada. Cada campo se guarda por separado. */
@Composable
fun CajaGestionPantalla(vm: CajaGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            OutlinedTextField(
                v.fondo, vm::cambiarFondo, label = { Text("Fondo fijo") }, suffix = { Text("€") }, singleLine = true,
                isError = v.errores.any { it.campo == "fondo" },
                supportingText = v.errores.firstOrNull { it.campo == "fondo" }?.let { { Text(it.texto) } }
                    ?: { Text("Lo que debe haber en la caja al abrir") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 360.dp),
            )
            Button(onClick = vm::guardarFondo, modifier = Modifier.padding(top = 6.dp)) { Text("Guardar") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            OutlinedTextField(
                v.inicio, vm::cambiarInicio, label = { Text("Hora de inicio de jornada") }, singleLine = true,
                isError = v.errores.any { it.campo == "inicio" },
                supportingText = v.errores.firstOrNull { it.campo == "inicio" }?.let { { Text(it.texto) } }
                    ?: { Text("HH:mm. Antes de esta hora, las ventas son del día anterior") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 360.dp),
            )
            Button(onClick = vm::guardarInicio, modifier = Modifier.padding(top = 6.dp)) { Text("Guardar") }
        }
    }
}
