package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.tarjeta.AptitudMovil
import es.laterraza.tpv.application.tarjeta.ConfigDatafono
import es.laterraza.tpv.application.tarjeta.FormaTarjeta
import es.laterraza.tpv.application.tarjeta.GuardarConfigDatafono

/** La huella en grupos de cuatro, para compararla a ojo. */
internal fun huellaLegible(h: String): String = h.uppercase().chunked(4).chunked(8).joinToString("\n") { it.joinToString(" ") }

/** Gestión › Tarjeta: con qué se cobra y el asistente para cada forma. */
@Composable
fun TarjetaGestionPantalla(vm: TarjetaGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    val actividad = LocalContext.current.actividad()
    DisposableEffect(vm) {
        vm.abrir()
        // Girar la tablet no es salir: el asistente sigue en su paso.
        onDispose { if (actividad?.isChangingConfigurations != true) vm.salir() }
    }
    if (!v.cargado) return
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp).widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (v.paso) {
            PasoTarjeta.ELEGIR -> Elegir(v, vm)
            PasoTarjeta.APARTE -> Aparte(v, vm)
            PasoTarjeta.DIRECCION -> Direccion(v, vm)
            PasoTarjeta.CERTIFICADO -> Certificado(v, vm)
            PasoTarjeta.CLAVE -> Clave(v, vm)
            PasoTarjeta.PRUEBA -> Prueba(v, vm)
            PasoTarjeta.MOVIL -> v.movil?.let { Movil(it) }
        }
        v.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge) }
        v.resultado?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        if (v.paso != PasoTarjeta.ELEGIR) TextButton(onClick = vm::atras, enabled = !v.ocupado) { Text("Atrás") }
    }
}

@Composable
private fun Titulo(texto: String) = Text(texto, style = MaterialTheme.typography.titleLarge)

@Composable
private fun Parrafo(texto: String) = Text(texto, style = MaterialTheme.typography.bodyLarge)

private fun textoActual(c: ConfigDatafono): String =
    listOfNotNull(c.forma.texto, c.modelo, c.direccion).joinToString(" · ")

@Composable
private fun Elegir(v: VistaTarjeta, vm: TarjetaGestionViewModel) {
    Titulo("Cobro con tarjeta")
    Parrafo("Ahora: ${textoActual(v.actual)}")
    if (v.actual.forma != FormaTarjeta.APARTE) {
        OutlinedButton(onClick = vm::probarActual, enabled = !v.ocupado) { Text(if (v.ocupado) "Preguntando…" else "Probar la conexión") }
    }
    if (v.cobroPendiente) {
        Text(
            GuardarConfigDatafono.COBRO_PENDIENTE + ".",
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge,
        )
    }
    Forma("Datáfono o móvil aparte", "Se cobra en el datáfono o en la app del banco y se anota aquí con «Tarjeta (manual)».", v, vm::elegirAparte)
    Forma("Datáfono conectado (Comercia)", "TizaPOS manda el importe al datáfono por la Wi-Fi y cierra la cuenta cuando el banco aprueba.", v, vm::elegirConectado)
    Forma("Cobrar en el móvil con TizaPOS", "Acercando la tarjeta al móvil del camarero. Pendiente de Comercia: aún no cobra.", v, vm::elegirMovil)
}

@Composable
private fun Forma(titulo: String, texto: String, v: VistaTarjeta, alElegir: () -> Unit) {
    OutlinedCard(onClick = alElegir, enabled = !v.ocupado, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium)
            Text(texto, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Aparte(v: VistaTarjeta, vm: TarjetaGestionViewModel) {
    var movil by rememberSaveable { mutableStateOf(false) }
    Titulo("Datáfono o móvil aparte")
    Parrafo("¿Con qué se cobra?")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !movil, onClick = { movil = false }, label = { Text("Datáfono del banco") })
        FilterChip(selected = movil, onClick = { movil = true }, label = { Text("Móvil con la app del banco") })
    }
    Parrafo(
        if (movil) "1. Abre la app de cobro del banco y escribe el importe de la cuenta." else "1. Escribe en el datáfono el importe de la cuenta.",
    )
    Parrafo("2. El cliente acerca la tarjeta. Espera a que ponga que está aprobado.")
    Parrafo("3. En TizaPOS, en el cobro de la cuenta, toca «Tarjeta (manual)».")
    Parrafo("4. Escribe el número de operación del recibo: sirve para encontrar el cobro si hay una reclamación.")
    if (v.actual.forma == FormaTarjeta.APARTE) {
        Parrafo("Es como está puesto ahora: no hay que hacer nada más.")
    } else {
        Parrafo("Al usar esta forma se olvida el datáfono conectado y su clave.")
        Button(onClick = vm::usarAparte, enabled = !v.ocupado) { Text("Usar esta forma") }
    }
}

@Composable
private fun Direccion(v: VistaTarjeta, vm: TarjetaGestionViewModel) {
    var direccion by rememberSaveable { mutableStateOf(v.nueva.direccion ?: v.actual.direccion.orEmpty()) }
    Titulo("1 de 4 · La dirección del datáfono")
    Parrafo("El datáfono tiene que estar encendido y en la misma Wi-Fi que esta tablet. Su dirección está en sus ajustes de red.")
    Parrafo("Ten a mano la clave de Comercia: la pedirá en el paso 3.")
    OutlinedTextField(
        value = direccion,
        onValueChange = { direccion = it },
        label = { Text("Dirección, como 192.168.1.60") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = { vm.buscar(direccion) }, enabled = !v.ocupado) { Text(if (v.ocupado) "Buscando…" else "Buscar el datáfono") }
    if (v.pruebas) {
        Parrafo("¿No tienes el datáfono? Prueba con uno simulado: hace todo el camino, sin dinero.")
        OutlinedButton(onClick = vm::usarSimulado, enabled = !v.ocupado) { Text("Usar el datáfono simulado") }
    }
}

@Composable
private fun Certificado(v: VistaTarjeta, vm: TarjetaGestionViewModel) {
    Titulo("2 de 4 · ¿Es tu datáfono?")
    Parrafo("En ${v.nueva.direccion} contesta un aparato con este certificado:")
    SelectionContainer { Text(huellaLegible(v.nueva.huella.orEmpty()), style = MaterialTheme.typography.titleMedium) }
    Parrafo(
        "Compáralo con el del datáfono, si lo enseña, o con el que te dé Comercia. Si no lo tienes, comprueba que la dirección " +
            "es la que pone en su pantalla. Desde ahora TizaPOS solo cobrará con el aparato que tenga este certificado.",
    )
    Button(onClick = vm::confirmarCertificado, enabled = !v.ocupado) { Text("Sí, es el mío") }
}

@Composable
private fun Clave(v: VistaTarjeta, vm: TarjetaGestionViewModel) {
    // Sin `rememberSaveable`: la clave no se guarda en ningún otro sitio.
    var clave by remember { mutableStateOf("") }
    Titulo("3 de 4 · La clave de Comercia")
    Parrafo("La da Comercia al activar el cobro por red (la llaman «API key»). Se guarda cifrada en esta tablet y no se vuelve a enseñar.")
    OutlinedTextField(
        value = clave,
        onValueChange = { clave = it },
        label = { Text(if (v.hayClave) "Clave (en blanco, la guardada)" else "Clave") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth().taparLoEscrito(clave),
    )
    Button(onClick = { vm.probarClave(clave) }, enabled = !v.ocupado) { Text(if (v.ocupado) "Conectando…" else "Conectar") }
}

@Composable
private fun Prueba(v: VistaTarjeta, vm: TarjetaGestionViewModel) {
    Titulo("4 de 4 · Probar y activar")
    Parrafo("Conectado: ${v.nueva.modelo ?: "el datáfono no dice su modelo"} · versión ${v.version.orEmpty()}")
    Parrafo("El cobro de prueba es de 1,00 € en las pantallas de prueba del datáfono: no cobra dinero ni crea ninguna venta.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = vm::cobroDePrueba, enabled = !v.ocupado) {
            Text(if (v.probando) "Mira el datáfono…" else "Hacer cobro de prueba")
        }
        if (v.probando) TextButton(onClick = vm::cancelarPrueba) { Text("Cancelar la prueba") }
    }
    if (v.nueva.forma == FormaTarjeta.COMERCIA && !v.pruebas) {
        Parrafo("Al activarlo, «Tarjeta» cobrará dinero de verdad. Haz pequeño el primer cobro y compruébalo en el recibo del datáfono.")
    }
    if (v.pruebas) Parrafo("Aquí los cobros con tarjeta son de prueba: no mueven dinero.")
    Button(onClick = vm::activar, enabled = !v.ocupado) { Text("Activar") }
}

@Composable
private fun Movil(a: AptitudMovil) {
    Titulo("Cobrar en el móvil con TizaPOS")
    Parrafo("Pendiente de Comercia: esta pantalla prepara los datos, no activa ningún cobro.")
    Text("Este aparato", style = MaterialTheme.typography.titleMedium)
    Requisito(a.nfc, "Lector sin contacto (NFC)")
    Requisito(a.androidVale, "Android 9 o posterior (tiene ${a.android})")
    Requisito(a.bits64, "Procesador de 64 bits")
    Parrafo("Quien cobra es el móvil del camarero: tiene que cumplir lo mismo. El NFC se mira en los ajustes del móvil.")
    Text("Lo que pide Comercia para dar de alta la app", style = MaterialTheme.typography.titleMedium)
    Parrafo("La huella de la firma de TizaPOS (SHA-256), igual en todos los móviles:")
    SelectionContainer { Text(a.huellaFirma, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun Requisito(cumple: Boolean, texto: String) = Parrafo((if (cumple) "✓ " else "✗ No: ") + texto)
