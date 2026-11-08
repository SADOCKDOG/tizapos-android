package es.laterraza.tpv.ui.core.avisos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.application.impresion.AvisoImpresora
import es.laterraza.tpv.application.impresion.Tono
import es.laterraza.tpv.ui.core.ColoresSala
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

private fun colorDe(t: Tono): Color = when (t) {
    Tono.BIEN -> ColoresSala.lista
    Tono.AVISO -> ColoresSala.precuenta
    Tono.MAL -> ColoresSala.espera
}

/** Un chip por impresora activa, para la barra superior. Tocarlo abre su estado. */
@Composable
fun ChipsImpresoras(vm: AvisosImpresionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    var abierta by rememberSaveable { mutableStateOf<String?>(null) }
    for (a in v.impresoras) {
        Surface(
            color = colorDe(a.tono),
            contentColor = Color.White,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.padding(horizontal = 4.dp).clickable { abierta = a.id },
        ) {
            Text(
                if (a.tono == Tono.BIEN) a.nombre else "${a.nombre} · ${a.texto}",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
    v.impresoras.firstOrNull { it.id == abierta }?.let { a ->
        DialogoImpresora(
            a,
            alCerrar = { abierta = null },
            alReintentar = {
                vm.reintentarAhora(a.id)
                abierta = null
            },
            alReimprimir = {
                vm.reimprimirFallidos(a.id)
                abierta = null
            },
        )
    }
}

@Composable
private fun DialogoImpresora(a: AvisoImpresora, alCerrar: () -> Unit, alReintentar: () -> Unit, alReimprimir: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(a.nombre) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Estado: ${a.texto}")
                Text("IP: ${a.ip}")
                a.ultimoError?.let { Text("Último error: $it") }
                Text("Pendientes: ${a.pendientes}")
                Text("Sin imprimir hoy: ${a.fallidos}")
            }
        },
        confirmButton = { TextButton(onClick = alReintentar) { Text("Reintentar ahora") } },
        dismissButton = {
            Row {
                if (a.fallidos > 0) TextButton(onClick = alReimprimir) { Text("Reimprimir") }
                TextButton(onClick = alCerrar) { Text("Cerrar") }
            }
        },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/** Una banda por impresora caída, debajo de la barra de la Sala. */
@Composable
fun BandaCaidas(vm: AvisosImpresionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    for (b in v.bandas) {
        Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
            Text(b, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}
