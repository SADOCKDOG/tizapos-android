package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.impresion.COLUMNAS_POSIBLES
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoPrueba
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

@Composable
fun ImpresorasGestionPantalla(vm: ImpresorasGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    if (!v.cargada) return Cargando()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "La de caja saca el ticket y la precuenta y abre el cajón.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = vm::nueva, modifier = Modifier.height(56.dp)) { Text("Añadir impresora") }
        }
        if (v.impresoras.isEmpty()) {
            Text("Aún no hay impresoras. Añade la de la barra con su IP.", style = MaterialTheme.typography.bodyLarge)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(v.impresoras, key = { it.id }) { i ->
                TarjetaImpresora(i, esCaja = i.id == v.cajaId, prueba = v.pruebas[i.id], probando = i.id in v.probando, vm)
            }
        }
    }
    v.ficha?.let { FichaImpresoraDialogo(it, vm) }
}

@Composable
private fun TarjetaImpresora(i: Impresora, esCaja: Boolean, prueba: ResultadoPrueba?, probando: Boolean, vm: ImpresorasGestionViewModel) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val titulo = buildString {
                append(i.nombre)
                if (esCaja) append(" · Caja")
                if (!i.activa) append(" · Dada de baja")
            }
            Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(i.resumen(), style = MaterialTheme.typography.bodyMedium)
            prueba?.let {
                Text(
                    "Última prueba: ${it.texto}",
                    color = if (it.bien) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.probar(i) }, enabled = !probando, modifier = Modifier.height(48.dp)) {
                    Text(if (probando) "Imprimiendo…" else "Imprimir de prueba")
                }
                OutlinedButton(onClick = { vm.editar(i) }, modifier = Modifier.height(48.dp)) { Text("Editar") }
                if (i.activa && !esCaja) {
                    OutlinedButton(onClick = { vm.hacerCaja(i) }, modifier = Modifier.height(48.dp)) { Text("Usar para caja") }
                }
                if (i.activa) {
                    OutlinedButton(onClick = { vm.darDeBaja(i) }, modifier = Modifier.height(48.dp)) { Text("Dar de baja") }
                } else {
                    OutlinedButton(onClick = { vm.recuperar(i) }, modifier = Modifier.height(48.dp)) { Text("Recuperar") }
                }
            }
        }
    }
}

@Composable
private fun FichaImpresoraDialogo(f: FichaImpresora, vm: ImpresorasGestionViewModel) {
    val b = f.borrador
    AlertDialog(
        onDismissRequest = vm::cerrarFicha,
        title = { Text(if (f.id == null) "Impresora nueva" else "Editar impresora") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo("Nombre", b.nombre, f.errores.de("nombre"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(nombre = it)) }
                Campo("IP", b.host, f.errores.de("host"), Modifier.fillMaxWidth(), KeyboardType.Uri) { vm.cambiar(b.copy(host = it)) }
                Campo("Puerto", b.puerto, f.errores.de("puerto"), Modifier.fillMaxWidth(), KeyboardType.Number) { vm.cambiar(b.copy(puerto = it)) }
                Elegir(
                    "Columnas",
                    COLUMNAS_POSIBLES.map { it.toString() to "$it columnas" },
                    b.columnas.toString(),
                    f.errores.de("columnas"),
                    Modifier.fillMaxWidth(),
                ) { vm.cambiar(b.copy(columnas = it.toInt())) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(b.tieneCajon, { vm.cambiar(b.copy(tieneCajon = it)) })
                    Text("Tiene cajón")
                }
            }
        },
        confirmButton = { Button(onClick = vm::guardar) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarFicha) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}
