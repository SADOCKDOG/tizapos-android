package es.laterraza.tpv.ui.core.caja

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.application.caja.EstadoCaja
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.TipoMovimiento
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.cobro.leerImporte
import es.laterraza.tpv.ui.core.cuenta.CampoPinEncargado
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val LIMITE_NOTA = 80
private val HORA = DateTimeFormatter.ofPattern("HH:mm")
private val DIA_MES = DateTimeFormatter.ofPattern("dd/MM")

/** «Caja cerrada» o «Abierta desde las 09:12 · Jornada del 05/11». */
fun textoEstadoCaja(turno: Turno?, zona: ZoneId = RelojDelSistema.ZONA_BAR): String =
    if (turno == null) {
        "Caja cerrada"
    } else {
        val hora = HORA.format(Instant.ofEpochMilli(turno.abiertoTs).atZone(zona))
        "Abierta desde las $hora · Jornada del ${DIA_MES.format(turno.jornada)}"
    }

/** Solo cifras, coma y punto, como el campo de entregado del cobro. */
private fun soloImporte(texto: String) = texto.filter { it.isDigit() || it == ',' || it == '.' }.take(10)

/**
 * El botón **Caja** de la Sala: el estado y lo que se puede hacer. Con la caja de otra jornada solo se
 * puede cerrarla, con el aviso de la spec §6.
 */
@Composable
fun DialogoCaja(
    estado: EstadoCaja,
    alAbrirCaja: () -> Unit,
    alMovimiento: () -> Unit,
    alInformeX: () -> Unit,
    alCerrarCaja: () -> Unit,
    alCerrar: () -> Unit,
) {
    val turno = estado.turno
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Caja") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(textoEstadoCaja(turno), style = MaterialTheme.typography.titleMedium)
                if (turno != null && estado.deOtraJornada) {
                    Text(
                        ErrorCaja.CajaDeOtraJornada(turno.jornada).message.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                when {
                    turno == null -> Button(onClick = alAbrirCaja, modifier = Modifier.fillMaxWidth()) { Text("Abrir caja") }
                    estado.deOtraJornada ->
                        OutlinedButton(onClick = alCerrarCaja, modifier = Modifier.fillMaxWidth()) { Text("Cerrar caja") }
                    else -> {
                        OutlinedButton(onClick = alMovimiento, modifier = Modifier.fillMaxWidth()) { Text("Movimiento de caja") }
                        OutlinedButton(onClick = alInformeX, modifier = Modifier.fillMaxWidth()) { Text("Informe X") }
                        OutlinedButton(onClick = alCerrarCaja, modifier = Modifier.fillMaxWidth()) { Text("Cerrar caja") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}

/**
 * Abrir la caja. Con [fondoFijo], se comprueba: **Es correcto** o **No coincide** (lo que hay y un motivo
 * obligatorio). Sin fondo fijo, solo se escribe lo que hay.
 */
@Composable
fun DialogoAbrirCaja(
    fondoFijo: Cents?,
    ocupado: Boolean,
    alAbrir: (contado: Cents, motivo: String?) -> Unit,
    alCancelar: () -> Unit,
) {
    var noCoincide by rememberSaveable { mutableStateOf(false) }
    var texto by rememberSaveable { mutableStateOf("") }
    var motivo by rememberSaveable { mutableStateOf("") }
    if (fondoFijo != null && !noCoincide) {
        AlertDialog(
            onDismissRequest = alCancelar,
            title = { Text("Abrir caja") },
            text = { Text("Comprueba que hay ${fondoFijo.format()} de cambio", style = MaterialTheme.typography.titleMedium) },
            confirmButton = {
                Button(onClick = { alAbrir(fondoFijo, null) }, enabled = !ocupado) { Text("Es correcto") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { noCoincide = true }) { Text("No coincide") }
                    TextButton(onClick = alCancelar) { Text("Cancelar") }
                }
            },
        )
        return
    }
    val contado = leerImporte(texto)
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Abrir caja") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (fondoFijo != null) {
                        "Escribe lo que hay en la caja y por qué no coincide con ${fondoFijo.format()}."
                    } else {
                        "Escribe lo que hay en la caja."
                    },
                )
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = soloImporte(it) },
                    label = { Text("Importe en caja (€)") },
                    singleLine = true,
                    isError = texto.isNotEmpty() && contado == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (fondoFijo != null) {
                    OutlinedTextField(
                        value = motivo,
                        onValueChange = { motivo = it.take(LIMITE_NOTA) },
                        label = { Text("Motivo") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            val completo = contado != null && (fondoFijo == null || contado == fondoFijo || motivo.isNotBlank())
            TextButton(
                onClick = { alAbrir(contado!!, motivo.takeIf { fondoFijo != null }) },
                enabled = !ocupado && completo,
            ) { Text("Abrir") }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

/**
 * **Movimiento de caja**: entrada o salida, importe, motivo de la lista y nota con «Otro».
 * Una salida pide el PIN del encargado.
 */
@Composable
fun DialogoMovimiento(
    errorPin: String?,
    ocupado: Boolean,
    alRegistrar: (motivo: MotivoMovimiento, importe: Cents, nota: String?, pin: String?) -> Unit,
    alCancelar: () -> Unit,
) {
    var tipo by rememberSaveable { mutableStateOf(TipoMovimiento.ENTRADA) }
    var elegido by rememberSaveable { mutableStateOf<MotivoMovimiento?>(null) }
    var texto by rememberSaveable { mutableStateOf("") }
    var nota by rememberSaveable { mutableStateOf("") }
    // El PIN no se guarda en el estado de la actividad.
    var pin by remember { mutableStateOf("") }
    LaunchedEffect(errorPin) { if (errorPin != null) pin = "" }
    val motivo = elegido?.takeIf { it.tipo == tipo }
    val importe = leerImporte(texto)?.takeIf { it.isPositive() }
    val pidePin = tipo == TipoMovimiento.SALIDA
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Movimiento de caja") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in TipoMovimiento.entries) {
                        val etiqueta = if (t == TipoMovimiento.ENTRADA) "Entrada" else "Salida"
                        if (t == tipo) {
                            Button(onClick = { tipo = t }, modifier = Modifier.weight(1f)) { Text(etiqueta) }
                        } else {
                            OutlinedButton(onClick = { tipo = t }, modifier = Modifier.weight(1f)) { Text(etiqueta) }
                        }
                    }
                }
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = soloImporte(it) },
                    label = { Text("Importe (€)") },
                    singleLine = true,
                    isError = texto.isNotEmpty() && importe == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                for (m in MotivoMovimiento.entries.filter { it.tipo == tipo }) {
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = motivo == m, role = Role.RadioButton, onClick = { elegido = m }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = motivo == m, onClick = null)
                        Text(m.texto, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                if (motivo?.pideNota == true) {
                    OutlinedTextField(
                        value = nota,
                        onValueChange = { nota = it.take(LIMITE_NOTA) },
                        label = { Text("Nota") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (pidePin) CampoPinEncargado(pin, errorPin) { pin = it }
            }
        },
        confirmButton = {
            val completo = motivo != null && importe != null &&
                (!motivo.pideNota || nota.isNotBlank()) && (!pidePin || pin.length >= ReglasPin.MINIMO)
            TextButton(
                onClick = { alRegistrar(motivo!!, importe!!, nota.takeIf { motivo.pideNota }, pin.takeIf { pidePin }) },
                enabled = !ocupado && completo,
            ) { Text("Apuntar") }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

/** **Informe X**: pide el PIN del encargado; si falla, el diálogo sigue abierto con el error. */
@Composable
fun DialogoInformeX(errorPin: String?, ocupado: Boolean, alPedir: (String) -> Unit, alCancelar: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    LaunchedEffect(errorPin) { if (errorPin != null) pin = "" }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Informe X") },
        text = { CampoPinEncargado(pin, errorPin) { pin = it } },
        confirmButton = {
            TextButton(onClick = { alPedir(pin) }, enabled = !ocupado && pin.length >= ReglasPin.MINIMO) { Text("Imprimir") }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

/**
 * Abrir el cajón sin venta pide el PIN del encargado y un motivo escrito (la spec §4.2 no da lista para
 * el cajón). Con la caja cerrada ofrece abrirla antes. Si el PIN falla, el diálogo sigue abierto.
 */
@Composable
fun DialogoAbrirCajon(
    cajaCerrada: Boolean,
    errorPin: String?,
    abriendo: Boolean,
    alAbrirCaja: () -> Unit,
    alAbrir: (pin: String, motivo: String) -> Unit,
    alCancelar: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var motivo by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(errorPin) { if (errorPin != null) pin = "" }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Abrir cajón") },
        text = {
            if (cajaCerrada) {
                Text("La caja está cerrada: ábrela para abrir el cajón")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = motivo,
                        onValueChange = { motivo = it.take(LIMITE_NOTA) },
                        label = { Text("Motivo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    CampoPinEncargado(pin, errorPin) { pin = it }
                }
            }
        },
        confirmButton = {
            if (cajaCerrada) {
                Button(onClick = alAbrirCaja) { Text("Abrir caja") }
            } else {
                TextButton(
                    onClick = { alAbrir(pin, motivo.trim()) },
                    enabled = !abriendo && pin.length >= ReglasPin.MINIMO && motivo.isNotBlank(),
                ) { Text("Abrir") }
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

/** Punto de entrada del cierre de caja: la tarea 6 lo sustituye por el recuento y el resultado. No cierra nada. */
@Composable
fun DialogoCierrePendiente(alCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Cerrar caja") },
        text = { Text("El cierre de caja todavía no está disponible en esta versión.") },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Entendido") } },
    )
}
