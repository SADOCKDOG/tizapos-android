package es.laterraza.tpv.ui.rol

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.application.Rol
import es.laterraza.tpv.domain.LEMA
import es.laterraza.tpv.domain.MARCA

/** La primera vez en una instalación nueva (spec §7.1). */
@Composable
fun ElegirRolPantalla(alElegir: (Rol) -> Unit) {
    var confirmarCore by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(MARCA, style = MaterialTheme.typography.headlineLarge)
        Text(LEMA, style = MaterialTheme.typography.bodyLarge)
        Text("¿Cómo se va a usar este dispositivo?", style = MaterialTheme.typography.headlineSmall)
        Button(onClick = { alElegir(Rol.COMANDERA) }, modifier = Modifier.fillMaxWidth().height(64.dp)) { Text("Comandera") }
        OutlinedButton(onClick = { confirmarCore = true }, modifier = Modifier.fillMaxWidth().height(64.dp)) { Text("Caja (Core)") }
    }
    if (confirmarCore) {
        AlertDialog(
            onDismissRequest = { confirmarCore = false },
            title = { Text("¿Usar este dispositivo como caja?") },
            text = { Text("En el bar solo hay una caja. Para cambiarlo después habría que borrar los datos de la app.") },
            confirmButton = { Button(onClick = { alElegir(Rol.CORE) }) { Text("Usar como caja") } },
            dismissButton = { TextButton(onClick = { confirmarCore = false }) { Text("Cancelar") } },
        )
    }
}
