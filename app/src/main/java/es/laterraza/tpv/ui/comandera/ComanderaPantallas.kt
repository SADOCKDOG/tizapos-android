package es.laterraza.tpv.ui.comandera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.ui.core.MostrarMensaje

@Composable
fun ComanderaRaiz(vm: ComanderaViewModel) {
    val paso by vm.paso.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)

    // Atrás: en la espera la cancela; con el PIN a medias lo borra; en el resto, lo normal del sistema
    // (en Inicio no cierra la sesión: un cierre sin querer es peor que salir de la app).
    val p = paso
    BackHandler(enabled = p is PasoComandera.Esperando) { vm.cancelarEspera() }
    BackHandler(enabled = p is PasoComandera.QuienEres && p.pin.isNotEmpty()) { vm.limpiarPin() }

    Scaffold(snackbarHost = { SnackbarHost(avisos) }) { relleno ->
        Box(Modifier.padding(relleno).fillMaxSize().padding(16.dp)) {
            when (p) {
                PasoComandera.Cargando -> CargandoCaja(vm)
                PasoComandera.Emparejar -> Emparejar(vm)
                is PasoComandera.Esperando -> Centrado(
                    if (p.reintentando) "Sin conexión con la caja. Reintentando…" else "Esperando a que el encargado acepte en la caja…",
                )
                is PasoComandera.QuienEres -> QuienEres(p, vm)
                is PasoComandera.Inicio -> Inicio(p, vm)
            }
        }
    }
}

@Composable
private fun CargandoCaja(vm: ComanderaViewModel) {
    var confirmando by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        OutlinedButton(onClick = vm::reintentar) { Text("Reintentar") }
        TextButton(onClick = { confirmando = true }) { Text("Emparejar de nuevo") }
    }
    if (confirmando) {
        AlertDialog(
            onDismissRequest = { confirmando = false },
            title = { Text("¿Emparejar este móvil de nuevo?") },
            text = { Text("Habrá que leer otra vez el QR en la caja.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmando = false
                    vm.emparejarDeNuevo()
                }) { Text("Emparejar de nuevo") }
            },
            dismissButton = { TextButton(onClick = { confirmando = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Centrado(texto: String) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Text(texto, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Emparejar(vm: ComanderaViewModel) {
    val contexto = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Este móvil todavía no está emparejado con la caja.", style = MaterialTheme.typography.titleMedium)
        Text("En la tablet: Gestión › Dispositivos › Emparejar comandera.", style = MaterialTheme.typography.bodyMedium)
        Button(
            onClick = {
                val opciones = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                GmsBarcodeScanning.getClient(contexto, opciones).startScan()
                    .addOnSuccessListener { vm.leido(it.rawValue) }
                    .addOnFailureListener { vm.falloEscaner() }
            },
            modifier = Modifier.fillMaxWidth().height(64.dp),
        ) { Text("Escanear el QR de la caja") }
    }
}

@Composable
private fun QuienEres(p: PasoComandera.QuienEres, vm: ComanderaViewModel) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("¿Quién eres?", style = MaterialTheme.typography.headlineSmall)
        LazyColumn(Modifier.weight(1f)) {
            items(p.empleados, key = { it.id }) { e ->
                Row(
                    Modifier.fillMaxWidth().clickable { vm.elegir(e.id) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = e.id == p.elegido, onClick = { vm.elegir(e.id) })
                    Text(e.nombre, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Text(
            "PIN: " + "•".repeat(p.pin.length),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        p.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val filas = listOf("123", "456", "789")
        filas.forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fila.forEach { c ->
                    OutlinedButton(onClick = { vm.teclear(c) }, modifier = Modifier.weight(1f).height(56.dp)) { Text(c.toString()) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::borrar, modifier = Modifier.weight(1f).height(56.dp)) { Text("Borrar") }
            OutlinedButton(onClick = { vm.teclear('0') }, modifier = Modifier.weight(1f).height(56.dp)) { Text("0") }
            Button(
                onClick = vm::entrar,
                enabled = p.elegido != null && p.pin.length >= ReglasPin.MINIMO && !p.entrando,
                modifier = Modifier.weight(1f).height(56.dp),
            ) { Text("Entrar") }
        }
    }
}

@Composable
private fun Inicio(p: PasoComandera.Inicio, vm: ComanderaViewModel) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (!p.conectado) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text("Sin conexión con la caja", modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        Text("Hola, ${p.sesion.nombre}", style = MaterialTheme.typography.headlineSmall)
        Text(if (p.conectado) "Conectado a la caja" else "Reintentando…", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = vm::cerrarSesion, modifier = Modifier.height(56.dp)) { Text("Cerrar sesión") }
    }
}
