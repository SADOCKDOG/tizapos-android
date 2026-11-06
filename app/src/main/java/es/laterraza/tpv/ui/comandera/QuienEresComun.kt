package es.laterraza.tpv.ui.comandera

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.gestion.ReglasPin

/**
 * «¿Quién eres?»: la lista de empleados (id y nombre) y el teclado del PIN. La comparten el móvil y la tablet.
 * El PIN se enseña con puntos; «Entrar» espera a que haya alguien elegido y un PIN de longitud válida.
 */
@Composable
fun QuienEresComun(
    empleados: List<Pair<String, String>>,
    elegido: String?,
    pin: String,
    error: String?,
    entrando: Boolean,
    alElegir: (String) -> Unit,
    alTeclear: (Char) -> Unit,
    alBorrar: () -> Unit,
    alEntrar: () -> Unit,
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("¿Quién eres?", style = MaterialTheme.typography.headlineSmall)
        LazyColumn(Modifier.weight(1f)) {
            items(empleados, key = { it.first }) { (id, nombre) ->
                Row(
                    Modifier.fillMaxWidth().clickable { alElegir(id) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = id == elegido, onClick = { alElegir(id) })
                    Text(nombre, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Text(
            "PIN: " + "•".repeat(pin.length),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val filas = listOf("123", "456", "789")
        filas.forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fila.forEach { c ->
                    OutlinedButton(onClick = { alTeclear(c) }, modifier = Modifier.weight(1f).height(56.dp)) { Text(c.toString()) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = alBorrar, modifier = Modifier.weight(1f).height(56.dp)) { Text("Borrar") }
            OutlinedButton(onClick = { alTeclear('0') }, modifier = Modifier.weight(1f).height(56.dp)) { Text("0") }
            Button(
                onClick = alEntrar,
                enabled = elegido != null && pin.length >= ReglasPin.MINIMO && !entrando,
                modifier = Modifier.weight(1f).height(56.dp),
            ) { Text("Entrar") }
        }
    }
}
