package es.laterraza.tpv.ui.core.gestion

import android.os.Build
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.personal.NECESITA_ANDROID_10
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val DIA_MES = DateTimeFormatter.ofPattern("dd/MM")

/** «Domingo 08/11/2026», en la cabecera de cada jornada. */
private val DIA_SEMANA = DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy", Locale.forLanguageTag("es-ES"))

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

private fun titulo(desde: LocalDate, hasta: LocalDate): String =
    if (desde == hasta) "Jornada del ${FECHA.format(desde)}" else "Del ${FECHA.format(desde)} al ${FECHA.format(hasta)}"

/**
 * Gestión › Fichajes (spec §5): un empleado o todos y un día o un rango de jornadas; por jornada y empleado, los
 * tramos con su entrada, su salida y su duración, y el total del día. Corregir, anular y añadir, con motivo.
 */
@Composable
fun FichajesPantalla(vm: FichajesViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    var eligiendo by rememberSaveable { mutableStateOf(false) }
    // Se consulta al abrir la pestaña, no al arrancar la app, y se deja de mirar al salir.
    DisposableEffect(Unit) {
        vm.abrir()
        onDispose { vm.cerrar() }
    }
    val desde = v.desde
    val hasta = v.hasta
    if (desde == null || hasta == null) return

    LazyColumn(
        Modifier.widthIn(max = 900.dp).fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(titulo(desde, hasta), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = vm::diaAnterior) { Text("Día anterior") }
                    OutlinedButton(onClick = vm::hoy) { Text("Hoy") }
                    OutlinedButton(onClick = vm::diaSiguiente) { Text("Día siguiente") }
                    OutlinedButton(onClick = { eligiendo = true }) { Text("Elegir fechas") }
                    Button(onClick = vm::anadir) { Text("Añadir tramo") }
                    Button(onClick = vm::exportar) { Text("Exportar") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(v.empleadoId == null, onClick = { vm.elegirEmpleado(null) }, label = { Text("Todos") })
                    v.empleados.forEach { e ->
                        FilterChip(v.empleadoId == e.id, onClick = { vm.elegirEmpleado(e.id) }, label = { Text(e.nombre) })
                    }
                }
                if (v.jornadas.isEmpty()) Text("No hay fichajes en esas fechas", style = MaterialTheme.typography.bodyMedium)
            }
        }
        items(v.jornadas, key = { it.jornada.toString() }) { j -> Jornada(j, vm) }
    }

    if (eligiendo) {
        ElegirFechas(desde, hasta, alCancelar = { eligiendo = false }) { a, b ->
            eligiendo = false
            vm.elegirRango(a, b)
        }
    }
    v.dialogo?.let { DialogoTramoPantalla(it, v, vm) }
    v.historial?.let { HistorialDialogo(it, vm::cerrarHistorial) }
    v.exportar?.let { DialogoExportarPantalla(it, v, vm) }
}

@Composable
private fun Jornada(j: JornadaFichajes, vm: FichajesViewModel) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(DIA_SEMANA.format(j.jornada).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            j.bloques.forEachIndexed { i, b ->
                if (i > 0) HorizontalDivider()
                Text(b.nombre, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                b.filas.forEach { FilaTramoPantalla(it, vm) }
                Text("Total del día: ${b.total}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun FilaTramoPantalla(f: FilaTramo, vm: FichajesViewModel) {
    val tachado = if (f.anulado) TextDecoration.LineThrough else null
    val tocable = if (f.conHistorial) Modifier.clickable { vm.verHistorial(f.id) } else Modifier
    Row(
        tocable.fillMaxWidth().height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(f.entrada, Modifier.widthIn(min = 120.dp), textDecoration = tachado)
        Text(
            f.salida,
            Modifier.widthIn(min = 140.dp),
            textDecoration = tachado,
            color = if (f.sinSalida) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (f.sinSalida) FontWeight.Bold else FontWeight.Normal,
        )
        Text(f.duracion, Modifier.widthIn(min = 100.dp), textDecoration = tachado)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            f.marcas.forEach { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary) }
        }
        if (!f.anulado) {
            TextButton(onClick = { vm.corregir(f.id) }) { Text("Corregir") }
            TextButton(onClick = { vm.anular(f.id) }) { Text("Anular") }
        }
    }
}

/** Como en Gestión › Caja: la hora se escribe «HH:mm». */
@Composable
private fun CampoHora(etiqueta: String, valor: String, error: String?, ayuda: String?, modifier: Modifier = Modifier, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        valor, alCambiar, label = { Text(etiqueta) }, singleLine = true,
        isError = error != null,
        supportingText = (error ?: ayuda)?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        modifier = modifier,
    )
}

@Composable
private fun DialogoTramoPantalla(d: DialogoTramo, v: VistaFichajes, vm: FichajesViewModel) {
    var eligiendoJornada by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = vm::cerrarDialogo,
        title = {
            Text(
                when (d.tipo) {
                    TipoDialogoTramo.CORREGIR -> "Corregir el fichaje"
                    TipoDialogoTramo.ANULAR -> "Anular el fichaje"
                    TipoDialogoTramo.ANADIR -> "Añadir un fichaje"
                },
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                d.resumen?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                if (d.tipo == TipoDialogoTramo.ANADIR) {
                    Text("¿A quién?", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        v.empleados.forEach { e ->
                            FilterChip(d.empleadoId == e.id, onClick = { vm.cambiar(d.copy(empleadoId = e.id)) }, label = { Text(e.nombre) })
                        }
                    }
                    d.errores.de("empleado")?.let { TextoError(it) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Jornada del ${FECHA.format(d.jornada)}", style = MaterialTheme.typography.bodyLarge)
                        TextButton(onClick = { eligiendoJornada = true }) { Text("Cambiar") }
                    }
                } else if (d.tipo == TipoDialogoTramo.CORREGIR) {
                    Text("Jornada del ${FECHA.format(d.jornada)}", style = MaterialTheme.typography.bodyLarge)
                }
                if (d.tipo != TipoDialogoTramo.ANULAR) {
                    HorasDelDialogo(d, v.inicioJornada, vm)
                }
                Text("Motivo", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MotivoCorreccion.entries.forEach { m ->
                        FilterChip(d.motivo == m, onClick = { vm.cambiar(d.copy(motivo = m)) }, label = { Text(m.texto) })
                    }
                }
                d.errores.de("motivo")?.let { TextoError(it) }
                OutlinedTextField(
                    d.nota, { vm.cambiar(d.copy(nota = it)) }, label = { Text("Nota") },
                    isError = d.errores.de("nota") != null,
                    supportingText = (d.errores.de("nota") ?: "Obligatoria con «Otro»").let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                d.errores.de(CAMPO_GENERAL)?.let { TextoError(it) }
            }
        },
        confirmButton = { Button(onClick = vm::guardar) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarDialogo) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
    if (eligiendoJornada) {
        ElegirDia(d.jornada, alCancelar = { eligiendoJornada = false }) {
            eligiendoJornada = false
            vm.cambiar(d.copy(jornada = it))
        }
    }
}

/**
 * La entrada y la salida. La entrada es de la jornada: antes de la hora de inicio, de la madrugada del día siguiente.
 * La salida es del mismo día que la entrada o, con la casilla, del siguiente.
 */
@Composable
private fun HorasDelDialogo(d: DialogoTramo, inicio: LocalTime, vm: FichajesViewModel) {
    val madrugada = "Antes de las $inicio, la madrugada del ${DIA_MES.format(d.jornada.plusDays(1))}"
    CampoHora("Entrada", d.entrada, d.errores.de("entrada"), madrugada, Modifier.fillMaxWidth()) { vm.cambiar(d.copy(entrada = it)) }
    val ayudaSalida = if (d.tipo == TipoDialogoTramo.CORREGIR) "HH:mm. Vacía si sigue sin salida" else "HH:mm"
    CampoHora("Salida", d.salida, d.errores.de("salida"), ayudaSalida, Modifier.fillMaxWidth()) { vm.cambiar(d.copy(salida = it)) }
    Row(
        Modifier.toggleable(d.diaSiguiente, role = Role.Checkbox, onValueChange = { vm.cambiar(d.copy(diaSiguiente = it)) }).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(d.diaSiguiente, onCheckedChange = null)
        Text("Salida al día siguiente", style = MaterialTheme.typography.bodyLarge)
    }
    Text(
        "Márcalo si salió pasada la medianoche (por ejemplo, de 20:00 a 02:00).",
        style = MaterialTheme.typography.bodySmall,
    )
}

/** Gestión › Fichajes › Exportar (spec §6): empleado o todos y un mes o un rango, con Imprimir y Guardar CSV. */
@Composable
private fun DialogoExportarPantalla(d: DialogoExportar, v: VistaFichajes, vm: FichajesViewModel) {
    var eligiendo by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = vm::cerrarExportar,
        title = { Text("Exportar fichajes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("¿De quién?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(d.empleadoId == null, onClick = { vm.cambiarExportar(d.copy(empleadoId = null)) }, label = { Text("Todos") })
                    v.empleados.forEach { e ->
                        FilterChip(d.empleadoId == e.id, onClick = { vm.cambiarExportar(d.copy(empleadoId = e.id)) }, label = { Text(e.nombre) })
                    }
                }
                Text(
                    "Del ${d.desde?.format(FECHA)} al ${d.hasta?.format(FECHA)}",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = vm::mesExportar) { Text("Este mes") }
                    OutlinedButton(onClick = { eligiendo = true }) { Text("Elegir fechas") }
                }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    Text(NECESITA_ANDROID_10, style = MaterialTheme.typography.bodyMedium)
                }
                if (d.guardado != null) Text("Guardado en Descargas: ${d.guardado}", style = MaterialTheme.typography.bodyMedium)
                d.error?.let { TextoError(it) }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::imprimir, enabled = !d.ocupado) { Text("Imprimir") }
                Button(onClick = vm::guardarCsv, enabled = !d.ocupado) { Text("Guardar CSV") }
            }
        },
        dismissButton = { TextButton(onClick = vm::cerrarExportar, enabled = !d.ocupado) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
    if (eligiendo) {
        ElegirFechas(d.desde, d.hasta, alCancelar = { eligiendo = false }) { a, b ->
            eligiendo = false
            vm.elegirRangoExportar(a, b)
        }
    }
}

@Composable
private fun TextoError(texto: String) = Text(texto, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun HistorialDialogo(lineas: List<LineaHistorial>, alCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Historial del fichaje") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                lineas.forEach { l ->
                    Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(l.titulo, fontWeight = FontWeight.SemiBold)
                            Text(l.horas)
                        }
                        l.detalle?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}
