package es.laterraza.tpv.ui.core.gestion

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Gestión › Copias: la contraseña de las copias, la exportación a la carpeta que elija el encargado y la «Última
 * copia». Con [exportarAlAbrir] (el aviso tras cerrar la caja) y la contraseña ya fijada, abre el «Guardar como» al
 * llegar, una sola vez: [alLanzarExportacion] avisa de que la petición ya se gastó, para que un giro o volver a esta
 * pestaña no la repitan. Sin contraseña solo enseña el formulario. Las contraseñas escritas no se guardan en el
 * estado de la pantalla: un giro las borra.
 */
@Composable
fun CopiasPantalla(vm: CopiasViewModel, exportarAlAbrir: Boolean, alLanzarExportacion: () -> Unit = {}) {
    val v by vm.estado.collectAsStateWithLifecycle()
    // La consulta se hace al abrir la pestaña, no al arrancar la app.
    LaunchedEffect(Unit) { vm.abrir() }

    val elegirDestino = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        // Cancelar el «Guardar como» no enseña ni apunta nada.
        if (uri != null) vm.exportar(uri.toString()) else vm.selectorCerrado()
    }
    // Un segundo toque con el selector ya abierto no abre otro; el nombre propuesto se recuerda al lanzarlo.
    val lanzarSelector: () -> Unit = { vm.abrirSelector()?.let { elegirDestino.launch(it) } }
    // Se decide con la consulta hecha: antes no se sabe si hay contraseña.
    LaunchedEffect(v.cargado) {
        if (v.cargado && exportarAlAbrir) {
            alLanzarExportacion()
            if (v.hayContrasena) lanzarSelector()
        }
    }

    var una by remember { mutableStateOf("") }
    var otra by remember { mutableStateOf("") }
    // Guardada la contraseña, los campos se vacían.
    LaunchedEffect(v.guardadas) {
        una = ""
        otra = ""
    }

    Column(
        Modifier.padding(16.dp).verticalScroll(rememberScrollState()).widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Copias de seguridad", style = MaterialTheme.typography.titleMedium)
        if (!v.cargado) return@Column
        Text(v.ultima ?: TEXTO_SIN_COPIAS, style = MaterialTheme.typography.bodyLarge)
        if (!v.hayContrasena) {
            Text("Fija la contraseña de las copias para poder exportar.", style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            "Apúntala fuera de la tablet: si la tablet se rompe, sin ella la copia no sirve.",
            style = MaterialTheme.typography.bodyMedium,
        )
        CampoContrasena("Contraseña de las copias", una, v.errorUna) { una = it }
        CampoContrasena("Repítela", otra, v.errorOtra) { otra = it }
        Button(onClick = { vm.guardarContrasena(una, otra) }) {
            Text(if (v.hayContrasena) "Cambiar contraseña" else "Guardar contraseña")
        }
        Button(onClick = lanzarSelector, enabled = v.hayContrasena && !v.exportando) {
            Text(if (v.exportando) "Exportando…" else "Exportar copia")
        }
        v.aviso?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                color = if (v.avisoEsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun CampoContrasena(etiqueta: String, valor: String, error: String?, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        label = { Text(etiqueta) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}
