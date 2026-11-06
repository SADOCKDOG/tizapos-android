package es.laterraza.tpv.ui.core.gestion

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.ahoraCada
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

private fun contacto(d: Dispositivo, ahora: Long): String {
    val ts = d.ultimoContactoTs ?: return "Aún no se ha conectado"
    val min = (ahora - ts) / 60_000L
    return if (min < 1) "Último contacto: ahora mismo" else "Último contacto: hace $min min"
}

@Composable
fun DispositivosGestionPantalla(vm: DispositivosGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    // El QR lleva un código secreto: al salir de la pestaña se anula.
    // El reparto también se cierra al salir, pero no al girar la tablet: el servidor debe seguir.
    val actividad = LocalContext.current as? Activity
    DisposableEffect(Unit) {
        onDispose {
            vm.cancelarQr()
            if (actividad?.isChangingConfigurations != true) vm.cerrarReparto()
        }
    }
    val ahora by ahoraCada(vm.reloj, 1_000L)
    if (!v.cargada) return Cargando()
    val nombres = v.empleados.associate { it.id to it.nombre }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "Las comanderas son los móviles de los camareros. Se emparejan leyendo un QR de esta tablet.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = vm::abrirReparto, modifier = Modifier.height(56.dp)) { Text("Repartir la app") }
                Button(onClick = vm::emparejar, modifier = Modifier.height(56.dp)) { Text("Emparejar comandera") }
            }
        }
        if (v.dispositivos.isEmpty()) Text("Aún no hay comanderas emparejadas.", style = MaterialTheme.typography.bodyLarge)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(v.dispositivos, key = { it.id }) { d ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            d.nombre + if (d.activo) "" else " · Revocada",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text("Empleado por defecto: ${nombres[d.empleadoPorDefectoId] ?: d.empleadoPorDefectoId}", style = MaterialTheme.typography.bodyMedium)
                        Text(contacto(d, ahora), style = MaterialTheme.typography.bodyMedium)
                        if (d.activo) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { vm.editar(d) }, modifier = Modifier.height(48.dp)) { Text("Editar") }
                                OutlinedButton(onClick = { vm.pedirRevocar(d) }, modifier = Modifier.height(48.dp)) { Text("Revocar") }
                            }
                        }
                    }
                }
            }
        }
    }
    val activos = v.empleados.filter { it.activo }.map { it.id to it.nombre }
    v.formulario?.let { f ->
        AlertDialog(
            onDismissRequest = vm::cerrarFormulario,
            title = { Text("Emparejar comandera") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("Nombre del móvil", f.nombre, f.errores.de("nombre"), Modifier.fillMaxWidth()) { vm.cambiarFormulario(f.copy(nombre = it)) }
                    Elegir("Empleado por defecto", activos, f.empleadoId, null, Modifier.fillMaxWidth()) { vm.cambiarFormulario(f.copy(empleadoId = it)) }
                }
            },
            confirmButton = { Button(onClick = vm::generarQr) { Text("Mostrar QR") } },
            dismissButton = { TextButton(onClick = vm::cerrarFormulario) { Text("Cancelar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
    v.qr?.let { qr ->
        val segundos = ((qr.expiraTs - ahora) / 1_000L).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Escanéalo con la comandera") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    QrImagen(qr.texto, Modifier.size(320.dp))
                    Text(
                        if (segundos > 0) "Caduca en %d:%02d".format(segundos / 60, segundos % 60) else "Ha caducado: genera otro",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (qr.codigo.isNotEmpty()) {
                        Text(
                            "¿Sin cámara? Dirección ${qr.direccion} · Código ${qr.codigo} · Huella ${qr.huella}",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = vm::cancelarQr) { Text("Cancelar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
    v.reparto?.let { r ->
        DialogoReparto(r, ahora, alCerrar = vm::cerrarReparto, alReintentar = vm::abrirReparto)
    }
    v.solicitud?.let { s ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("¿Emparejar «${s.nombre}» (${s.modelo})?") },
            text = { Text("Empleado por defecto: ${nombres[s.empleadoId] ?: s.empleadoId}") },
            confirmButton = { Button(onClick = vm::aceptar) { Text("Aceptar") } },
            dismissButton = { TextButton(onClick = vm::rechazar) { Text("Rechazar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
    v.edicion?.let { ed ->
        AlertDialog(
            onDismissRequest = vm::cerrarEdicion,
            title = { Text("Editar comandera") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("Nombre del móvil", ed.nombre, ed.errores.de("nombre"), Modifier.fillMaxWidth()) { vm.cambiarEdicion(ed.copy(nombre = it)) }
                    Elegir("Empleado por defecto", activos, ed.empleadoId, null, Modifier.fillMaxWidth()) { vm.cambiarEdicion(ed.copy(empleadoId = it)) }
                }
            },
            confirmButton = { Button(onClick = vm::guardarEdicion) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = vm::cerrarEdicion) { Text("Cancelar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
    v.revocando?.let { d ->
        AlertDialog(
            onDismissRequest = vm::cancelarRevocar,
            title = { Text("¿Revocar «${d.nombre}»?") },
            text = { Text("Ese móvil dejará de poder usarse hasta que se empareje otra vez.") },
            confirmButton = { Button(onClick = vm::confirmarRevocar) { Text("Revocar") } },
            dismissButton = { TextButton(onClick = vm::cancelarRevocar) { Text("Cancelar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
}
