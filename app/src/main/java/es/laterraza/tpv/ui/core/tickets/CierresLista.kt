package es.laterraza.tpv.ui.core.tickets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/**
 * Los Z ya cerrados, del más reciente al más antiguo. Tocar una fila enseña su resumen; Reimprimir saca otra
 * copia, solo si [puedeReimprimir] (un camarero no reimprime un Z: no se le ofrece).
 */
@Composable
fun CierresLista(
    filas: List<FilaCierre>,
    detalle: DetalleCierre?,
    reimprimiendo: Boolean,
    alVer: (String) -> Unit,
    alReimprimir: (String) -> Unit,
    alCerrarDetalle: () -> Unit,
    puedeReimprimir: Boolean = true,
) {
    HorizontalDivider()
    if (filas.isEmpty()) {
        Text("Todavía no hay cierres de caja.", modifier = Modifier.padding(vertical = 24.dp))
    }
    LazyColumn {
        items(filas, key = { it.turnoId }) { f ->
            Row(
                Modifier.fillMaxWidth().clickable { alVer(f.turnoId) }.padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(f.z, fontWeight = FontWeight.Bold, modifier = Modifier.width(100.dp))
                Text(f.jornada, modifier = Modifier.weight(1f))
                Text(f.total, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(120.dp))
                Text(f.descuadre, modifier = Modifier.width(150.dp))
                if (puedeReimprimir) {
                    TextButton(onClick = { alReimprimir(f.turnoId) }, enabled = !reimprimiendo, modifier = Modifier.height(56.dp)) {
                        Text("Reimprimir")
                    }
                }
            }
            HorizontalDivider()
        }
    }
    if (detalle != null) {
        AlertDialog(
            onDismissRequest = alCerrarDetalle,
            title = { Text(detalle.titulo) },
            text = {
                // Un Z son unas treinta líneas: una columna con desplazamiento basta y las compone todas.
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    detalle.lineas.forEach { l ->
                        if (l.valor.isEmpty()) {
                            Text(l.etiqueta, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                        } else {
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text(l.etiqueta, modifier = Modifier.weight(1f))
                                Text(l.valor, textAlign = TextAlign.End)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (puedeReimprimir) {
                    TextButton(onClick = { alReimprimir(detalle.turnoId) }, enabled = !reimprimiendo) { Text("Reimprimir") }
                } else {
                    TextButton(onClick = alCerrarDetalle) { Text("Cerrar") }
                }
            },
            dismissButton = { if (puedeReimprimir) TextButton(onClick = alCerrarDetalle) { Text("Cerrar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
}
