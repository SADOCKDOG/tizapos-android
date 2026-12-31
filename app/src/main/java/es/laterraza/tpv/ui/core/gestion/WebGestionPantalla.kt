package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.web.LARGO_CLAVE
import es.laterraza.tpv.application.web.MotivoFalloWeb
import es.laterraza.tpv.application.web.ResumenCarta
import es.laterraza.tpv.application.web.SituacionWeb
import es.laterraza.tpv.application.web.sinSeparar
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/** Lo que va a salir, en frases cortas. */
internal fun textosResumen(r: ResumenCarta): List<String> = buildList {
    if (r.productos == 0) {
        add("Ahora mismo no se vería ningún producto. Mira en Carta qué familias se ven en la web.")
    } else {
        add(if (r.productos == 1) "Se verá 1 producto." else "Se verán ${r.productos} productos.")
    }
    add(if (r.familiasOcultas.isEmpty()) "Se ven todas las familias." else "No se ven estas familias: ${r.familiasOcultas.joinToString(", ")}.")
    when {
        r.productos == 0 -> Unit
        r.sinAlergenos == 0 -> add("Todos tienen los alérgenos revisados.")
        else -> add((if (r.sinAlergenos == 1) "1 está" else "${r.sinAlergenos} están") + " sin los alérgenos revisados: la web dirá «Consúltanos».")
    }
    if (r.recortada) add("La carta no cabe entera en la web: faltarán descripciones o productos.")
}

/** Gestión › Carta en la web: cómo va, qué sale y a dónde. */
@Composable
fun WebGestionPantalla(vm: WebGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    val actividad = LocalContext.current.actividad()
    DisposableEffect(vm) {
        vm.abrir()
        // Girar la tablet no es salir.
        onDispose { if (actividad?.isChangingConfigurations != true) vm.salir() }
    }
    if (!v.cargado) return
    var confirmandoDejar by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp).widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Situacion(v)
        if (v.situacion != SituacionWeb.APAGADA) Acciones(v, vm, alDejar = { confirmandoDejar = true })
        v.resultado?.let {
            Text(
                it.texto, style = MaterialTheme.typography.bodyLarge,
                color = if (it.bien) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            )
        }
        if (v.pruebas) {
            Parrafo(
                "Esto es el bar de ejemplo o la app de pruebas: aquí solo se puede enviar a una web de prueba en el propio equipo, " +
                    "como http://127.0.0.1:8080/carta/. Nada sale a internet.",
            )
        }
        v.resumen?.let { r ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Lo que ve el cliente", style = MaterialTheme.typography.titleMedium)
                textosResumen(r).forEach { Parrafo(it) }
            }
        }
        if (v.situacion == SituacionWeb.ENVIANDO) Destino(v, vm) else Activar(v, vm)
    }
    if (confirmandoDejar) {
        Confirmar(
            titulo = "¿Dejar de enviar la carta?",
            texto = "El cliente verá en la web la carta fija, sin lo que hay hoy: ni los agotados, ni los platos fuera de carta, ni si la " +
                "cocina está cerrada. Puedes volver a activarla cuando quieras.",
            si = "Sí, dejar de enviar", no = "Seguir enviando",
            alSi = { confirmandoDejar = false; vm.dejarDeEnviar() }, alNo = { confirmandoDejar = false },
        )
    }
    v.webSinAvisar?.let { anterior ->
        Confirmar(
            titulo = "¿Activar otra web?",
            texto = "La web anterior ($anterior) todavía no sabe que has dejado de enviar. Si activas la nueva, ya no se le podrá decir: se " +
                "quedará con la última carta que le llegó. Si tienes conexión, cancela y toca antes «Avisar ahora».",
            si = "Activar la nueva", no = "Cancelar",
            alSi = vm::activarSinAvisar, alNo = vm::descartarConfirmacion,
        )
    }
}

@Composable
private fun Parrafo(texto: String) = Text(texto, style = MaterialTheme.typography.bodyLarge)

/** Lo primero que se lee: si va bien, y si no, qué pasa y qué hacer. */
@Composable
private fun Situacion(v: VistaWeb) {
    val fallo = v.fallo?.let(::textoFalloWeb)
    val problema = v.situacion != SituacionWeb.APAGADA && (fallo != null || v.sinNoticias)
    val titulo = when (v.situacion) {
        SituacionWeb.APAGADA -> "Apagada"
        SituacionWeb.APAGANDO -> "Has dejado de enviar, pero la web todavía no lo sabe"
        SituacionWeb.ENVIANDO -> fallo?.que ?: if (v.sinNoticias) "La carta no está llegando a la web" else "Enviando"
    }
    val textos = when (v.situacion) {
        SituacionWeb.APAGADA -> listOf("La caja no envía nada a la web.")
        SituacionWeb.APAGANDO -> listOfNotNull(fallo?.let { "${it.que}. ${it.queHacer}" } ?: "Se lo está diciendo.")
        SituacionWeb.ENVIANDO -> listOfNotNull(
            fallo?.queHacer,
            "Hace más de 10 minutos que la web no recibe la carta. A los 15 minutos deja de decir qué hay hoy.".takeIf { v.sinNoticias },
            "Toca «Enviar ahora». Si no se arregla, cierra TizaPOS y vuelve a abrirlo.".takeIf { v.sinNoticias && fallo == null },
            v.ultima ?: "Todavía no ha llegado ninguna carta a la web.",
        )
    }
    Surface(
        color = if (problema) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (problema) Icon(Icons.Filled.Warning, contentDescription = null)
                Text(titulo, style = MaterialTheme.typography.titleLarge)
            }
            textos.forEach { Parrafo(it) }
        }
    }
}

@Composable
private fun Acciones(v: VistaWeb, vm: WebGestionViewModel, alDejar: () -> Unit) {
    val enviando = v.situacion == SituacionWeb.ENVIANDO
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = vm::enviarAhora, enabled = !v.ocupado) {
            Text(if (v.enviando) "Esperando a la web…" else if (enviando) "Enviar ahora" else "Avisar ahora")
        }
        if (enviando) OutlinedButton(onClick = alDejar, enabled = !v.ocupado) { Text("Dejar de enviar") }
    }
}

/** Con la carta activada: a dónde va. La clave solo se vuelve a pedir si es lo que falla. */
@Composable
private fun Destino(v: VistaWeb, vm: WebGestionViewModel) {
    Text("Web", style = MaterialTheme.typography.titleMedium)
    Parrafo(v.direccion.orEmpty())
    if (v.fallo == MotivoFalloWeb.CLAVE_MALA || v.fallo == MotivoFalloWeb.CLAVE_NO_LEIDA) {
        var clave by remember(v.guardadas) { mutableStateOf("") }
        CampoClave(clave, "Clave", v.errorClave) { clave = it }
        Button(onClick = { vm.cambiarClave(clave) }, enabled = !v.ocupado) { Text("Guardar la clave") }
    }
    Parrafo("Para cambiar de web, primero deja de enviar.")
}

@Composable
private fun Activar(v: VistaWeb, vm: WebGestionViewModel) {
    var direccion by rememberSaveable { mutableStateOf(v.direccion.orEmpty()) }
    // Sin `rememberSaveable`: la clave no se guarda en ningún otro sitio.
    var clave by remember(v.guardadas) { mutableStateOf("") }
    Text("Activar la carta en la web", style = MaterialTheme.typography.titleMedium)
    Parrafo("La dirección y la clave las da quien instaló la web. La clave se guarda cifrada en esta tablet y no se vuelve a enseñar.")
    OutlinedTextField(
        value = direccion,
        onValueChange = { direccion = it },
        label = { Text("Dirección de la carta") },
        singleLine = true,
        isError = v.errorDireccion != null,
        supportingText = v.errorDireccion?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    CampoClave(clave, if (v.hayClave) "Clave (en blanco, la guardada)" else "Clave", v.errorClave) { clave = it }
    Button(onClick = { vm.activar(direccion, clave) }, enabled = !v.ocupado) { Text("Activar") }
}

/** Como no se ve lo escrito, dice cuánto lleva: son 7 grupos de 4. */
@Composable
private fun CampoClave(clave: String, etiqueta: String, error: String?, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        value = clave,
        onValueChange = alCambiar,
        label = { Text(etiqueta) },
        singleLine = true,
        isError = error != null,
        supportingText = { Text(listOfNotNull(error, "${sinSeparar(clave).length} de $LARGO_CLAVE letras y números").joinToString(" · ")) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        // Compose deja aquí lo tecleado sin los puntos: que tampoco se lea en un volcado de la pantalla.
        modifier = Modifier.fillMaxWidth().semantics { inputText = AnnotatedString("•".repeat(clave.length)) },
    )
}

@Composable
private fun Confirmar(titulo: String, texto: String, si: String, no: String, alSi: () -> Unit, alNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = alNo,
        title = { Text(titulo) },
        text = { Text(texto) },
        confirmButton = { TextButton(onClick = alSi) { Text(si) } },
        dismissButton = { TextButton(onClick = alNo) { Text(no) } },
        modifier = Modifier.dialogoDeTablet(),
    )
}
