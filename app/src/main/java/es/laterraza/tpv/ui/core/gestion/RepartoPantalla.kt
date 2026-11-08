package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/** El QR con el enlace al APK, o la razón de que no se pueda abrir. */
@Composable
fun DialogoReparto(r: RepartoMostrado, ahora: Long, alCerrar: () -> Unit, alReintentar: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Instalar la app en un móvil") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (r) {
                    is RepartoMostrado.Fallo -> Text(r.texto, style = MaterialTheme.typography.bodyLarge)
                    is RepartoMostrado.Abierto -> {
                        val s = ((r.expiraTs - ahora) / 1_000L).coerceAtLeast(0)
                        QrImagen(r.enlace, Modifier.size(320.dp))
                        Text("Se cierra en %d:%02d".format(s / 60, s % 60), style = MaterialTheme.typography.titleMedium)
                        Text("Lee el QR con la cámara del móvil, descarga e instala. ¿Sin cámara? Escribe en el navegador: ${r.enlace}")
                    }
                }
            }
        },
        confirmButton = {
            if (r is RepartoMostrado.Fallo) TextButton(onClick = alReintentar) { Text("Reintentar") }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}
