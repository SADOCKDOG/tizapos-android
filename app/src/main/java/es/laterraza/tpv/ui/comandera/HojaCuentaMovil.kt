package es.laterraza.tpv.ui.comandera

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.ui.core.BarraNavegacionOpaca
import es.laterraza.tpv.ui.core.cuenta.IconoAlergenos
import es.laterraza.tpv.ui.core.cuenta.VistaCuenta

/**
 * La hoja con la cuenta entera: una cabecera fija con la espera, el menú de la cuenta y marchar lo
 * que espera, y debajo las líneas (las del borrador se corrigen aquí; las demás abren su diálogo).
 * Con [bloqueadas] (una orden en camino o sin red) no se lanza ninguna orden.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HojaCuentaMovil(
    v: VistaCuenta,
    cuenta: Cuenta,
    avisos: SnackbarHostState,
    bloqueadas: Boolean,
    ocupado: Boolean,
    alMarchar: (paseId: String) -> Unit,
    alTocarEnviada: (LineaCuenta) -> Unit,
    alCambiarCantidad: (lineaId: String, cantidad: Int) -> Unit,
    alNota: (lineaId: String) -> Unit,
    alQuitar: (lineaId: String) -> Unit,
    alPrecuenta: () -> Unit,
    alAnularCuenta: () -> Unit,
    alCerrar: () -> Unit,
) {
    // La hoja vive en su ventana: no hereda la franja de la actividad. Sin relleno propio de la barra
    // (contentWindowInsets a 0), la franja opaca va al pie y las líneas quedan por encima de ella.
    // Los avisos se superponen arriba, sobre la cabecera: la ventana de la hoja tapa el Scaffold de debajo y
    // el pie de la hoja puede quedar fuera de pantalla si está a media altura; la parte alta se ve siempre.
    ModalBottomSheet(onDismissRequest = alCerrar, contentWindowInsets = { WindowInsets(0, 0, 0, 0) }) {
        Box {
            Column {
                // La cabecera no se desplaza: la espera, el menú de la cuenta y marchar siempre a mano.
                if (ocupado) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("progreso-hoja"))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    MenuCuenta(
                        activo = !bloqueadas,
                        hayQueCobrar = v.hayQueCobrar,
                        viva = cuenta.estado.viva,
                        alPrecuenta = alPrecuenta,
                        alAnularCuenta = alAnularCuenta,
                    )
                }
                v.pasesEnEspera.forEach { pase ->
                    OutlinedButton(
                        onClick = { alMarchar(pase.id) },
                        enabled = !bloqueadas,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    ) { Text("Marchar ${pase.nombre}") }
                }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(cuenta.lineas, key = { it.id }) { l ->
                        if (l.esDelBorrador()) {
                            FilaLineaMovil(
                                l,
                                rechazo = v.rechazos[l.id],
                                alMenos = { if (l.cantidad > 1) alCambiarCantidad(l.id, l.cantidad - 1) },
                                alMas = { alCambiarCantidad(l.id, l.cantidad + 1) },
                                alNota = { alNota(l.id) },
                                alQuitar = { alQuitar(l.id) },
                            )
                        } else if (l.estado == EstadoLinea.PENDIENTE) {
                            FilaLineaEnLaCaja(l, conAlergenos = v.alergenosDe(l).isNotEmpty())
                        } else {
                            FilaLineaEnviada(l, conAlergenos = v.alergenosDe(l).isNotEmpty(), alTocar = { alTocarEnviada(l) })
                        }
                        HorizontalDivider()
                    }
                }
                Spacer(Modifier.height(24.dp))
                BarraNavegacionOpaca()
            }
            SnackbarHost(avisos, Modifier.align(Alignment.TopCenter))
        }
    }
}

/** «⋮ Cuenta»: precuenta y anular la cuenta entera. Cobrar no existe en el móvil. */
@Composable
private fun MenuCuenta(activo: Boolean, hayQueCobrar: Boolean, viva: Boolean, alPrecuenta: () -> Unit, alAnularCuenta: () -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
        TextButton(onClick = { abierto = true }, enabled = activo) { Text("⋮ Cuenta") }
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            DropdownMenuItem(
                text = { Text("Precuenta") },
                enabled = activo && hayQueCobrar,
                onClick = {
                    abierto = false
                    alPrecuenta()
                },
            )
            DropdownMenuItem(
                text = { Text("Anular cuenta") },
                enabled = activo && viva,
                onClick = {
                    abierto = false
                    alAnularCuenta()
                },
            )
        }
    }
}

/** Una línea del borrador de este móvil: se corrige aquí sin mandar nada a la caja. */
@Composable
private fun FilaLineaMovil(l: LineaCuenta, rechazo: String?, alMenos: () -> Unit, alMas: () -> Unit, alNota: () -> Unit, alQuitar: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(textoLinea(l), style = MaterialTheme.typography.titleMedium)
        l.nota?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Text(textoEstado(l.estado), style = MaterialTheme.typography.bodySmall)
        rechazo?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = alMenos) { Text("−") }
            OutlinedButton(onClick = alMas) { Text("+") }
            TextButton(onClick = alNota) { Text("Nota") }
            TextButton(onClick = alQuitar) { Text("Quitar") }
        }
    }
}

/**
 * Una línea pedida en la caja que aún no se ha enviado: el móvil no puede cambiarla ni anotarla
 * (la caja la rechazaría), así que sale de solo lectura.
 */
@Composable
private fun FilaLineaEnLaCaja(l: LineaCuenta, conAlergenos: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(textoLinea(l), style = MaterialTheme.typography.titleMedium)
            if (conAlergenos) IconoAlergenos()
        }
        Text(
            listOfNotNull("Sin enviar (en la caja)", l.nota).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Una línea ya en la caja (enviada o pedida allí): al tocarla se abre su diálogo. */
@Composable
private fun FilaLineaEnviada(l: LineaCuenta, conAlergenos: Boolean, alTocar: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = alTocar).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                textoLinea(l),
                style = MaterialTheme.typography.titleMedium,
                textDecoration = if (l.viva) null else TextDecoration.LineThrough,
            )
            if (conAlergenos) IconoAlergenos()
        }
        val detalle = listOfNotNull(
            textoEstado(l.estado),
            l.nota,
            if (l.esInvitacion) "Invitación: ${l.motivoInvitacion}" else null,
        )
        Text(
            detalle.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun textoLinea(l: LineaCuenta): String =
    "${l.cantidad} × ${l.nombre}" + (if (l.nombreFormato != l.nombre) " (${l.nombreFormato})" else "")

private fun textoEstado(e: EstadoLinea): String = when (e) {
    EstadoLinea.PENDIENTE -> "Sin enviar"
    EstadoLinea.EN_ESPERA -> "En espera"
    EstadoLinea.MARCHADA -> "Marchado"
    EstadoLinea.SERVIDA -> "Servido"
    EstadoLinea.ANULADA -> "Anulado"
}
