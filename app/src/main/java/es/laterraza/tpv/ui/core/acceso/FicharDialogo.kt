package es.laterraza.tpv.ui.core.acceso

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import es.laterraza.tpv.ui.comandera.QuienEresComun
import kotlinx.coroutines.delay

/** Lo que dura en pantalla «Entrada fichada…» antes de volver a donde se estaba. */
const val MENSAJE_FICHAJE_MS = 3_000L

/**
 * «Fichar» (spec §3): la lista de quien puede fichar y el teclado del PIN, con el botón «Fichar entrada» o
 * «Fichar salida · desde las 12:03». Al terminar, el mensaje ([EstadoFicharUi.hecho]) se ve unos segundos y
 * [alCerrar] vuelve a donde se estaba; con una salida pendiente, se queda hasta «Aceptar». Cuenta sus toques y retiene la sesión de la tablet mientras está abierto.
 */
@Composable
fun FicharDialogo(
    estado: EstadoFicharUi,
    alElegir: (String) -> Unit,
    alTeclear: (Char) -> Unit,
    alBorrar: () -> Unit,
    alFichar: () -> Unit,
    alCerrar: () -> Unit,
) {
    val cerrar by rememberUpdatedState(alCerrar)
    // Con una salida pendiente el aviso no se cierra solo: queda hasta «Aceptar».
    if (estado.hecho != null && estado.salidaPendiente == null) {
        LaunchedEffect(estado.hecho) {
            delay(MENSAJE_FICHAJE_MS)
            cerrar()
        }
    }
    // Mientras se ficha no se cierra: se perdería el mensaje de un fichaje ya guardado.
    Dialog(onDismissRequest = { if (!estado.fichando) alCerrar() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.dialogoDeTablet().widthIn(max = 480.dp).fillMaxWidth(0.9f)
                .let { if (estado.hecho == null) it.fillMaxHeight(0.95f) else it },
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val hecho = estado.hecho
                if (hecho != null) {
                    Text(hecho, style = MaterialTheme.typography.headlineSmall)
                    estado.salidaPendiente?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Button(onClick = alCerrar, modifier = Modifier.align(Alignment.End)) { Text("Aceptar") }
                } else {
                    Box(Modifier.weight(1f)) {
                        QuienEresComun(
                            empleados = estado.empleados,
                            elegido = estado.elegido,
                            pin = estado.pin,
                            error = estado.error,
                            entrando = estado.fichando,
                            alElegir = alElegir,
                            alTeclear = alTeclear,
                            alBorrar = alBorrar,
                            alEntrar = alFichar,
                            titulo = "¿Quién ficha?",
                            textoBoton = estado.textoBoton(),
                            botonAparte = true,
                        )
                    }
                    TextButton(onClick = alCerrar, modifier = Modifier.align(Alignment.End)) { Text("Cancelar") }
                }
            }
        }
    }
}

/**
 * «No has fichado la entrada» (spec §3): sale a un camarero que entra sin un tramo abierto. No bloquea:
 * **Fichar ahora** abre Fichar con él ya elegido y **Seguir sin fichar** lo quita.
 */
@Composable
fun AvisoSinFichar(alFicharAhora: () -> Unit, alSeguir: () -> Unit) {
    AlertDialog(
        onDismissRequest = alSeguir,
        modifier = Modifier.dialogoDeTablet(),
        title = { Text("No has fichado la entrada") },
        confirmButton = { Button(onClick = alFicharAhora) { Text("Fichar ahora") } },
        dismissButton = { TextButton(onClick = alSeguir) { Text("Seguir sin fichar") } },
    )
}
