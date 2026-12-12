package es.laterraza.tpv.ui.core.cuenta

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
 * No incluye aún selector fiscal: T7 debe habilitar cualquier formulario solo tras comprobar
 * ModoFiscal.PRUEBAS en debug con datos sintéticos; no se debe inferir ese permiso de una preferencia UI.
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
    // El PIN no se guarda en el estado de la actividad.
    var pin by remember { mutableStateOf("") }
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
                            Text(
                                "Primero hay que dar de alta un cliente en Gestión",
                                color = MaterialTheme.colorScheme.error,
                            )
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
