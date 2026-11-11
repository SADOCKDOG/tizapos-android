package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.pendiente
import es.laterraza.tpv.domain.cuenta.texto
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet
import es.laterraza.tpv.ui.core.cobro.leerImporte

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

/**
 * Gestión › Clientes: la lista de clientes «a cuenta» con su saldo y su último
 * movimiento, el alta a mano, la baja lógica y la ficha con los movimientos.
 * Saldar se hace desde la ficha, en efectivo (con cambio) o con tarjeta (manual), y saca un justificante de pago.
 */
@Composable
fun ClientesPantalla(vm: ClientesViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    // Se consulta al abrir la pestaña, no al arrancar la app, y se deja de mirar al salir.
    DisposableEffect(Unit) {
        vm.abrir()
        onDispose { vm.cerrar() }
    }

    LazyColumn(
        Modifier.widthIn(max = 900.dp).fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    "Clientes que pagan «a cuenta»: se les da de alta aquí y se les cobra en la cuenta.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = vm::nuevo, modifier = Modifier.height(56.dp)) { Text("Añadir cliente") }
            }
            if (v.clientes.isEmpty()) Text("No hay clientes dados de alta", style = MaterialTheme.typography.bodyMedium)
        }
        items(v.clientes, key = { it.cliente.id }) { TarjetaCliente(it, vm) }
    }

    v.alta?.let { AltaDialogo(it, vm) }
    v.ficha?.let { FichaDialogo(it, vm) }
    v.saldar?.let { SaldarDialogo(it, vm) }
}

@Composable
private fun TarjetaCliente(fila: FilaCliente, vm: ClientesViewModel) {
    val c = fila.cliente
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                buildString {
                    append(c.nombre)
                    c.apodo?.let { append(" · «$it»") }
                    if (!c.activa) append(" · Dado de baja")
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Saldo: ${fila.saldo.texto()}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (fila.saldo.pendiente?.isPositive() != false) FontWeight.Bold else FontWeight.Normal,
            )
            Text(
                fila.ultimoMovimiento ?: "Sin movimientos",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.verFicha(c.id) }, modifier = Modifier.height(48.dp)) { Text("Ver ficha") }
                if (c.activa) {
                    OutlinedButton(onClick = { vm.darDeBaja(c.id) }, modifier = Modifier.height(48.dp)) { Text("Dar de baja") }
                } else {
                    OutlinedButton(onClick = { vm.recuperar(c.id) }, modifier = Modifier.height(48.dp)) { Text("Recuperar") }
                }
            }
        }
    }
}

@Composable
private fun AltaDialogo(d: AltaClienteDialogo, vm: ClientesViewModel) {
    AlertDialog(
        onDismissRequest = vm::cerrarAlta,
        title = { Text("Cliente nuevo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    d.nombre, { vm.cambiarAlta(d.copy(nombre = it)) },
                    label = { Text("Nombre") },
                    isError = d.errores.de("nombre") != null,
                    supportingText = d.errores.de("nombre")?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    d.apodo, { vm.cambiarAlta(d.copy(apodo = it)) },
                    label = { Text("Apodo (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                d.errores.de(CAMPO_GENERAL)?.let { TextoError(it) }
            }
        },
        confirmButton = { Button(onClick = vm::guardarAlta) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarAlta) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** La ficha del cliente: su saldo, los movimientos y, si debe, saldar. */
@Composable
private fun FichaDialogo(f: FichaCliente, vm: ClientesViewModel) {
    AlertDialog(
        onDismissRequest = vm::cerrarFicha,
        title = { Text(f.cliente.nombre) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Saldo pendiente: ${f.saldo.texto()}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (f.movimientos.isEmpty()) {
                    Text("Sin movimientos", style = MaterialTheme.typography.bodyMedium)
                } else {
                    f.movimientos.forEach { m ->
                        Column {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(m.titulo, fontWeight = FontWeight.SemiBold)
                            }
                            Text(m.detalle, style = MaterialTheme.typography.bodyMedium)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (f.saldo.pendiente?.isPositive() == true) Button(onClick = vm::pedirSaldar) { Text("Saldar") }
                TextButton(onClick = vm::cerrarFicha) { Text("Cerrar") }
            }
        },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** Saldar el saldo: todo o parcial, en efectivo (con entregado y cambio) o con tarjeta (manual). */
@Composable
private fun SaldarDialogo(d: SaldarDialogo, vm: ClientesViewModel) {
    val importe = leerImporte(d.importe)
    val entregado = leerImporte(d.entregado)
    val cambio = if (d.metodo == MetodoPago.EFECTIVO && importe != null && entregado != null) entregado - importe else null
    AlertDialog(
        onDismissRequest = vm::cerrarSaldar,
        title = { Text("Saldar el saldo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saldo pendiente: ${d.saldo.format()}", style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(
                    d.importe, { vm.cambiarSaldar(d.copy(importe = it)) },
                    label = { Text("Importe a saldar (€)") },
                    isError = d.errores.de("importe") != null,
                    supportingText = d.errores.de("importe")?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = vm::todoSaldar) { Text("Todo") }
                }
                Text("¿Cómo paga?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(d.metodo == MetodoPago.EFECTIVO, onClick = { vm.cambiarSaldar(d.copy(metodo = MetodoPago.EFECTIVO)) }, label = { Text("Efectivo") })
                    FilterChip(
                        d.metodo == MetodoPago.TARJETA_MANUAL,
                        onClick = { vm.cambiarSaldar(d.copy(metodo = MetodoPago.TARJETA_MANUAL)) },
                        label = { Text("Tarjeta (manual)") },
                    )
                }
                if (d.metodo == MetodoPago.EFECTIVO) {
                    OutlinedTextField(
                        d.entregado, { vm.cambiarSaldar(d.copy(entregado = it)) },
                        label = { Text("Entrega (€)") },
                        isError = d.errores.de("entregado") != null,
                        supportingText = d.errores.de("entregado")?.let { { Text(it) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    cambio?.let { Text("Cambio: ${it.format()}", style = MaterialTheme.typography.bodyLarge) }
                }
                d.errores.de(CAMPO_GENERAL)?.let { TextoError(it) }
            }
        },
        confirmButton = { Button(onClick = vm::guardarSaldar) { Text("Saldar") } },
        dismissButton = { TextButton(onClick = vm::cerrarSaldar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

@Composable
private fun TextoError(texto: String) = Text(texto, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
