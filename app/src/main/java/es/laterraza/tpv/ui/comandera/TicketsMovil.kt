package es.laterraza.tpv.ui.comandera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.data.lan.TicketDetalleDto
import es.laterraza.tpv.data.lan.TicketsHoyDto
import es.laterraza.tpv.data.lan.cliente.ErrorComandera
import es.laterraza.tpv.data.lan.cliente.SesionRemota
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.ui.core.AccionBarra
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.tickets.textoPago
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** De dónde saca el móvil los tickets de hoy: de la caja, con la sesión del camarero. */
interface FuenteTickets {
    suspend fun hoy(): TicketsHoyDto
    suspend fun detalle(ventaId: String): TicketDetalleDto
}

class TicketsRemotos(private val sesion: SesionRemota) : FuenteTickets {
    override suspend fun hoy(): TicketsHoyDto = sesion.llamar { tickets(it) }
    override suspend fun detalle(ventaId: String): TicketDetalleDto = sesion.llamar { ticket(it, ventaId) }
}

data class VistaTicketsMovil(
    val hoy: TicketsHoyDto? = null,
    val detalle: TicketDetalleDto? = null,
    val cargando: Boolean = false,
    val error: String? = null,
)

/** Los tickets de hoy en el móvil, solo para consultar (spec 2026-12-18). */
class TicketsMovilViewModel(private val fuente: FuenteTickets) : androidx.lifecycle.ViewModel() {
    private val _estado = MutableStateFlow(VistaTicketsMovil())
    val estado: StateFlow<VistaTicketsMovil> = _estado.asStateFlow()

    /** Al entrar y con «Actualizar»: la lista de hoy, sin detalle abierto. */
    fun cargar() = leer { _estado.update { it.copy(hoy = fuente.hoy(), detalle = null) } }

    fun abrir(ventaId: String) = leer { _estado.update { it.copy(detalle = fuente.detalle(ventaId)) } }

    fun cerrarDetalle() = _estado.update { it.copy(detalle = null, error = null) }

    private fun leer(bloque: suspend () -> Unit) {
        _estado.update { it.copy(cargando = true, error = null) }
        viewModelScope.launch {
            try {
                bloque()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ErrorComandera) {
                _estado.update { it.copy(error = e.message) }
            } catch (e: ErrorCuenta) {
                _estado.update { it.copy(error = e.message) }
            } finally {
                _estado.update { it.copy(cargando = false) }
            }
        }
    }
}

private val HORA = DateTimeFormatter.ofPattern("HH:mm")

private fun hora(ts: Long) = HORA.format(Instant.ofEpochMilli(ts).atZone(ZoneId.of("Europe/Madrid")))

private fun euros(c: Long) = Cents(c).format()

private fun pago(nombre: String) = runCatching { textoPago(MetodoPago.valueOf(nombre)) }.getOrDefault(nombre)

/** La lista de tickets de hoy y, al tocar uno, su detalle. Atrás desde el detalle vuelve a la lista. */
@Composable
fun TicketsMovil(vm: TicketsMovilViewModel, alVolver: () -> Unit) {
    val v by vm.estado.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.cargar() }
    val detalle = v.detalle
    BackHandler { if (detalle != null) vm.cerrarDetalle() else alVolver() }
    Column(Modifier.fillMaxSize()) {
        BarraSuperior(detalle?.ticket ?: "Tickets de hoy", alVolver = { if (detalle != null) vm.cerrarDetalle() else alVolver() }) {
            // AccionBarra lleva el color del texto de la barra: un TextButton normal salía azul sobre azul.
            if (detalle == null) AccionBarra("Actualizar", vm::cargar)
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            v.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (detalle != null) DetalleTicket(detalle) else v.hoy?.let { ListaTickets(it, vm::abrir) }
            if (v.cargando && v.hoy == null) Text("Cargando…")
        }
    }
}

@Composable
private fun ListaTickets(hoy: TicketsHoyDto, alAbrir: (String) -> Unit) {
    Text("${hoy.tickets.size} tickets · ${euros(hoy.total)}", style = MaterialTheme.typography.titleMedium)
    if (hoy.tickets.isEmpty()) Text("Hoy aún no hay tickets.")
    LazyColumn {
        items(hoy.tickets, key = { it.ventaId }) { t ->
            Column(Modifier.fillMaxWidth().clickable { alAbrir(t.ventaId) }.padding(vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text("${hora(t.ts)} · ${t.ticket}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(euros(t.total), style = MaterialTheme.typography.titleMedium)
                }
                Text("${t.donde} · ${pago(t.pago)}", style = MaterialTheme.typography.bodyMedium)
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun DetalleTicket(d: TicketDetalleDto) {
    Text("${hora(d.ts)} · ${d.donde}", style = MaterialTheme.typography.titleMedium)
    Text("Cobró ${d.cobradoPor} · ${pago(d.pago)}" + (d.aCuentaDe?.let { " · A cuenta: $it" } ?: ""))
    HorizontalDivider()
    LazyColumn {
        items(d.lineas) { l ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(
                    "${l.cantidad} × ${l.nombre}" + (if (l.formato != l.nombre) " (${l.formato})" else ""),
                    modifier = Modifier.weight(1f),
                )
                Text(if (l.invitacion) "Invitación" else euros(l.importe))
            }
        }
        item {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text("Total", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(euros(d.total), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
