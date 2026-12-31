package es.laterraza.tpv.ui.core.cobro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.data.tarjeta.CobroSimulado
import es.laterraza.tpv.data.tarjeta.RespuestaSimulada
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/** La pantalla del datáfono de mentira: hace lo que haría el cliente con su tarjeta. No se cierra tocando fuera. */
@Composable
fun DatafonoSimuladoDialogo(cobro: CobroSimulado?, alResponder: (RespuestaSimulada) -> Unit) {
    if (cobro == null) return
    AlertDialog(
        onDismissRequest = { },
        modifier = Modifier.dialogoDeTablet(),
        title = { Text("Datáfono simulado") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Acerque la tarjeta: ${cobro.importe.format()}", style = MaterialTheme.typography.headlineSmall)
                Text("No es un cobro de verdad. Elige cómo acaba:")
                OutlinedButton(onClick = { alResponder(RespuestaSimulada.DENEGAR) }, Modifier.fillMaxWidth()) { Text("Denegar") }
                OutlinedButton(onClick = { alResponder(RespuestaSimulada.CANCELAR) }, Modifier.fillMaxWidth()) { Text("Cancelar en el datáfono") }
                OutlinedButton(onClick = { alResponder(RespuestaSimulada.CORTAR) }, Modifier.fillMaxWidth()) { Text("Cortar la conexión") }
            }
        },
        confirmButton = { Button(onClick = { alResponder(RespuestaSimulada.APROBAR) }) { Text("Aprobar") } },
    )
}
