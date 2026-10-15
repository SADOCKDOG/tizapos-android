package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.ui.core.Cargando

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

@Composable
fun EmisorGestionPantalla(vm: EmisorGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    if (!v.cargada) return Cargando()
    val b = v.borrador
    Row(
        Modifier.fillMaxSize().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Los datos que imprime el ticket. El NIF y el titular son obligatorios.", style = MaterialTheme.typography.bodyMedium)
            Campo("Nombre comercial", b.nombreComercial, v.errores.de("nombreComercial"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(nombreComercial = it)) }
            Campo("Nombre y apellidos del titular", b.titular, v.errores.de("titular"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(titular = it)) }
            Campo("NIF (DNI o NIE)", b.nif, v.errores.de("nif"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(nif = it)) }
            Campo("Dirección (línea 1)", b.direccion1, v.errores.de("direccion1"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(direccion1 = it)) }
            Campo("Dirección (línea 2)", b.direccion2, v.errores.de("direccion2"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(direccion2 = it)) }
            Campo("Teléfono", b.telefono, v.errores.de("telefono"), Modifier.fillMaxWidth(), KeyboardType.Phone, vm::guardar) { vm.cambiar(b.copy(telefono = it)) }
            Button(onClick = vm::guardar, modifier = Modifier.height(56.dp)) { Text("Guardar") }
        }
        Column(Modifier.width(360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Así sale en el ticket", style = MaterialTheme.typography.titleMedium)
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    v.vistaPrevia.forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}
