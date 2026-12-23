package es.laterraza.tpv.ui.core.cuenta

import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.cuenta.SALDO_POR_REVISAR
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/**
 * Cobrar «a cuenta» (spec §4): se elige el cliente de la lista cerrada (sin
 * texto libre ni saldos, solo nombre y apodo) y al confirmar cierra la cuenta
 * con el método «A cuenta». Un cliente con el saldo por revisar sale desactivado
 * con el aviso «Saldo por revisar».
 *
 * Sin clientes activos se avisa que hay que dar de alta uno en Gestión y no se
 * cobra. Un camarero sin permiso pone el PIN del encargado en el propio
 * diálogo, como al anular o invitar; un PIN malo deja el error bajo el campo.
 */
@Composable
fun DialogoCobroACuenta(
    vm: CobroACuentaViewModel,
    cuentaId: String,
    version: Long,
    alCobrado: (ventaId: String) -> Unit,
    alCancelar: () -> Unit,
) {
    val clientes by vm.clientes.collectAsStateWithLifecycle()
    val elegido by vm.clienteElegido.collectAsStateWithLifecycle()
    val cobrando by vm.cobrando.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val errorClientes by vm.errorClientes.collectAsStateWithLifecycle()
    val pidePin by vm.pidePin.collectAsStateWithLifecycle()
    val errorPin by vm.errorPin.collectAsStateWithLifecycle()
    val nombreNuevo by vm.nombreNuevo.collectAsStateWithLifecycle()
    val creandoCliente by vm.creando.collectAsStateWithLifecycle()
    val errorAlta by vm.errorAlta.collectAsStateWithLifecycle()
    val pidePinAlta by vm.pidePinAlta.collectAsStateWithLifecycle()
    val errorPinAlta by vm.errorPinAlta.collectAsStateWithLifecycle()
    // El PIN no se guarda en el estado de la actividad.
    var pin by remember { mutableStateOf("") }
    var pinAlta by remember { mutableStateOf("") }
    var abrirAlta by remember { mutableStateOf(false) }
    var nombre by remember(nombreNuevo) { mutableStateOf(nombreNuevo) }
    LaunchedEffect(errorPinAlta) { if (errorPinAlta != null) pinAlta = "" }
    // Creado y elegido: el formulario se cierra.
    LaunchedEffect(elegido) { if (elegido != null) { abrirAlta = false; pinAlta = "" } }
    LaunchedEffect(errorPin) { if (errorPin != null) pin = "" }

    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("¿Cobrar a cuenta?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Elige el cliente: la deuda queda por el total de la cuenta.")
                when (val lista = clientes) {
                    null -> Text("Cargando clientes…")
                    else -> {
                        val sinLeer = errorClientes
                        if (sinLeer != null) {
                            // La lista no se ha podido leer: no es lo mismo que no haber clientes.
                            Text(sinLeer, color = MaterialTheme.colorScheme.error)
                        } else if (lista.isEmpty()) {
                            Text("Aún no hay clientes de fiado: créalo aquí.")
                        } else {
                            lista.forEach { c ->
                                val texto = buildString {
                                    append(c.nombre)
                                    c.apodo?.let { append(" · «$it»") }
                                    if (c.porRevisar) append(" · $SALDO_POR_REVISAR")
                                }
                                if (c.id == elegido) {
                                    Button(onClick = { vm.elegirCliente(c.id) }, modifier = Modifier.fillMaxWidth()) {
                                        Text(texto)
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { vm.elegirCliente(c.id) },
                                        enabled = !c.porRevisar,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(texto)
                                    }
                                }
                            }
                        }
                    }
                }
                if (errorClientes == null && clientes != null) {
                    if (!abrirAlta) {
                        OutlinedButton(onClick = { abrirAlta = true }) { Text("Crear cliente") }
                    } else {
                        OutlinedTextField(
                            value = nombre,
                            onValueChange = { nombre = it },
                            label = { Text("Nombre del cliente nuevo") },
                            singleLine = true,
                            isError = errorAlta != null,
                            supportingText = errorAlta?.let { { Text(it) } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (pidePinAlta) CampoPinEncargado(pinAlta, errorPinAlta) { pinAlta = it }
                        Button(
                            onClick = { vm.crearCliente(nombre, pinAlta.takeIf { pidePinAlta }) },
                            enabled = nombre.isNotBlank() && !creandoCliente && (!pidePinAlta || pinAlta.length >= ReglasPin.MINIMO),
                        ) { Text("Crear y elegir") }
                    }
                }
                if (pidePin) CampoPinEncargado(pin, errorPin) { pin = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { vm.cobrarACuenta(cuentaId, version, pin.takeIf { pidePin }, alCobrado) },
                enabled = elegido != null && !cobrando && (!pidePin || pin.length >= ReglasPin.MINIMO),
            ) {
                Text("Cobrar a cuenta")
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}
