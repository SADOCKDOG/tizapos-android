package es.laterraza.tpv.ui.core.cuenta

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.NotaRapida
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion

/** Un botón por formato, con su precio. */
@Composable
fun DialogoFormato(producto: Producto, alElegir: (String) -> Unit, alCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(producto.nombre) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                producto.formatos.sortedBy { it.orden }.forEach { f ->
                    Button(onClick = { alElegir(f.id) }, modifier = Modifier.fillMaxWidth()) {
                        Text("${f.nombre} · ${f.precio.format()}")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

/** Lo que se puede hacer con una línea, según su estado. */
@Composable
fun DialogoLinea(
    linea: LineaCuenta,
    alergenos: Set<Alergeno>,
    notasRapidas: List<NotaRapida>,
    alGuardarNota: (String?) -> Unit,
    alServir: () -> Unit,
    alInvitar: () -> Unit,
    alAnular: () -> Unit,
    alCerrar: () -> Unit,
) {
    var nota by rememberSaveable(linea.id) { mutableStateOf(linea.nota.orEmpty()) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("${linea.cantidad} × ${linea.nombre} (${linea.nombreFormato})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (alergenos.isNotEmpty()) {
                    Text(
                        "Alérgenos: " + alergenos.joinToString(", ") { it.codigo.lowercase() },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (linea.estado == EstadoLinea.PENDIENTE) {
                    OutlinedTextField(
                        value = nota,
                        onValueChange = { nota = it.take(LIMITE_NOTA) },
                        label = { Text("Nota para cocina o barra") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(notasRapidas, key = { it.id }) { n ->
                            OutlinedButton(onClick = { nota = n.texto }) { Text(n.texto) }
                        }
                    }
                    Button(onClick = { alGuardarNota(nota) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Guardar nota")
                    }
                } else {
                    linea.nota?.let { Text("Nota: $it") }
                }
                if (linea.estado == EstadoLinea.MARCHADA) {
                    Button(onClick = alServir, modifier = Modifier.fillMaxWidth()) { Text("Servida") }
                }
                if (linea.viva && !linea.esInvitacion) {
                    OutlinedButton(onClick = alInvitar, modifier = Modifier.fillMaxWidth()) { Text("Invitar") }
                }
                if (linea.viva) {
                    OutlinedButton(onClick = alAnular, modifier = Modifier.fillMaxWidth()) { Text("Anular") }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}

/**
 * Elegir motivo de la lista cerrada y, si hace falta, escribir la nota. La
 * comprobación de la nota la hace el dominio (`MotivoAnulacion.validarNota`).
 */
@Composable
fun DialogoAnular(
    titulo: String,
    motivos: List<MotivoAnulacion>,
    alAnular: (motivoId: String, nota: String?) -> Unit,
    alCancelar: () -> Unit,
) {
    var elegido by rememberSaveable { mutableStateOf<String?>(null) }
    var nota by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                motivos.sortedBy { it.orden }.forEach { m ->
                    val texto = if (m.exigeNota) "${m.texto} (con nota)" else m.texto
                    if (m.id == elegido) {
                        Button(onClick = { elegido = m.id }, modifier = Modifier.fillMaxWidth()) { Text(texto) }
                    } else {
                        OutlinedButton(onClick = { elegido = m.id }, modifier = Modifier.fillMaxWidth()) { Text(texto) }
                    }
                }
                OutlinedTextField(
                    value = nota,
                    onValueChange = { nota = it.take(LIMITE_NOTA) },
                    label = { Text("Nota") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            val motivo = elegido
            TextButton(onClick = { if (motivo != null) alAnular(motivo, nota) }, enabled = motivo != null) {
                Text("Anular")
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

@Composable
fun DialogoInvitar(linea: LineaCuenta, alInvitar: (String) -> Unit, alCancelar: () -> Unit) {
    var motivo by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Invitar: ${linea.nombre}") },
        text = {
            OutlinedTextField(
                value = motivo,
                onValueChange = { motivo = it.take(LIMITE_NOTA) },
                label = { Text("Motivo") },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { alInvitar(motivo) }) { Text("Invitar") } },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

private const val LIMITE_NOTA = 80
