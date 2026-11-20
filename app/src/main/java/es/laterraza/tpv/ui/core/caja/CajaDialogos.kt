package es.laterraza.tpv.ui.core.caja

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import es.laterraza.tpv.domain.caja.MotivoCajon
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
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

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
 * puede cerrarla, con el aviso de la spec §6. [ofreceInformeX] y [ofreceCerrar] falsos (un camarero) quitan
 * esos botones: lo que no puede hacer no se le ofrece.
 */
@Composable
fun DialogoCaja(
    estado: EstadoCaja,
    alAbrirCaja: () -> Unit,
    alMovimiento: () -> Unit,
    alInformeX: () -> Unit,
    alCerrarCaja: () -> Unit,
    alCerrar: () -> Unit,
    ofreceInformeX: Boolean = true,
    ofreceCerrar: Boolean = true,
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
                    estado.deOtraJornada -> if (ofreceCerrar) {
                        OutlinedButton(onClick = alCerrarCaja, modifier = Modifier.fillMaxWidth()) { Text("Cerrar caja") }
                    }
                    else -> {
                        OutlinedButton(onClick = alMovimiento, modifier = Modifier.fillMaxWidth()) { Text("Movimiento de caja") }
                        if (ofreceInformeX) {
                            OutlinedButton(onClick = alInformeX, modifier = Modifier.fillMaxWidth()) { Text("Informe X") }
                        }
                        if (ofreceCerrar) {
                            OutlinedButton(onClick = alCerrarCaja, modifier = Modifier.fillMaxWidth()) { Text("Cerrar caja") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
        modifier = Modifier.dialogoDeTablet(),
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
            modifier = Modifier.dialogoDeTablet(),
        )
        return
    }
    val contado = leerImporte(texto)
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Abrir caja") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * **Movimiento de caja**: entrada o salida, importe, motivo de la lista y nota con «Otro».
 * Una salida pide el PIN del encargado si [pinEnSalida] (un camarero); el encargado no lo escribe.
 */
@Composable
fun DialogoMovimiento(
    errorPin: String?,
    ocupado: Boolean,
    alRegistrar: (motivo: MotivoMovimiento, importe: Cents, nota: String?, pin: String?) -> Unit,
    alCancelar: () -> Unit,
    pinEnSalida: Boolean = true,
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
    val pidePin = tipo == TipoMovimiento.SALIDA && pinEnSalida
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Movimiento de caja") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * **Informe X**: con [pidePin], el PIN del encargado (si falla, el diálogo sigue abierto con el error); el
 * encargado identificado solo confirma y se entrega `null`.
 */
@Composable
fun DialogoInformeX(errorPin: String?, ocupado: Boolean, alPedir: (String?) -> Unit, alCancelar: () -> Unit, pidePin: Boolean = true) {
    var pin by remember { mutableStateOf("") }
    LaunchedEffect(errorPin) { if (errorPin != null) pin = "" }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Informe X") },
        text = {
            if (pidePin) CampoPinEncargado(pin, errorPin) { pin = it } else Text("Se imprime el informe X del turno, sin cerrar la caja.")
        },
        confirmButton = {
            TextButton(
                onClick = { alPedir(pin.takeIf { pidePin }) },
                enabled = !ocupado && (!pidePin || pin.length >= ReglasPin.MINIMO),
            ) { Text("Imprimir") }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * Abrir el cajón sin venta: un motivo de la lista (spec §5) y, con «Otro», una nota obligatoria. Con
 * [pidePin] (un camarero con el interruptor apagado) también el PIN del encargado; si falla, el diálogo sigue
 * abierto. Con la caja cerrada ofrece abrirla antes.
 */
@Composable
fun DialogoAbrirCajon(
    cajaCerrada: Boolean,
    pidePin: Boolean,
    errorPin: String?,
    abriendo: Boolean,
    alAbrirCaja: () -> Unit,
    alAbrir: (motivo: MotivoCajon, nota: String?, pin: String?) -> Unit,
    alCancelar: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var motivo by rememberSaveable { mutableStateOf<MotivoCajon?>(null) }
    var nota by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(errorPin) { if (errorPin != null) pin = "" }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Abrir cajón") },
        text = {
            if (cajaCerrada) {
                Text("La caja está cerrada: ábrela para abrir el cajón")
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in MotivoCajon.entries) {
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = motivo == m, role = Role.RadioButton, onClick = { motivo = m }),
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
            }
        },
        confirmButton = {
            if (cajaCerrada) {
                Button(onClick = alAbrirCaja) { Text("Abrir caja") }
            } else {
                val m = motivo
                val completo = m != null && (!m.pideNota || nota.isNotBlank()) && (!pidePin || pin.length >= ReglasPin.MINIMO)
                TextButton(
                    onClick = { alAbrir(m!!, nota.trim().takeIf { m.pideNota }, pin.takeIf { pidePin }) },
                    enabled = !abriendo && completo,
                ) { Text("Abrir") }
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * Una caja de otra jornada sin cerrar no deja cobrar ni abrir el cajón. Se dice en un diálogo que se queda hasta
 * cerrarlo, no en un aviso breve que se pierde y deja el botón como si no hiciera nada. Quien puede cerrar la caja
 * ([ofreceCerrar], el encargado) tiene el botón que lleva a cerrarla; los demás, solo «Entendido».
 */
@Composable
fun DialogoCajaDeOtraJornada(texto: String, ofreceCerrar: Boolean, alCerrarCaja: () -> Unit, alEntendido: () -> Unit) {
    AlertDialog(
        onDismissRequest = alEntendido,
        title = { Text("Caja sin cerrar") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(texto)
                Text(if (ofreceCerrar) "Ciérrala en Caja › Cerrar caja." else "Avisa al encargado para que la cierre en Caja › Cerrar caja.")
            }
        },
        confirmButton = {
            if (ofreceCerrar) Button(onClick = alCerrarCaja) { Text("Cerrar caja") } else Button(onClick = alEntendido) { Text("Entendido") }
        },
        dismissButton = if (ofreceCerrar) {
            { TextButton(onClick = alEntendido) { Text("Entendido") } }
        } else {
            null
        },
        modifier = Modifier.dialogoDeTablet(),
    )
}
