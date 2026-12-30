package es.laterraza.tpv.ui.core.inicio

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.inicio.PIN_DEMO
import es.laterraza.tpv.domain.LEMA
import es.laterraza.tpv.domain.MARCA
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet
import es.laterraza.tpv.ui.core.gestion.CopiasViewModel
import es.laterraza.tpv.ui.core.gestion.DialogoImportar

/**
 * Cómo empezar una caja sin estrenar. Restaurar usa el mismo diálogo que Gestión › Copias. [alEmpezar] lleva a crear el
 * PIN del encargado y [alCargarEjemplo], a «¿Quién eres?» con la gente del ejemplo.
 */
@Composable
fun InicioPantalla(vm: InicioViewModel, copias: CopiasViewModel, alEmpezar: () -> Unit, alCargarEjemplo: () -> Unit) {
    val v by vm.estado.collectAsStateWithLifecycle()
    val c by copias.estado.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { copias.abrirEnInicio() }
    val elegirCopia = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) copias.elegirCopia(uri.toString())
    }
    BackHandler {}
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 640.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(MARCA, style = MaterialTheme.typography.headlineLarge)
            Text(LEMA, style = MaterialTheme.typography.bodyLarge)
            Text("¿Cómo quieres empezar?", style = MaterialTheme.typography.headlineSmall)
            Opcion(
                "Empezar de cero", "Para un bar nuevo. Creas el PIN del encargado y rellenas los datos del bar.",
                activa = !v.cargandoEjemplo,
            ) {
                vm.empezarDeCero()
                alEmpezar()
            }
            Opcion(
                "Restaurar una copia", "Si ya usabas $MARCA en otra tablet. Necesitas el fichero de la copia y su contraseña.",
                activa = !v.cargandoEjemplo && c.puedeImportar && c.importacion == null,
            ) { elegirCopia.launch(arrayOf("*/*")) }
            Opcion(
                if (v.cargandoEjemplo) "Cargando el ejemplo…" else "Probar con un bar de ejemplo",
                "Carta, mesas e inventario inventados para practicar. Nada es de verdad, y luego se borra para empezar en serio.",
                activa = !v.cargandoEjemplo,
            ) { vm.probarEjemplo(alCargarEjemplo) }
            (v.error ?: c.aviso)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge) }
        }
    }
    c.importacion?.let { DialogoImportar(it, copias) }
}

@Composable
private fun Opcion(titulo: String, explicacion: String, activa: Boolean, alPulsar: () -> Unit) {
    OutlinedCard(onClick = alPulsar, enabled = activa, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(explicacion, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

internal const val TEXTO_BANDA_DEMO = "DEMOSTRACIÓN · nada de esto es real"
internal const val TEXTO_PIN_DEMO = " · PIN del encargado: $PIN_DEMO"

private val AMBAR = Color(0xFFFFC107)

/** Fija al pie de todas las pantallas de la tablet en el bar de ejemplo. Solo el encargado puede borrarlo. */
@Composable
fun BandaDemo(vm: InicioViewModel, esEncargado: Boolean) {
    val v by vm.demo.collectAsStateWithLifecycle()
    val pin by vm.pinDelEjemplo.collectAsStateWithLifecycle()
    // Al entrar y al salir alguien: el encargado pudo cambiarlo en Permisos.
    LaunchedEffect(esEncargado) { vm.mirarPin() }
    var confirmando by rememberSaveable { mutableStateOf(false) }
    Surface(color = AMBAR, contentColor = Color.Black) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (pin) TEXTO_BANDA_DEMO + TEXTO_PIN_DEMO else TEXTO_BANDA_DEMO, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (esEncargado) {
                TextButton(onClick = { confirmando = true }, enabled = !v.borrando) {
                    Text(if (v.borrando) "Borrando…" else "Borrar la demostración", color = Color.Black)
                }
            }
        }
    }
    if (confirmando && esEncargado) {
        AlertDialog(
            onDismissRequest = { confirmando = false },
            modifier = Modifier.dialogoDeTablet(),
            title = { Text("¿Borrar la demostración?") },
            text = { Text("Se borrará todo lo de esta demostración y la app volverá a preguntar cómo empezar. No se puede deshacer.") },
            confirmButton = {
                Button(onClick = {
                    confirmando = false
                    vm.borrarDemo()
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { confirmando = false }) { Text("Cancelar") } },
        )
    }
    v.error?.let {
        AlertDialog(
            onDismissRequest = vm::olvidarErrorDemo,
            modifier = Modifier.dialogoDeTablet(),
            text = { Text(it) },
            confirmButton = { TextButton(onClick = vm::olvidarErrorDemo) { Text("Entendido") } },
        )
    }
}
