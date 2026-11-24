package es.laterraza.tpv.ui.core.cobro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet
import es.laterraza.tpv.ui.core.cuenta.CampoPinEncargado

/** «Tarjeta · 12,50 €»: el título de los diálogos del cobro con tarjeta integrado. */
internal fun tituloTarjeta(importe: Cents): String = "Tarjeta · ${importe.format()}"

/**
 * El cobro con el datáfono en curso (spec §4). No se cierra tocando fuera: solo «Cancelar», que pide al datáfono que
 * cancele; si dice que no, el diálogo sigue esperando el resultado.
 */
@Composable
fun DialogoEsperaTarjeta(importe: Cents, alCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(tituloTarjeta(importe)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Esperando al datáfono…", style = MaterialTheme.typography.titleMedium)
                Text("Pide al cliente que pase la tarjeta")
            }
        },
        confirmButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * No se sabe si el datáfono cobró (spec §5). Mientras está abierto, la pantalla consulta sola; «Comprobar ahora»
 * consulta ya y «Resolver a mano» lleva a [DialogoResolverTarjeta]. No se cierra tocando fuera.
 */
@Composable
fun DialogoTarjetaDesconocida(importe: Cents, comprobando: Boolean, alComprobar: () -> Unit, alResolverAMano: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(tituloTarjeta(importe)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("No sabemos si se ha cobrado.", style = MaterialTheme.typography.titleMedium)
                Text("Comprobando con el datáfono…")
            }
        },
        confirmButton = { TextButton(onClick = alResolverAMano) { Text("Resolver a mano") } },
        dismissButton = { TextButton(onClick = alComprobar, enabled = !comprobando) { Text("Comprobar ahora") } },
        modifier = Modifier.dialogoDeTablet(),
    )
}

/**
 * «Resolver a mano» (spec §5), igual en el cobro y en el aviso del cierre: pregunta si el datáfono cobró el
 * [importe]; «Sí se cobró» pide el número del recibo (con «Sin recibo») y «No se cobró» resuelve sin más. Si
 * [pidePin], o si llega un [errorPin] tras elegir, pide después el PIN del encargado. [alResolver] recibe si se cobró,
 * el número (null es «Sin recibo» o no aplica) y el PIN (null si no se pidió).
 */
@Composable
fun DialogoResolverTarjeta(
    importe: Cents,
    ocupado: Boolean,
    alResolver: (cobrado: Boolean, numero: String?, pin: String?) -> Unit,
    alCancelar: () -> Unit,
    pidePin: Boolean = false,
    errorPin: String? = null,
) {
    var pidiendoNumero by remember { mutableStateOf(false) }
    // Lo elegido, a la espera del PIN: (cobrado, número).
    var eleccion by remember { mutableStateOf<Pair<Boolean, String?>?>(null) }
    var conPin by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    LaunchedEffect(errorPin) {
        if (errorPin != null && eleccion != null) {
            conPin = true
            pin = ""
        }
    }

    fun elegir(cobrado: Boolean, numero: String?) {
        eleccion = cobrado to numero
        if (pidePin) conPin = true else alResolver(cobrado, numero, null)
    }

    val elegida = eleccion
    when {
        conPin && elegida != null -> AlertDialog(
            onDismissRequest = alCancelar,
            title = { Text("Hace falta el encargado") },
            text = { CampoPinEncargado(pin, errorPin) { pin = it } },
            confirmButton = {
                TextButton(
                    onClick = { alResolver(elegida.first, elegida.second, pin) },
                    enabled = !ocupado && pin.length >= ReglasPin.MINIMO,
                ) { Text("Resolver con el PIN") }
            },
            dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
            modifier = Modifier.dialogoDeTablet(),
        )
        pidiendoNumero -> DialogoNumeroOperacion(
            titulo = tituloTarjeta(importe),
            textoConfirmar = "Guardar",
            ocupado = ocupado,
            alConfirmar = { elegir(true, it) },
            alCancelar = alCancelar,
            alSinRecibo = { elegir(true, null) },
        )
        else -> AlertDialog(
            onDismissRequest = alCancelar,
            title = { Text(tituloTarjeta(importe)) },
            text = { Text("Mira el datáfono: ¿se cobró este importe?", style = MaterialTheme.typography.titleMedium) },
            confirmButton = { Button(onClick = { pidiendoNumero = true }, enabled = !ocupado) { Text("Sí se cobró") } },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = alCancelar) { Text("Cancelar") }
                    TextButton(onClick = { elegir(false, null) }, enabled = !ocupado) { Text("No se cobró") }
                }
            },
            modifier = Modifier.dialogoDeTablet(),
        )
    }
}
