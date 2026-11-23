package es.laterraza.tpv.ui.core.cuenta

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.DialogoAbrirCaja
import es.laterraza.tpv.ui.core.cobro.DialogoNumeroOperacion
import es.laterraza.tpv.ui.core.cobro.leerImporte

/**
 * El diálogo común de saldar un fiado (spec §4), en la Sala («Cobrar fiado») y en Gestión › Clientes. En la Sala
 * primero se elige el cliente de la lista, sin saldos, y después se ve el suyo. Importe (con «Todo»), Efectivo o
 * Tarjeta (manual) y, con efectivo, lo entregado y el cambio. Sin la caja abierta ofrece abrirla con [caja].
 */
@Composable
fun DialogoSaldar(vm: SaldarViewModel, caja: CajaViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    if (!v.abierto) return
    val estadoCaja by caja.estado.collectAsStateWithLifecycle()
    val ocupadoCaja by caja.ocupado.collectAsStateWithLifecycle()
    // El PIN no se guarda en el estado de la actividad.
    var pin by remember { mutableStateOf("") }
    LaunchedEffect(v.errorPin) { if (v.errorPin != null) pin = "" }
    // Con «Tarjeta (manual)», antes de saldar se pide el número de operación del recibo (spec §3).
    var pidiendoNumero by remember { mutableStateOf(false) }
    val importeTarjeta = leerImporte(v.importe)?.takeIf { it.isPositive() }
    if (pidiendoNumero && importeTarjeta != null) {
        DialogoNumeroOperacion(
            titulo = "Tarjeta (manual) · ${importeTarjeta.format()}",
            textoConfirmar = "Cobrar",
            ocupado = v.guardando,
            alConfirmar = { numero ->
                pidiendoNumero = false
                vm.saldarConTarjeta(numero)
            },
            alCancelar = { pidiendoNumero = false },
            alSinRecibo = {
                pidiendoNumero = false
                vm.saldarConTarjeta(null)
            },
        )
        return
    }

    // Sin caja abierta: primero abrirla; al quedar abierta, el pago se repite una sola vez.
    if (v.pideCaja) {
        DialogoAbrirCaja(
            fondoFijo = estadoCaja.fondoFijo,
            ocupado = ocupadoCaja,
            alAbrir = { contado, motivo -> caja.abrir(contado, motivo) { vm.saldarTrasAbrirCaja() } },
            alCancelar = vm::descartarCaja,
        )
        return
    }

    val cliente = v.cliente
    AlertDialog(
        onDismissRequest = vm::cerrar,
        title = { Text(if (cliente == null) "Cobrar fiado" else "Saldar: ${cliente.nombre}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cliente == null) {
                    if (v.cargando) Text("Cargando clientes…") else ListaClientes(v.clientes.orEmpty(), vm::elegir)
                } else {
                    Campos(v, vm)
                    if (v.pidePin) CampoPinEncargado(pin, v.errorPin) { pin = it }
                }
                v.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            if (cliente != null) {
                Button(
                    onClick = {
                        // Sin número dicho, primero el campo del número; con un importe no válido, saldar avisa en su campo.
                        if (v.metodo == MetodoPago.TARJETA_MANUAL && !v.numeroDecidido && importeTarjeta != null) {
                            pidiendoNumero = true
                        } else {
                            vm.saldar(pin.takeIf { v.pidePin })
                        }
                    },
                    enabled = v.puedeSaldar && (!v.pidePin || pin.length >= ReglasPin.MINIMO),
                ) { Text(if (v.pidePin) "Saldar con el PIN" else "Saldar") }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cliente != null && v.clientes != null) TextButton(onClick = vm::otroCliente) { Text("Otro cliente") }
                TextButton(onClick = vm::cerrar) { Text("Cancelar") }
            }
        },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** Los clientes por su nombre (y apodo), sin saldos: el saldo se ve al elegir uno. */
@Composable
private fun ListaClientes(clientes: List<OpcionCliente>, alElegir: (String) -> Unit) {
    if (clientes.isEmpty()) {
        Text("No hay clientes dados de alta", style = MaterialTheme.typography.bodyMedium)
        return
    }
    Text("¿Quién paga?", style = MaterialTheme.typography.labelLarge)
    clientes.forEach { c ->
        OutlinedButton(onClick = { alElegir(c.id) }, modifier = Modifier.fillMaxWidth()) {
            Text(c.apodo?.let { "${c.nombre} · «$it»" } ?: c.nombre)
        }
    }
}

@Composable
private fun Campos(v: VistaSaldar, vm: SaldarViewModel) {
    when (val saldo = v.saldo) {
        null -> Text("Cargando el saldo…")
        EstadoSaldo.PorRevisar -> {
            Text(SALDO_POR_REVISAR, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
            Text("No se puede saldar hasta que el encargado revise sus movimientos.", style = MaterialTheme.typography.bodyMedium)
        }
        is EstadoSaldo.Correcto -> {
            Text("Saldo pendiente: ${saldo.saldo.format()}", style = MaterialTheme.typography.bodyLarge)
            if (!saldo.saldo.isPositive()) {
                Text("No tiene nada pendiente.", style = MaterialTheme.typography.bodyMedium)
                return
            }
            OutlinedTextField(
                v.importe, vm::cambiarImporte,
                label = { Text("Importe a saldar (€)") },
                isError = v.errorImporte != null,
                supportingText = v.errorImporte?.let { { Text(it) } },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = vm::todo) { Text("Todo") }
            Text("¿Cómo paga?", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(v.metodo == MetodoPago.EFECTIVO, onClick = { vm.cambiarMetodo(MetodoPago.EFECTIVO) }, label = { Text("Efectivo") })
                FilterChip(
                    v.metodo == MetodoPago.TARJETA_MANUAL,
                    onClick = { vm.cambiarMetodo(MetodoPago.TARJETA_MANUAL) },
                    label = { Text("Tarjeta (manual)") },
                )
            }
            if (v.metodo == MetodoPago.EFECTIVO) {
                OutlinedTextField(
                    v.entregado, vm::cambiarEntregado,
                    label = { Text("Entrega (€)") },
                    isError = v.errorEntregado != null,
                    supportingText = v.errorEntregado?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                v.cambio?.let { Text("Cambio: ${it.format()}", style = MaterialTheme.typography.bodyLarge) }
            } else {
                Text("Cóbralo antes en el terminal de tarjeta.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
