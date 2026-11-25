package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Gestión › Fiscal (spec §5.3): cuántos registros tiene la cadena de ensayo, el primero y el último, y el botón que
 * la comprueba. La explicación de que es un ensayo se ve siempre.
 */
@Composable
fun FiscalPantalla(vm: FiscalViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    // La consulta se hace al abrir la pestaña, no al arrancar la app.
    LaunchedEffect(Unit) { vm.abrir() }

    Column(
        Modifier.padding(16.dp).verticalScroll(rememberScrollState()).widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Cadena fiscal (ensayo)", style = MaterialTheme.typography.titleMedium)
        Text("Es un ensayo: no se envía a la AEAT ni sale en el ticket.", style = MaterialTheme.typography.bodyMedium)
        val resumen = v.resumen ?: return@Column
        if (resumen.registros == 0) {
            Text(TEXTO_SIN_REGISTROS, style = MaterialTheme.typography.bodyLarge)
        } else {
            Text("Registros: ${resumen.registros}", style = MaterialTheme.typography.bodyLarge)
            val primero = resumen.primerTicket
            val ultimo = resumen.ultimoTicket
            if (primero != null && ultimo != null) {
                val fecha = v.ultimo?.let { " ($it)" }.orEmpty()
                Text("Primero: $primero · Último: $ultimo$fecha", style = MaterialTheme.typography.bodyLarge)
            }
        }
        Button(onClick = vm::comprobar) { Text("Comprobar la cadena") }
        v.resultado.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
    }
}
