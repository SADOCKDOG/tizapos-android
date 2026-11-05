package es.laterraza.tpv.ui.comandera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.lan.ResultadoVersion

private const val CONSERVADO = "Lo que no has enviado se conserva"
private const val VOLVER_A_ABRIR = "Cuando termine, vuelve a abrir la app"

/**
 * Sustituye a toda la comandera con una versión incompatible (spec de la entrega 5, §5.2). No recibe nada
 * que cambie el borrador: lo que el camarero no ha enviado se queda como está.
 */
@Composable
fun PantallaActualizar(
    resultado: ResultadoVersion,
    paso: PasoActualizacion,
    ocupado: Boolean,
    alActualizar: () -> Unit,
    alReintentar: () -> Unit,
    alCancelar: () -> Unit,
) {
    val delMovil = resultado == ResultadoVersion.ACTUALIZAR_MOVIL
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (delMovil) "Hay que actualizar" else "Hay que actualizar la caja", style = MaterialTheme.typography.headlineSmall)
        if (!delMovil) Text("Esta app es más nueva que la de la caja. Avisa al encargado")
        Text(CONSERVADO)
        if (delMovil) {
            if (paso is PasoActualizacion.Nada) {
                Button(onClick = alActualizar, enabled = !ocupado, modifier = Modifier.height(56.dp)) { Text("Actualizar") }
                Text(VOLVER_A_ABRIR)
            } else {
                ProgresoActualizacion(paso, alReintentar, alCancelar, ocupado = ocupado)
            }
        }
    }
}

/** Para `HAY_NUEVA`: lo mismo que la pantalla completa, pero encima de la Sala. Con `Nada` no se ve. */
@Composable
fun DialogoActualizacion(
    paso: PasoActualizacion,
    alCerrar: () -> Unit,
    alReintentar: () -> Unit,
    alCancelar: () -> Unit,
    ocupado: Boolean = false,
) {
    if (paso is PasoActualizacion.Nada) return
    val error = paso is PasoActualizacion.Error
    AlertDialog(
        // Mientras descarga o instala no se cierra: se perdería de vista un proceso que sigue en marcha.
        onDismissRequest = { if (error) alCerrar() },
        title = { Text("Hay una versión nueva") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(CONSERVADO)
                ProgresoActualizacion(paso, alReintentar, alCancelar, conBoton = false, ocupado = ocupado)
            }
        },
        confirmButton = { if (error) Button(onClick = alReintentar, enabled = !ocupado) { Text("Reintentar") } },
        dismissButton = {
            if (error) TextButton(onClick = alCerrar) { Text("Cerrar") }
            if (paso is PasoActualizacion.Instalando) TextButton(onClick = alCancelar) { Text("Cancelar") }
        },
    )
}

/** Qué está pasando ahora: el texto de cada paso y, descargando, la barra. */
@Composable
private fun ProgresoActualizacion(paso: PasoActualizacion, alReintentar: () -> Unit, alCancelar: () -> Unit, conBoton: Boolean = true, ocupado: Boolean = false) {
    // Descargando la pantalla no se apaga; al acabar o salir se restaura lo que había.
    val vista = LocalView.current
    val descargando = paso is PasoActualizacion.Descargando
    DisposableEffect(descargando) {
        val antes = vista.keepScreenOn
        if (descargando) vista.keepScreenOn = true
        onDispose { vista.keepScreenOn = antes }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when (paso) {
            PasoActualizacion.Nada -> Unit
            PasoActualizacion.PidiendoPermiso -> Text("Activa “Permitir de esta fuente” y vuelve")
            is PasoActualizacion.Descargando -> {
                Text("Descargando…")
                LinearProgressIndicator(progress = { paso.progreso }, modifier = Modifier.fillMaxWidth())
                Text(VOLVER_A_ABRIR)
            }
            PasoActualizacion.Instalando -> {
                Text("Sigue los pasos de Android. Cuando termine, vuelve a abrir la app")
                // Si Android no responde (Inicio durante la confirmación, app en segundo plano) no hay otra salida.
                if (conBoton) TextButton(onClick = alCancelar) { Text("Cancelar") }
            }
            is PasoActualizacion.Error -> {
                Text(paso.texto, color = MaterialTheme.colorScheme.error)
                if (conBoton) Button(onClick = alReintentar, enabled = !ocupado, modifier = Modifier.height(56.dp)) { Text("Reintentar") }
            }
        }
    }
}
