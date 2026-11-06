package es.laterraza.tpv.ui.core.cobro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.impresion.AVISO_LIMITE_PANTALLA
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.MostrarMensaje
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.DialogoAbrirCaja

@Composable
fun CobroPantalla(vm: CobroViewModel, caja: CajaViewModel, cuentaId: String, alVolver: () -> Unit, alCobrado: (String) -> Unit) {
    LaunchedEffect(cuentaId) { vm.abrir(cuentaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)
    MostrarMensaje(caja, avisos)
    val estadoCaja by caja.estado.collectAsStateWithLifecycle()
    val ocupadoCaja by caja.ocupado.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { BarraSuperior("Cobro en efectivo", alVolver = alVolver) },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        Box(Modifier.padding(relleno).fillMaxSize()) {
            val cuenta = v.cuenta
            when {
                !v.cargada || v.cuentaId != cuentaId -> Cargando()
                cuenta == null || !cuenta.estado.viva -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Esta cuenta ya no se puede cobrar.")
                }
                else -> Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Total(v, Modifier.weight(1f).fillMaxHeight())
                    Entregado(v, vm, alCobrado, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
    // Sin caja abierta no se cobra: al abrirla, el cobro se repite una sola vez.
    if (v.pideCaja) {
        DialogoAbrirCaja(
            fondoFijo = estadoCaja.fondoFijo,
            ocupado = ocupadoCaja,
            alAbrir = { contado, motivo -> caja.abrir(contado, motivo) { vm.cobrarTrasAbrirCaja(alCobrado) } },
            alCancelar = vm::descartarPeticionCaja,
        )
    }
}

/** Izquierda: el total en grande, el IVA desglosado y el aviso de los 3.000 €. */
@Composable
private fun Total(v: VistaCobro, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Total", style = MaterialTheme.typography.titleLarge)
        Text(v.total.format(), style = MaterialTheme.typography.displayLarge)
        v.desglose.forEach { d ->
            Text(
                "IVA ${d.iva.percent} %: base ${d.base.format()}, cuota ${d.cuota.format()}",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (v.superaLimite) {
            Text(
                "$AVISO_LIMITE_PANTALLA Se puede cobrar igualmente.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

/** Derecha: lo entregado, los billetes rápidos, el cambio y el botón de cobrar. */
@Composable
private fun Entregado(v: VistaCobro, vm: CobroViewModel, alCobrado: (String) -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = v.texto,
            onValueChange = vm::teclear,
            label = { Text("Entregado (€)") },
            singleLine = true,
            isError = v.texto.isNotEmpty() && v.entregado == null,
            // Cobrar emite el ticket: Enter solo cierra el teclado, el cobro es con el botón.
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            textStyle = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BILLETES.forEach { b ->
                OutlinedButton(onClick = { vm.billete(b) }, modifier = Modifier.weight(1f).height(56.dp)) { Text("$b €") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::exacto, modifier = Modifier.weight(1f).height(56.dp)) { Text("Exacto") }
            OutlinedButton(onClick = vm::borrar, modifier = Modifier.weight(1f).height(56.dp)) { Text("Borrar") }
        }
        val entregado = v.entregado
        val cambio = v.cambio
        Text(
            when {
                entregado == null -> "Cambio: —"
                cambio == null -> "Faltan ${(v.total - entregado).format()}"
                else -> "Cambio: ${cambio.format()}"
            },
            style = MaterialTheme.typography.headlineLarge,
            color = if (entregado != null && cambio == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Button(
            onClick = { vm.cobrar(alCobrado) },
            enabled = v.puedeCobrar,
            modifier = Modifier.fillMaxWidth().height(72.dp),
        ) { Text("Cobrar", style = MaterialTheme.typography.titleLarge) }
    }
}
