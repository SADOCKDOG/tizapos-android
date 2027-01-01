package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.domain.carta.NOMBRE_FORMATO_MAXIMO
import es.laterraza.tpv.domain.carta.NOMBRE_PASE_MAXIMO
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/**
 * Los diálogos de confirmación (y la lista de formatos) no se cierran tocando fuera:
 * hay que elegir. Las fichas sí: tocar fuera pasa por pedirCerrarFicha.
 */
internal val SIN_TOQUE_FUERA = DialogProperties(dismissOnClickOutside = false)

/** Para que la fila de un pase quepa en el ancho del diálogo con el aviso puesto. */
private val BOTON_ESTRECHO = PaddingValues(horizontal = 6.dp)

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
            modifier = Modifier.dialogoDeTablet(),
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
            modifier = Modifier.dialogoDeTablet(),
        )
        is DialogoCarta.Descartar -> DescartarCambios(d.nombre, alSeguir = vm::cerrarDialogo, alDescartar = vm::descartar)
        is DialogoCarta.ConfirmarRenombre -> AlertDialog(
            onDismissRequest = vm::cerrarDialogo,
            properties = SIN_TOQUE_FUERA,
            title = { Text("¿Cambiar «${d.antes}» por «${d.despues}»?") },
            text = {
                Text(
                    "Cambiará en ${d.platos} ${if (d.platos == 1) "producto" else "productos"} de la carta y en la Sala. " +
                        "Los tickets ya emitidos no cambian",
                )
            },
            confirmButton = { Button(onClick = vm::confirmarRenombre) { Text("Cambiar") } },
            dismissButton = { TextButton(onClick = vm::cerrarDialogo) { Text("Cancelar") } },
            modifier = Modifier.dialogoDeTablet(),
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
    modifier = Modifier.dialogoDeTablet(),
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
    modifier = Modifier.dialogoDeTablet(),
)

/** Pases en el orden en que salen, con los de baja en gris al final. «Sale al enviar»: se marcha solo al enviar. */
@Composable
fun PasesDialogo(carta: CartaGestion, vm: CartaGestionViewModel) = AlertDialog(
    onDismissRequest = vm::cerrarPases,
    properties = SIN_TOQUE_FUERA,
    title = { Text("Pases") },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val activos = carta.pases.filter { it.activo }.sortedBy { it.orden }
            (activos + carta.pases.filter { !it.activo }.sortedBy { it.orden }).forEach { p ->
                val i = activos.indexOf(p)
                // Dos filas: en una sola, el nombre se queda sin sitio en el ancho del diálogo.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (p.activo) p.nombre else "${p.nombre} (de baja)",
                        Modifier.weight(1f),
                        color = if (p.activo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                    )
                    TextButton(onClick = { vm.editarNombre(TipoBaja.PASE, p.id) }) { Text("Cambiar nombre") }
                    if (p.activo) TextButton(onClick = { vm.pedirBaja(TipoBaja.PASE, p.id) }) { Text("Dar de baja") }
                    else TextButton(onClick = { vm.recuperarPase(p.id) }) { Text("Recuperar") }
                }
                if (p.activo) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Sale al enviar", style = MaterialTheme.typography.bodySmall)
                        Switch(p.marchaAlEnviar, { vm.cambiarMarchaPase(p.id, it) })
                        // Lo que sale al enviar nunca espera: el aviso se guarda, pero no se enseña.
                        if (!p.marchaAlEnviar) {
                            TextButton(onClick = { vm.abrirAviso(p.id) }, contentPadding = BOTON_ESTRECHO) {
                                Text(p.avisoMinutos?.let { "Aviso: $it min" } ?: "Sin aviso", maxLines = 1)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { vm.moverPase(p.id, arriba = true) }, enabled = i > 0, contentPadding = BOTON_ESTRECHO) { Text("↑ Subir", maxLines = 1) }
                        TextButton(onClick = { vm.moverPase(p.id, arriba = false) }, enabled = i < activos.lastIndex, contentPadding = BOTON_ESTRECHO) { Text("↓ Bajar", maxLines = 1) }
                    }
                }
                HorizontalDivider()
            }
            OutlinedButton(onClick = { vm.editarNombre(TipoBaja.PASE, null) }) { Text("+ Nuevo pase") }
        }
    },
    confirmButton = { Button(onClick = vm::cerrarPases) { Text("Cerrar") } },
    modifier = Modifier.dialogoDeTablet(),
)

/** Minutos en espera a partir de los cuales la Sala avisa de ese pase. */
@Composable
fun AvisoDialogo(a: EdicionAviso, error: String?, vm: CartaGestionViewModel) = AlertDialog(
    onDismissRequest = vm::cerrarAviso,
    title = { Text("Aviso en espera: ${a.nombre}") },
    text = {
        OutlinedTextField(
            value = a.texto,
            onValueChange = vm::cambiarAviso,
            label = { Text("Avisar tras (min)") },
            isError = error != null,
            supportingText = { Text(error ?: "Vacío: sin aviso") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.guardarAviso() }),
        )
    },
    confirmButton = { Button(onClick = vm::guardarAviso) { Text("Guardar") } },
    dismissButton = {
        Row {
            TextButton(onClick = vm::quitarAviso) { Text("Quitar aviso") }
            TextButton(onClick = vm::cerrarAviso) { Text("Cancelar") }
        }
    },
    modifier = Modifier.dialogoDeTablet(),
)

internal const val SE_PUBLICARA = "La carta en la web está activada: lo que pongas en esta familia se publicará."

/** Ficha de nombre para una familia, un formato maestro o un pase; la de la familia lleva también «Se ve en la web». */
@Composable
fun NombreDialogo(n: EdicionNombre, error: String?, webActiva: Boolean, vm: CartaGestionViewModel) = AlertDialog(
    onDismissRequest = vm::pedirCerrarFicha,
    title = {
        Text(
            when {
                n.tipo == TipoBaja.FAMILIA && n.id == null -> "Nueva familia"
                n.tipo == TipoBaja.FAMILIA -> "Editar familia"
                n.tipo == TipoBaja.PASE && n.id == null -> "Nuevo pase"
                n.tipo == TipoBaja.PASE -> "Cambiar nombre del pase"
                n.id == null -> "Nuevo formato"
                else -> "Cambiar nombre del formato"
            },
        )
    },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = n.texto,
                onValueChange = {
                    val maximo = when (n.tipo) {
                        TipoBaja.FORMATO -> NOMBRE_FORMATO_MAXIMO
                        TipoBaja.PASE -> NOMBRE_PASE_MAXIMO
                        else -> Int.MAX_VALUE
                    }
                    if (it.length <= maximo) vm.cambiarNombre(it)
                },
                label = { Text("Nombre") },
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { vm.guardarNombre() }),
            )
            if (n.tipo == TipoBaja.FAMILIA) Casilla("Se ve en la web", n.enWeb, vm::cambiarEnWeb)
            if (n.tipo == TipoBaja.FAMILIA && n.id == null && n.enWeb && webActiva) Text(SE_PUBLICARA, style = MaterialTheme.typography.bodyMedium)
        }
    },
    confirmButton = { Button(onClick = vm::guardarNombre) { Text("Guardar") } },
    dismissButton = { TextButton(onClick = vm::pedirCerrarFicha) { Text("Cancelar") } },
    modifier = Modifier.dialogoDeTablet(),
)

private const val NINGUNA = ""

/** §7.4: la principal y el respaldo de cada puesto. Sin principal, imprime en la de caja. */
@Composable
fun PuestosDialogo(v: VistaSalaGestion, vm: SalaGestionViewModel) = AlertDialog(
    onDismissRequest = vm::cerrarPuestos,
    properties = SIN_TOQUE_FUERA,
    title = { Text("Impresoras de los puestos") },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val activas = v.impresoras.map { it.id to it.nombre }
            val deCaja = "Ninguna (la de caja: ${v.caja?.nombre ?: "sin elegir"})"
            v.errorPuestos?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            // Si el puesto apunta a una impresora de baja, se ve qué tiene en vez de un campo vacío.
            fun opciones(actual: String?, primera: Pair<String, String>) =
                listOf(primera) + activas + listOfNotNull(
                    actual?.takeIf { id -> activas.none { it.first == id } }?.let { id ->
                        id to "${v.nombreDeImpresora(id)} (de baja)"
                    },
                )
            v.puestos.forEach { p ->
                Text(p.nombre, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Elegir(
                        "Principal", opciones(p.impresoraId, NINGUNA to deCaja), p.impresoraId ?: NINGUNA, null, Modifier.weight(1f),
                    ) { vm.elegirPrincipal(p.id, it.ifEmpty { null }) }
                    Elegir(
                        "Respaldo", opciones(p.respaldoId, NINGUNA to "Ninguna"), p.respaldoId ?: NINGUNA, null, Modifier.weight(1f),
                    ) { vm.elegirRespaldo(p.id, it.ifEmpty { null }) }
                }
            }
        }
    },
    confirmButton = { TextButton(onClick = vm::cerrarPuestos) { Text("Cerrar") } },
    modifier = Modifier.dialogoDeTablet(),
)
