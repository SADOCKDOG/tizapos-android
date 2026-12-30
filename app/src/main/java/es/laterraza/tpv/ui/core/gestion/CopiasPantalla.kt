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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.copias.ErrorImportar
import es.laterraza.tpv.domain.copias.CampoNumeracion
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/**
 * Gestión › Copias: la contraseña de las copias, la exportación a la carpeta que elija el encargado y la «Última
 * copia». Con [exportarAlAbrir] (el aviso tras cerrar la caja) y la contraseña ya fijada, abre el «Guardar como» al
 * llegar, una sola vez: [alLanzarExportacion] avisa de que la petición ya se gastó, para que un giro o volver a esta
 * pestaña no la repitan. Sin contraseña solo enseña el formulario. Las contraseñas escritas no se guardan en el
 * estado de la pantalla: un giro las borra. «Importar copia» (solo en una caja sin ventas) lleva del selector de
 * fichero a la contraseña, el resumen con los últimos números y la confirmación; salir de la pestaña con una copia
 * leída la descarta.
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
    // La copia a importar: «Abrir documento» con cualquier tipo, porque Android no conoce `.ltcopia`.
    val elegirCopia = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.elegirCopia(uri.toString())
    }
    // Salir de la pestaña (o de Gestión) con una copia leída la descarta; girar la tablet no es salir.
    val actividad = LocalContext.current.actividad()
    DisposableEffect(Unit) { onDispose { if (actividad?.isChangingConfigurations != true) vm.cancelarImportacion() } }
    // Un segundo toque con el selector ya abierto no abre otro; el nombre propuesto se recuerda al lanzarlo.
    val lanzarSelector: () -> Unit = { vm.abrirSelector()?.let { elegirDestino.launch(it) } }
    // Se decide con la consulta hecha: antes no se sabe si hay contraseña.
    LaunchedEffect(v.cargado) {
        if (v.cargado && exportarAlAbrir && !v.demo) {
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
        if (v.demo) {
            Text(TEXTO_COPIAS_EN_DEMO, style = MaterialTheme.typography.bodyLarge)
            return@Column
        }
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
        Button(onClick = { elegirCopia.launch(arrayOf("*/*")) }, enabled = v.puedeImportar && v.importacion == null) {
            Text("Importar copia")
        }
        if (v.cargado && !v.puedeImportar) Text(TEXTO_CAJA_CON_VENTAS, style = MaterialTheme.typography.bodyMedium)
        v.aviso?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                color = if (v.avisoEsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    v.importacion?.let { DialogoImportar(it, vm) }
}

internal const val TEXTO_COPIAS_EN_DEMO = "En la demostración no se hacen ni se importan copias. Para empezar de verdad, borra antes la demostración."
private val TEXTO_CAJA_CON_VENTAS = ErrorImportar.CajaConVentas().message.orEmpty()
private val TEXTO_NUMERO_MENOR = ErrorImportar.NumerosMenores(emptySet()).message.orEmpty()

/**
 * Los pasos de la importación en un diálogo: la contraseña, el resumen con los números y la confirmación. Los botones
 * van siempre en el pie del diálogo, a la vista aunque el resumen haga scroll. Lo escrito vive aquí: la contraseña solo
 * en memoria (un giro la borra, nunca va al estado) y los números se guardan con el estado de la pantalla.
 */
@Composable
internal fun DialogoImportar(importacion: VistaImportacion, vm: CopiasViewModel) {
    var contrasena by remember { mutableStateOf("") }
    val copia = importacion.copia
    var ticket by rememberSaveable(copia) { mutableStateOf(copia.ultimoTicket.toString()) }
    var z by rememberSaveable(copia) { mutableStateOf(copia.ultimoZ.toString()) }
    var justificante by rememberSaveable(copia) { mutableStateOf(copia.ultimoJustificante.toString()) }
    var confirmando by rememberSaveable { mutableStateOf(false) }
    val numeros = numerosEscritos(copia, ticket, z, justificante)
    val leyendo = importacion.paso == PasoImportar.LEYENDO
    val enResumen = importacion.paso == PasoImportar.RESUMEN

    AlertDialog(
        onDismissRequest = vm::cancelarImportacion,
        modifier = Modifier.dialogoDeTablet(),
        properties = DialogProperties(dismissOnClickOutside = false),
        title = {
            Text(
                when (importacion.paso) {
                    PasoImportar.CONTRASENA, PasoImportar.LEYENDO -> "Abrir copia"
                    PasoImportar.RESUMEN -> "Copia leída"
                    PasoImportar.IMPORTANDO -> "Importando…"
                },
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    importacion.paso == PasoImportar.IMPORTANDO -> Text("La app se reiniciará para terminar.")
                    !enResumen -> CampoContrasena("Contraseña de la copia", contrasena, importacion.error) { contrasena = it }
                    confirmando -> Text(
                        "Se sustituye todo lo de esta tablet por la copia. No se puede deshacer.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    else -> {
                        importacion.resumen.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                        Text(
                            "Comprueba los últimos números emitidos, aunque el papel no haya salido. Los valores precargados corresponden a la copia. Si no puedes confirmar si hubo números posteriores, no los adivines: consulta antes de importar.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        CampoNumero("Último ticket emitido", ticket, CampoNumeracion.TICKET in numeros.malos, CampoNumeracion.TICKET in numeros.menores) { ticket = it }
                        CampoNumero("Último Z emitido", z, CampoNumeracion.Z in numeros.malos, CampoNumeracion.Z in numeros.menores) { z = it }
                        CampoNumero("Último justificante emitido", justificante, CampoNumeracion.JUSTIFICANTE in numeros.malos, CampoNumeracion.JUSTIFICANTE in numeros.menores) { justificante = it }
                        importacion.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        },
        confirmButton = {
            when {
                importacion.paso == PasoImportar.IMPORTANDO -> Unit
                !enResumen -> Button(onClick = { vm.leerCopia(contrasena) }, enabled = contrasena.isNotEmpty() && !leyendo) {
                    Text(if (leyendo) "Leyendo…" else "Continuar")
                }
                confirmando -> Button(onClick = { vm.importar(ticket, z, justificante) }) { Text("Importar") }
                else -> Button(onClick = { confirmando = true }, enabled = numeros.escrita != null && numeros.menores.isEmpty()) {
                    Text("Importar")
                }
            }
        },
        dismissButton = {
            if (importacion.paso != PasoImportar.IMPORTANDO) TextButton(onClick = vm::cancelarImportacion) { Text("Cancelar") }
        },
    )
}
/** Un número emitido: solo números. [malo] no es un entero válido; [menor] baja del de la copia. */
@Composable
private fun CampoNumero(etiqueta: String, valor: String, malo: Boolean, menor: Boolean, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        label = { Text(etiqueta) },
        singleLine = true,
        isError = malo || menor,
        supportingText = if (menor) ({ Text(TEXTO_NUMERO_MENOR) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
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
