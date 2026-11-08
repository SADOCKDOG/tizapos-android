package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** El calendario trabaja con medianoches en UTC. */
private fun LocalDate.aMillisUtc(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun desdeMillisUtc(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()

private fun titulo(desde: LocalDate, hasta: LocalDate): String =
    if (desde == hasta) "Jornada del ${FECHA.format(desde)}" else "Del ${FECHA.format(desde)} al ${FECHA.format(hasta)}"

/**
 * Gestión › Ventas por camarero (spec §6): un día o un rango de jornadas de negocio y, por camarero, los tickets y el
 * importe de las mesas y cuentas que abrió, con el total.
 */
@Composable
fun VentasCamareroPantalla(vm: VentasCamareroViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    var eligiendo by rememberSaveable { mutableStateOf(false) }
    // La consulta se hace al abrir la pestaña, no al arrancar la app.
    LaunchedEffect(Unit) { vm.abrir() }

    Column(
        Modifier.padding(16.dp).verticalScroll(rememberScrollState()).widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val desde = v.desde
        val hasta = v.hasta
        if (desde == null || hasta == null) return@Column
        Text(titulo(desde, hasta), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::diaAnterior) { Text("Día anterior") }
            OutlinedButton(onClick = vm::hoy) { Text("Hoy") }
            OutlinedButton(onClick = vm::diaSiguiente) { Text("Día siguiente") }
            OutlinedButton(onClick = { eligiendo = true }) { Text("Elegir fechas") }
        }

        Fila("Camarero", "Tickets", "Importe", negrita = true)
        HorizontalDivider()
        if (v.filas.isEmpty()) Text("No hay ventas en esas fechas", style = MaterialTheme.typography.bodyMedium)
        v.filas.forEach { Fila(it.nombre, it.tickets.toString(), it.importe.format()) }
        HorizontalDivider()
        Fila("Total", v.tickets.toString(), v.total.format(), negrita = true)
    }

    if (eligiendo) {
        ElegirFechas(v.desde, v.hasta, alCancelar = { eligiendo = false }) { a, b ->
            eligiendo = false
            vm.elegirRango(a, b)
        }
    }
}

@Composable
private fun Fila(nombre: String, tickets: String, importe: String, negrita: Boolean = false) {
    val peso = if (negrita) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(nombre, Modifier.weight(1f), fontWeight = peso, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(tickets, Modifier.widthIn(min = 72.dp), fontWeight = peso, textAlign = TextAlign.End)
        Text(importe, Modifier.widthIn(min = 120.dp), fontWeight = peso, textAlign = TextAlign.End)
    }
}

/** Un día (solo el primero) o un rango; el calendario no deja aceptar sin elegir al menos un día. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ElegirFechas(
    desde: LocalDate?,
    hasta: LocalDate?,
    alCancelar: () -> Unit,
    alElegir: (LocalDate, LocalDate) -> Unit,
) {
    val estado = rememberDateRangePickerState(
        initialSelectedStartDateMillis = desde?.aMillisUtc(),
        initialSelectedEndDateMillis = hasta?.takeIf { it != desde }?.aMillisUtc(),
    )
    val inicio = estado.selectedStartDateMillis
    DatePickerDialog(
        onDismissRequest = alCancelar,
        confirmButton = {
            TextButton(enabled = inicio != null, onClick = {
                val a = desdeMillisUtc(inicio ?: return@TextButton)
                alElegir(a, estado.selectedEndDateMillis?.let(::desdeMillisUtc) ?: a)
            }) { Text("Aceptar") }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    ) {
        DateRangePicker(estado, Modifier.height(500.dp), showModeToggle = false)
    }
}
