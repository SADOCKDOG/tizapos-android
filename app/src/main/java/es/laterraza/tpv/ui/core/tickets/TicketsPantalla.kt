package es.laterraza.tpv.ui.core.tickets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.MostrarMensaje

/** Lo cobrado en un día, para consultar. Tocar una fila abre el ticket. [reimprimirCierres]: si se ofrece reimprimir un Z. */
@Composable
fun TicketsPantalla(vm: TicketsViewModel, alVolver: () -> Unit, alAbrirTicket: (String) -> Unit, reimprimirCierres: Boolean = true) {
    LaunchedEffect(Unit) { vm.recargar() }
    val v by vm.estado.collectAsStateWithLifecycle()
    val reimprimiendo by vm.reimprimiendo.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)

    Scaffold(
        topBar = { BarraSuperior("Tickets", alVolver = alVolver) },
        snackbarHost = { SnackbarHost(avisos) },
    ) { relleno ->
        if (!v.cargada) {
            Box(Modifier.padding(relleno)) { Cargando() }
            return@Scaffold
        }
        Column(Modifier.padding(relleno).fillMaxSize().padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                for ((f, texto) in listOf(Filtro.DIA to "Tickets del día", Filtro.SIN_IMPRIMIR to "Sin imprimir", Filtro.CIERRES to "Cierres")) {
                    if (v.filtro == f) Button(onClick = {}) { Text(texto) } else OutlinedButton(onClick = { vm.ver(f) }) { Text(texto) }
                }
            }
            if (v.filtro == Filtro.SIN_IMPRIMIR) {
                SinImprimirLista(v.sinImprimir, alReimprimir = vm::reimprimirTrabajo)
                return@Column
            }
            if (v.filtro == Filtro.CIERRES) {
                CierresLista(
                    v.cierres, v.detalle, reimprimiendo,
                    alVer = vm::verCierre, alReimprimir = vm::reimprimirCierre, alCerrarDetalle = vm::cerrarDetalle,
                    puedeReimprimir = reimprimirCierres,
                )
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedButton(onClick = vm::anterior) { Text("‹ Día anterior") }
                Text(v.dia, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                OutlinedButton(onClick = vm::siguiente, enabled = !v.esHoy) { Text("Día siguiente ›") }
            }
            Text(
                "${v.filas.size} " + (if (v.filas.size == 1) "ticket" else "tickets") + " · Total cobrado ${v.total}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            HorizontalDivider()
            if (v.filas.isEmpty()) {
                Text("No hay tickets este día.", modifier = Modifier.padding(vertical = 24.dp))
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(v.filas, key = { it.ventaId }) { f ->
                    Row(
                        Modifier.fillMaxWidth().clickable { alAbrirTicket(f.ventaId) }.padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(f.hora, modifier = Modifier.width(64.dp))
                        Text(f.ticket, fontWeight = FontWeight.Bold, modifier = Modifier.width(120.dp))
                        Text(f.donde, modifier = Modifier.weight(1f))
                        Text(f.pago, modifier = Modifier.width(150.dp))
                        Text(f.total, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(110.dp))
                        TextButton(onClick = { vm.reimprimir(f.ventaId) }, enabled = !reimprimiendo, modifier = Modifier.height(56.dp)) {
                            Text("Reimprimir")
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

/** Lo que no salió hoy (§7). Solo el día en curso; el cajón se abre con la llave. */
@Composable
private fun SinImprimirLista(filas: List<FilaSinImprimir>, alReimprimir: (String) -> Unit) {
    HorizontalDivider()
    if (filas.isEmpty()) {
        Text("Hoy no hay nada sin imprimir.", modifier = Modifier.padding(vertical = 24.dp))
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(filas, key = { it.trabajoId }) { f ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(f.hora, modifier = Modifier.width(64.dp))
                Text(f.que, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(f.error, modifier = Modifier.width(220.dp))
                if (f.reimprimible) {
                    TextButton(onClick = { alReimprimir(f.trabajoId) }, modifier = Modifier.height(56.dp)) { Text("Reimprimir") }
                } else {
                    Text("Ábrelo con la llave", modifier = Modifier.width(150.dp))
                }
            }
            HorizontalDivider()
        }
    }
}
