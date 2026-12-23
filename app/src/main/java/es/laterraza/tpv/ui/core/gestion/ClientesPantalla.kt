package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.domain.cuenta.textoClientes
import es.laterraza.tpv.domain.cuenta.TotalFiado
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.cuenta.DialogoSaldar
import es.laterraza.tpv.ui.core.cuenta.SaldarViewModel

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

/**
 * Gestión › Clientes: la lista de clientes «a cuenta» con su saldo y su último
 * movimiento, el alta a mano, la baja lógica y la ficha con los movimientos (cada pago con su justificante y
 * **Reimprimir**), **Cambiar nombre** y **Anonimizar**. Saldar abre el diálogo común con la Sala ([saldar]), que
 * con la caja cerrada ofrece abrirla con [caja].
 */
@Composable
fun ClientesPantalla(vm: ClientesViewModel, saldar: SaldarViewModel, caja: CajaViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    // Se consulta al abrir la pestaña, no al arrancar la app, y se deja de mirar al salir.
    DisposableEffect(Unit) {
        vm.abrir()
        onDispose {
            vm.cerrar()
            // El diálogo de saldar es el mismo que el de la Sala: no se queda abierto al salir.
            saldar.cerrar()
        }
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
        item { TotalPendiente(v.total) }
        items(v.clientes, key = { it.cliente.id }) { TarjetaCliente(it, vm) }
    }

    v.alta?.let { AltaDialogo(it, vm) }
    v.ficha?.let { FichaDialogo(it, vm, alSaldar = { saldar.abrirPara(it.cliente.id) }) }
    v.renombrar?.let { RenombrarDialogo(it, vm) }
    if (v.confirmarAnonimizar) v.ficha?.let { ConfirmarAnonimizar(it, vm) }
    DialogoSaldar(saldar, caja)
}

/** Lo que deben todos los clientes juntos, con los de baja: es lo que hay que cobrar. */
@Composable
private fun TotalPendiente(total: TotalFiado) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Total pendiente: ${total.pendiente.format()}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(total.textoClientes(), style = MaterialTheme.typography.bodyLarge)
            if (total.porRevisar > 0) {
                val n = total.porRevisar
                Text(
                    "${if (n == 1) "1 cliente tiene" else "$n clientes tienen"} el saldo por revisar: no suma en el total",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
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

/** La ficha del cliente: su saldo, los movimientos (los pagos con Reimprimir) y, si debe, saldar. */
@Composable
private fun FichaDialogo(f: FichaCliente, vm: ClientesViewModel, alSaldar: () -> Unit) {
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
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(m.titulo, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                m.justificante?.let { n -> TextButton(onClick = { vm.reimprimir(n) }) { Text("Reimprimir") } }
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
                // Una ficha anonimizada no vuelve a tener nombre ni se anonimiza otra vez.
                if (!f.anonimizada) {
                    TextButton(onClick = vm::pedirRenombrar) { Text("Cambiar nombre") }
                    TextButton(onClick = vm::pedirAnonimizar) { Text("Anonimizar") }
                }
                if (f.saldo.pendiente?.isPositive() == true) Button(onClick = alSaldar) { Text("Saldar") }
                TextButton(onClick = vm::cerrarFicha) { Text("Cerrar") }
            }
        },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** Cambiar el nombre y el apodo de la ficha: lo ya impreso no cambia. */
@Composable
private fun RenombrarDialogo(d: RenombrarDialogo, vm: ClientesViewModel) {
    AlertDialog(
        onDismissRequest = vm::cerrarRenombrar,
        title = { Text("Cambiar nombre") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    d.nombre, { vm.cambiarRenombrar(d.copy(nombre = it)) },
                    label = { Text("Nombre") },
                    isError = d.errores.de("nombre") != null,
                    supportingText = d.errores.de("nombre")?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    d.apodo, { vm.cambiarRenombrar(d.copy(apodo = it)) },
                    label = { Text("Apodo (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                d.errores.de(CAMPO_GENERAL)?.let { TextoError(it) }
            }
        },
        confirmButton = { Button(onClick = vm::guardarRenombrar) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarRenombrar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** Anonimizar no tiene vuelta atrás: se confirma antes. Solo se hace con el saldo a 0. */
@Composable
private fun ConfirmarAnonimizar(f: FichaCliente, vm: ClientesViewModel) {
    AlertDialog(
        onDismissRequest = vm::cancelarAnonimizar,
        title = { Text("¿Anonimizar a ${f.cliente.nombre}?") },
        text = {
            Text(
                "Su nombre y su apodo se cambian por «Cliente» y un número, y no se pueden recuperar. " +
                    "Sus movimientos y justificantes se quedan. Solo se puede con el saldo a 0.",
            )
        },
        confirmButton = { Button(onClick = vm::anonimizar) { Text("Anonimizar") } },
        dismissButton = { TextButton(onClick = vm::cancelarAnonimizar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

@Composable
private fun TextoError(texto: String) = Text(texto, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
