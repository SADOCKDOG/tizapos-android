package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet
import java.time.format.DateTimeFormatter

private val FECHA_INFORME = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** «Volver» y el título de una pantalla que sale de la lista de stock. */
@Composable
private fun CabeceraSubpantalla(titulo: String, alVolver: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TextButton(onClick = alVolver) { Text("Volver") }
        Text(titulo, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun RowScope.Celda(texto: String, peso: Float, color: Color = Color.Unspecified, negrita: Boolean = false) {
    Text(
        texto,
        color = color,
        fontWeight = if (negrita) FontWeight.SemiBold else null,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.weight(peso),
    )
}

/**
 * Gestión › Stock › Mermas (spec §5): entre dos jornadas (de partida, el mes en curso), el total, por motivo y por
 * producto, con «sin coste» junto a los productos con alguna merma sin coste. Solo en pantalla.
 */
@Composable
fun MermasPantalla(vm: MermasViewModel, alVolver: () -> Unit) {
    val v by vm.estado.collectAsStateWithLifecycle()
    var eligiendo by rememberSaveable { mutableStateOf(false) }
    // El informe se pide al abrir la pantalla, no al arrancar la app.
    DisposableEffect(Unit) {
        vm.abrirMermas()
        onDispose { vm.cerrar() }
    }

    Column(
        Modifier.widthIn(max = 1000.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CabeceraSubpantalla("Mermas", alVolver)
        val desde = v.desde
        val hasta = v.hasta
        if (desde == null || hasta == null) return@Column
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { eligiendo = true }) { Text("Desde: ${FECHA_INFORME.format(desde)}") }
            OutlinedButton(onClick = { eligiendo = true }) { Text("Hasta: ${FECHA_INFORME.format(hasta)}") }
        }
        Text("Total: ${v.total.format()}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (v.porMotivo.isEmpty() && v.porProducto.isEmpty()) {
            Text("No hay mermas en esas fechas", style = MaterialTheme.typography.bodyMedium)
            return@Column
        }

        HorizontalDivider()
        Text("Por motivo", style = MaterialTheme.typography.titleSmall)
        v.porMotivo.forEach { f ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Celda(f.texto, 5f)
                Celda(f.valor, 2f)
            }
        }

        HorizontalDivider()
        Text("Por producto", style = MaterialTheme.typography.titleSmall)
        v.porProducto.forEach { f ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Celda(f.texto, 3f)
                Celda(f.cantidad.orEmpty(), 2f)
                Celda(f.valor, 2f)
                Celda(if (f.sinCoste) "sin coste" else "", 2f, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (eligiendo) {
        ElegirFechas(v.desde, v.hasta, alCancelar = { eligiendo = false }) { a, b ->
            eligiendo = false
            vm.elegirRango(a, b)
        }
    }
}

/**
 * Gestión › Stock › Recuentos (spec §4.4): los confirmados, del más reciente al más antiguo, con la fecha, quién, los
 * productos ajustados y el valor de la diferencia. Al tocar uno, su detalle.
 */
@Composable
fun RecuentosPantalla(vm: MermasViewModel, alVolver: () -> Unit) {
    val v by vm.estado.collectAsStateWithLifecycle()
    // La lista se pide al abrir la pantalla, no al arrancar la app.
    DisposableEffect(Unit) {
        vm.abrirRecuentos()
        onDispose { vm.cerrar() }
    }

    Column(
        Modifier.widthIn(max = 1000.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CabeceraSubpantalla("Recuentos", alVolver)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Celda("Fecha", 3f, negrita = true)
            Celda("Quién", 3f, negrita = true)
            Celda("Ajustados", 2f, negrita = true)
            Celda("Valor", 2f, negrita = true)
        }
        HorizontalDivider()
        if (v.recuentos.isEmpty()) Text("No hay recuentos confirmados", style = MaterialTheme.typography.bodyMedium)
        v.recuentos.forEach { r ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { vm.verRecuento(r.id) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Celda(r.fecha, 3f)
                Celda(r.quien, 3f)
                Celda(r.ajustados.toString(), 2f)
                Celda(r.valor.format(), 2f, color = if (r.valor.value < 0) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
            HorizontalDivider()
        }
    }

    v.detalle?.let { d ->
        AlertDialog(
            onDismissRequest = vm::cerrarDetalle,
            title = { Text("Recuento del ${d.fecha}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (d.filas.isEmpty()) Text("No se contó ningún producto") else TablaDiferencias(d.filas)
                }
            },
            confirmButton = { TextButton(onClick = vm::cerrarDetalle) { Text("Cerrar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
}
