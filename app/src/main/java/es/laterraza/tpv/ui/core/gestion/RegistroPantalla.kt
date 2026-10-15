package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun RegistroPantalla(vm: RegistroViewModel) {
    LaunchedEffect(Unit) { vm.recargar() }
    val lineas by vm.lineas.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().padding(8.dp)) {
        items(lineas) { l ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text("${l.cuando} · ${l.quien} · ${l.que}" + (l.sobre?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodyMedium)
                l.antes?.let { Text("Antes: $it", style = MaterialTheme.typography.bodySmall) }
                l.despues?.let { Text("Después: $it", style = MaterialTheme.typography.bodySmall) }
            }
            HorizontalDivider()
        }
    }
}
