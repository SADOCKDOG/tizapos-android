package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.domain.carta.NOMBRE_FORMATO_MAXIMO

/**
 * Los diálogos de confirmación (y la lista de formatos) no se cierran tocando fuera:
 * hay que elegir. Las fichas sí: tocar fuera pasa por pedirCerrarFicha.
 */
internal val SIN_TOQUE_FUERA = DialogProperties(dismissOnClickOutside = false)

@Composable
fun DialogoCartaVista(d: DialogoCarta, vm: CartaGestionViewModel) {
    when (d) {
        is DialogoCarta.ConfirmarBaja -> AlertDialog(
            onDismissRequest = vm::cerrarDialogo,
            properties = SIN_TOQUE_FUERA,
            title = { Text("¿Dar de baja «${d.nombre}»?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Deja de verse en la Sala y en la carta. Las ventas y tickets anteriores no cambian. Se puede recuperar.")
                    d.detalle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            },
            confirmButton = {
                Button(
                    onClick = vm::confirmarBaja,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Dar de baja") }
            },
            dismissButton = { TextButton(onClick = vm::cerrarDialogo) { Text("Cancelar") } },
        )
        is DialogoCarta.NoSePuede -> AlertDialog(
            onDismissRequest = vm::cerrarDialogo,
            properties = SIN_TOQUE_FUERA,
            title = { Text(d.titulo) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    d.vinculos.forEach { Text("• " + it.replaceFirstChar(Char::uppercase).removeSuffix(".") + ".") }
                    Text(d.queHacer, style = MaterialTheme.typography.bodyLarge)
                }
            },
            confirmButton = { Button(onClick = vm::cerrarDialogo) { Text("Entendido") } },
        )
        is DialogoCarta.Descartar -> DescartarCambios(d.nombre, alSeguir = vm::cerrarDialogo, alDescartar = vm::descartar)
        is DialogoCarta.ConfirmarRenombre -> AlertDialog(
            onDismissRequest = vm::cerrarDialogo,
            properties = SIN_TOQUE_FUERA,
            title = { Text("¿Cambiar «${d.antes}» por «${d.despues}»?") },
            text = {
                Text(
                    "Cambiará en ${d.platos} ${if (d.platos == 1) "plato" else "platos"} de la carta y en la Sala. " +
                        "Los tickets ya emitidos no cambian",
                )
            },
            confirmButton = { Button(onClick = vm::confirmarRenombre) { Text("Cambiar") } },
            dismissButton = { TextButton(onClick = vm::cerrarDialogo) { Text("Cancelar") } },
        )
    }
}

@Composable
fun DescartarCambios(nombre: String, alSeguir: () -> Unit, alDescartar: () -> Unit) = AlertDialog(
    onDismissRequest = alSeguir,
    properties = SIN_TOQUE_FUERA,
    title = { Text("¿Descartar los cambios?") },
    text = { Text("Lo que has cambiado en «$nombre» se perderá") },
    confirmButton = { TextButton(onClick = alDescartar) { Text("Descartar") } },
    dismissButton = { Button(onClick = alSeguir) { Text("Seguir editando") } },
)

/** Lista de nombres de formato maestros, con los de baja en gris. */
@Composable
fun FormatosDialogo(carta: CartaGestion, vm: CartaGestionViewModel) = AlertDialog(
    onDismissRequest = vm::cerrarFormatos,
    properties = SIN_TOQUE_FUERA,
    title = { Text("Formatos") },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val lista = carta.nombresFormato.sortedBy { it.orden }
            lista.forEachIndexed { i, n ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (n.activo) n.nombre else "${n.nombre} (de baja)",
                        Modifier.weight(1f),
                        color = if (n.activo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                    )
                    TextButton(onClick = { vm.moverFormato(n.id, arriba = true) }, enabled = i > 0) { Text("↑") }
                    TextButton(onClick = { vm.editarNombre(TipoBaja.FORMATO, n.id) }) { Text("Cambiar nombre") }
                    if (n.activo) TextButton(onClick = { vm.pedirBaja(TipoBaja.FORMATO, n.id) }) { Text("Dar de baja") }
                    else TextButton(onClick = { vm.recuperarFormato(n.id) }) { Text("Recuperar") }
                }
            }
            OutlinedButton(onClick = { vm.editarNombre(TipoBaja.FORMATO, null) }) { Text("+ Nuevo formato") }
        }
    },
    confirmButton = { Button(onClick = vm::cerrarFormatos) { Text("Cerrar") } },
)

/** Ficha de nombre para una familia o un formato maestro. */
@Composable
fun NombreDialogo(n: EdicionNombre, error: String?, vm: CartaGestionViewModel) = AlertDialog(
    onDismissRequest = vm::pedirCerrarFicha,
    title = {
        Text(
            when {
                n.tipo == TipoBaja.FAMILIA && n.id == null -> "Nueva familia"
                n.tipo == TipoBaja.FAMILIA -> "Cambiar nombre de la familia"
                n.id == null -> "Nuevo formato"
                else -> "Cambiar nombre del formato"
            },
        )
    },
    text = {
        OutlinedTextField(
            value = n.texto,
            onValueChange = { if (n.tipo != TipoBaja.FORMATO || it.length <= NOMBRE_FORMATO_MAXIMO) vm.cambiarNombre(it) },
            label = { Text("Nombre") },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.guardarNombre() }),
        )
    },
    confirmButton = { Button(onClick = vm::guardarNombre) { Text("Guardar") } },
    dismissButton = { TextButton(onClick = vm::pedirCerrarFicha) { Text("Cancelar") } },
)
