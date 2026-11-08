package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import es.laterraza.tpv.domain.personal.estadoVigencia
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

@Composable
fun PersonalGestionPantalla(vm: PersonalGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    // Los PIN escritos no sobreviven a salir de la pestaña (el ViewModel vive con la actividad).
    DisposableEffect(Unit) { onDispose { vm.cerrarFicha() } }
    if (!v.cargada) return Cargando()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "Cada camarero entra en su comandera con su nombre y su PIN.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = vm::nuevo, modifier = Modifier.height(56.dp)) { Text("Añadir empleado") }
        }
        Row(
            Modifier.toggleable(value = v.ocultarVencidos, role = Role.Switch, onValueChange = vm::ocultarVencidos).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Switch(checked = v.ocultarVencidos, onCheckedChange = null)
            Text("Ocultar vencidos", style = MaterialTheme.typography.bodyMedium)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(v.empleados, key = { it.id }) { e -> TarjetaEmpleado(e, v.hoy, vm) }
        }
    }
    v.ficha?.let { FichaEmpleadoDialogo(it, vm) }
}

@Composable
private fun TarjetaEmpleado(e: Empleado, hoy: LocalDate?, vm: PersonalGestionViewModel) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val titulo = buildString {
                append(e.nombre)
                append(if (e.rol == RolEmpleado.ENCARGADO) " · Encargado" else " · Camarero")
                if (!e.activo) append(" · Dado de baja")
                if (e.rol == RolEmpleado.CAMARERO && !e.tienePin) append(" · Sin PIN")
            }
            Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (e.rol == RolEmpleado.ENCARGADO) {
                Text("Su PIN se cambia en Permisos.", style = MaterialTheme.typography.bodyMedium)
            } else {
                if (hoy != null) Text(e.estadoVigencia(hoy), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (e.activo) {
                        OutlinedButton(onClick = { vm.cambiarPin(e) }, modifier = Modifier.height(48.dp)) { Text("Cambiar PIN") }
                        OutlinedButton(onClick = { vm.cambiarFechas(e) }, modifier = Modifier.height(48.dp)) { Text("Cambiar fechas") }
                        OutlinedButton(onClick = { vm.darDeBaja(e) }, modifier = Modifier.height(48.dp)) { Text("Dar de baja") }
                    } else {
                        OutlinedButton(onClick = { vm.recuperar(e) }, modifier = Modifier.height(48.dp)) { Text("Recuperar") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CampoPin(etiqueta: String, valor: String, error: String?, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = { v -> alCambiar(v.filter { it.isDigit() }.take(ReglasPin.MAXIMO)) },
        label = { Text(etiqueta) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FichaEmpleadoDialogo(f: FichaEmpleado, vm: PersonalGestionViewModel) {
    val alta = f.id == null
    AlertDialog(
        onDismissRequest = vm::cerrarFicha,
        title = { Text(if (alta) "Empleado nuevo" else if (f.soloFechas) "Fechas de ${f.nombre}" else "PIN de ${f.nombre}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (alta) {
                    Campo("Nombre", f.nombre, f.errores.de("nombre"), Modifier.fillMaxWidth()) { vm.cambiar(f.copy(nombre = it)) }
                }
                if (!f.soloFechas) {
                    CampoPin("PIN", f.pin, f.errores.de("pin")) { vm.cambiar(f.copy(pin = it)) }
                    CampoPin("Repetir PIN", f.repetido, f.errores.de("repetido")) { vm.cambiar(f.copy(repetido = it)) }
                }
                if (alta || f.soloFechas) CamposVigencia(f, vm)
            }
        },
        confirmButton = { Button(onClick = vm::guardar) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarFicha) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

private enum class Selector { DESDE, HASTA }

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy")

private fun LocalDate?.texto(vacio: String) = when (this) {
    null -> vacio
    LocalDate.MIN -> "Sin fecha de inicio"
    else -> format(FECHA)
}

/** Desde (por defecto la jornada en curso) y Hasta con los atajos de las altas rápidas de temporales. */
@Composable
private fun CamposVigencia(f: FichaEmpleado, vm: PersonalGestionViewModel) {
    var eligiendo by rememberSaveable { mutableStateOf<Selector?>(null) }
    OutlinedButton(onClick = { eligiendo = Selector.DESDE }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        Text("Desde: ${f.desde.texto("—")}")
    }
    Text("Hasta: ${f.hasta.texto("Indefinido")}", style = MaterialTheme.typography.bodyLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = vm::hastaIndefinido) { Text("Indefinido") }
        OutlinedButton(onClick = vm::hastaSoloHoy) { Text("Solo hoy") }
        OutlinedButton(onClick = vm::hastaFinDeSemana) { Text("Fin de semana") }
        OutlinedButton(onClick = { eligiendo = Selector.HASTA }) { Text("Elegir fecha") }
    }
    f.errores.de("hasta")?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    when (eligiendo) {
        Selector.DESDE -> ElegirDia(f.desde?.takeIf { it != LocalDate.MIN }, alCancelar = { eligiendo = null }) {
            eligiendo = null
            vm.elegirDesde(it)
        }
        Selector.HASTA -> ElegirDia(f.hasta, alCancelar = { eligiendo = null }) {
            eligiendo = null
            vm.elegirHasta(it)
        }
        null -> Unit
    }
}

/** Un solo día; el calendario no deja aceptar sin elegirlo. Trabaja con medianoches en UTC. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ElegirDia(inicial: LocalDate?, alCancelar: () -> Unit, alElegir: (LocalDate) -> Unit) {
    val estado = rememberDatePickerState(initialSelectedDateMillis = inicial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli())
    val elegido = estado.selectedDateMillis
    DatePickerDialog(
        onDismissRequest = alCancelar,
        confirmButton = {
            TextButton(enabled = elegido != null, onClick = {
                alElegir(Instant.ofEpochMilli(elegido ?: return@TextButton).atZone(ZoneOffset.UTC).toLocalDate())
            }) { Text("Aceptar") }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    ) {
        DatePicker(estado, showModeToggle = false)
    }
}
