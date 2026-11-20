package es.laterraza.tpv.ui.core.cuenta

import android.os.SystemClock
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.nombre
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.NotaRapida
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/**
 * La ventana de cantidad: formato, «− n +» y un botón que dice lo que va a pasar.
 *
 * Con nada pendiente de ese formato, «Añadir». Con algo sin enviar, la ventana
 * empieza en esa cantidad: si cambia, «Modificar» en rojo; si baja a 0,
 * «Quitar», que pasa por la anulación con motivo; si no cambia, «Añadido ✓».
 * Cancelar o tocar fuera cierra sin cambiar nada.
 *
 * @param formatos los formatos entre los que elegir; con uno o ninguno no se muestran.
 * @param pendienteDe la línea sin enviar que corrige la ventana para cada formato.
 * @param alConfirmar el formato, la línea pendiente (si la hay) y la cantidad elegida.
 * @param formatosEnColumna los formatos uno debajo de otro, cada uno a todo el ancho (el móvil);
 *   por defecto van en fila (la tablet).
 */
@Composable
fun DialogoCantidad(
    titulo: String,
    formatos: List<Formato>,
    formatoInicial: Formato,
    pendienteDe: (formatoId: String) -> LineaCuenta?,
    alConfirmar: (formato: Formato, pendiente: LineaCuenta?, cantidad: Int) -> Unit,
    alCancelar: () -> Unit,
    formatosEnColumna: Boolean = false,
) {
    // El botón principal ignora los toques de los primeros instantes: el
    // segundo toque de un doble toque sobre el producto no confirma nada.
    val visibleDesde = remember { SystemClock.uptimeMillis() }
    var formatoId by rememberSaveable { mutableStateOf(formatoInicial.id) }
    val formato = formatos.firstOrNull { it.id == formatoId } ?: formatoInicial
    val pendiente = pendienteDe(formato.id)
    var cantidad by rememberSaveable(formato.id) { mutableIntStateOf(pendiente?.cantidad ?: 1) }
    val accion = accionCantidad(pendiente?.cantidad, cantidad)

    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (formatos.size > 1) {
                    val selector: @Composable () -> Unit = {
                        formatos.sortedBy { it.orden }.forEach { f ->
                            val texto = "${f.nombre} · ${f.precio.format()}"
                            val mod = if (formatosEnColumna) Modifier.fillMaxWidth() else Modifier
                            if (f.id == formato.id) {
                                Button(onClick = { formatoId = f.id }, modifier = mod) { Text(texto) }
                            } else {
                                OutlinedButton(onClick = { formatoId = f.id }, modifier = mod) { Text(texto) }
                            }
                        }
                    }
                    if (formatosEnColumna) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { selector() }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { selector() }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalButton(
                        onClick = { cantidad-- },
                        enabled = cantidad > cantidadMinima(pendiente?.cantidad),
                        modifier = Modifier.size(72.dp),
                    ) { Text("−", style = MaterialTheme.typography.headlineMedium) }
                    Text(
                        "$cantidad",
                        style = MaterialTheme.typography.displaySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(96.dp),
                    )
                    FilledTonalButton(
                        onClick = { cantidad++ },
                        enabled = cantidad < CANTIDAD_MAXIMA,
                        modifier = Modifier.size(72.dp),
                    ) { Text("+", style = MaterialTheme.typography.headlineMedium) }
                }
                Text(
                    buildString {
                        append("${formato.nombre} · ${(formato.precio * cantidad).format()}")
                        if (pendiente != null) append(" · sin enviar: ${pendiente.cantidad}")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            val rojo = accion == AccionCantidad.MODIFICAR || accion == AccionCantidad.QUITAR
            Button(
                onClick = {
                    if (toqueDeCartaValido(visibleDesde, SystemClock.uptimeMillis())) {
                        alConfirmar(formato, pendiente, cantidad)
                    }
                },
                enabled = accion != AccionCantidad.SIN_CAMBIOS,
                colors = if (rojo) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.height(56.dp),
            ) {
                Text(
                    when (accion) {
                        AccionCantidad.ANADIR -> "Añadir"
                        AccionCantidad.SIN_CAMBIOS -> "Añadido ✓"
                        AccionCantidad.MODIFICAR -> "Modificar"
                        AccionCantidad.QUITAR -> "Quitar"
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = alCancelar, modifier = Modifier.height(56.dp)) { Text("Cancelar") }
        },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * Lo que se puede hacer con una línea, según su estado. Sin [ordenesActivas] (el móvil espera
 * una orden o no tiene red) los botones que mandan una orden salen desactivados; la nota no.
 */
@Composable
fun DialogoLinea(
    linea: LineaCuenta,
    alergenos: Set<Alergeno>,
    notasRapidas: List<NotaRapida>,
    alGuardarNota: (String?) -> Unit,
    alCambiarCantidad: () -> Unit,
    alServir: () -> Unit,
    alInvitar: () -> Unit,
    alAnular: () -> Unit,
    alCerrar: () -> Unit,
    ordenesActivas: Boolean = true,
) {
    var nota by rememberSaveable(linea.id) { mutableStateOf(linea.nota.orEmpty()) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = {
            val formato = if (linea.nombreFormato != linea.nombre) " (${linea.nombreFormato})" else ""
            Text("${linea.cantidad} × ${linea.nombre}$formato")
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (alergenos.isNotEmpty()) {
                    Text(
                        "Alérgenos: " + alergenos.joinToString(", ") { it.nombre },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (linea.estado == EstadoLinea.PENDIENTE) {
                    OutlinedTextField(
                        value = nota,
                        onValueChange = { nota = it.take(LIMITE_NOTA) },
                        label = { Text("Nota para cocina o barra") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { alGuardarNota(nota) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(notasRapidas, key = { it.id }) { n ->
                            OutlinedButton(onClick = { nota = n.texto }) { Text(n.texto) }
                        }
                    }
                    Button(onClick = { alGuardarNota(nota) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Guardar nota")
                    }
                    if (!linea.esInvitacion) {
                        OutlinedButton(onClick = alCambiarCantidad, enabled = ordenesActivas, modifier = Modifier.fillMaxWidth()) {
                            Text("Cambiar cantidad")
                        }
                    }
                } else {
                    linea.nota?.let { Text("Nota: $it") }
                }
                if (linea.estado == EstadoLinea.MARCHADA) {
                    Button(onClick = alServir, enabled = ordenesActivas, modifier = Modifier.fillMaxWidth()) { Text("Servida") }
                }
                if (linea.viva && !linea.esInvitacion) {
                    OutlinedButton(onClick = alInvitar, enabled = ordenesActivas, modifier = Modifier.fillMaxWidth()) { Text("Invitar") }
                }
                if (linea.viva) {
                    OutlinedButton(onClick = alAnular, enabled = ordenesActivas, modifier = Modifier.fillMaxWidth()) { Text("Anular") }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * Elegir motivo de la lista cerrada y, si hace falta, escribir la nota. La
 * comprobación de la nota la hace el dominio (`MotivoAnulacion.validarNota`).
 * Con [pidePin], el encargado pone su PIN; si falla, el diálogo sigue abierto
 * con [errorPin] bajo el campo y conserva el motivo y la nota.
 */
@Composable
fun DialogoAnular(
    titulo: String,
    motivos: List<MotivoAnulacion>,
    pidePin: Boolean,
    errorPin: String?,
    alAnular: (motivoId: String, nota: String?, pin: String?) -> Unit,
    alCancelar: () -> Unit,
) {
    var elegido by rememberSaveable { mutableStateOf<String?>(null) }
    var nota by rememberSaveable { mutableStateOf("") }
    // El PIN no se guarda en el estado de la actividad.
    var pin by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    LaunchedEffect(errorPin) {
        if (errorPin != null) {
            pin = ""
            // El error queda bajo el campo, al final de la lista: se baja para que se vea.
            scroll.animateScrollTo(scroll.maxValue)
        }
    }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(titulo) },
        text = {
            // Con el error del PIN el diálogo no cabe: sin scroll, el campo se aplasta.
            Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                motivos.sortedBy { it.orden }.forEach { m ->
                    val texto = if (m.exigeNota) "${m.texto} (con nota)" else m.texto
                    if (m.id == elegido) {
                        Button(onClick = { elegido = m.id }, modifier = Modifier.fillMaxWidth()) { Text(texto) }
                    } else {
                        OutlinedButton(onClick = { elegido = m.id }, modifier = Modifier.fillMaxWidth()) { Text(texto) }
                    }
                }
                if (motivos.isEmpty()) {
                    Text("No se han podido cargar los motivos: cierra y vuelve a abrir la mesa.", color = MaterialTheme.colorScheme.error)
                }
                OutlinedTextField(
                    value = nota,
                    onValueChange = { nota = it.take(LIMITE_NOTA) },
                    label = { Text("Nota") },
                    singleLine = true,
                    // Anular no se puede deshacer: Enter solo cierra el teclado.
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (pidePin) CampoPinEncargado(pin, errorPin) { pin = it }
            }
        },
        confirmButton = {
            val motivo = elegido
            TextButton(
                onClick = { if (motivo != null) alAnular(motivo, nota, pin.takeIf { pidePin }) },
                enabled = motivo != null && (!pidePin || pin.length >= ReglasPin.MINIMO),
            ) {
                Text("Anular")
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * Invitar pide el PIN del encargado, salvo que quien invita ya sea encargado ([pidePin] falso: se entrega `pin = null`).
 * Sin motivo no se invita: el botón se activa al escribirlo.
 */
@Composable
fun DialogoInvitar(
    linea: LineaCuenta,
    pidePin: Boolean = true,
    errorPin: String?,
    alInvitar: (motivo: String, pin: String?) -> Unit,
    alCancelar: () -> Unit,
) {
    var motivo by rememberSaveable { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    LaunchedEffect(errorPin) { if (errorPin != null) pin = "" }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Invitar: ${linea.nombre}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it.take(LIMITE_NOTA) },
                    label = { Text("Motivo") },
                    singleLine = true,
                    // Invitar no se puede deshacer: Enter solo cierra el teclado.
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (pidePin) CampoPinEncargado(pin, errorPin) { pin = it }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { alInvitar(motivo, if (pidePin) pin else null) },
                enabled = motivo.isNotBlank() && (!pidePin || pin.length >= ReglasPin.MINIMO),
            ) { Text("Invitar") }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** Como el de Gestión: solo cifras, 6 como mucho y oculto. Enter no confirma: anular e invitar no se deshacen. */
@Composable
internal fun CampoPinEncargado(valor: String, error: String?, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = { v -> alCambiar(v.filter { it.isDigit() }.take(ReglasPin.MAXIMO)) },
        label = { Text("PIN del encargado") },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
}

private const val LIMITE_NOTA = 80
