package es.laterraza.tpv.ui.core.cobro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.venta.MAX_DIGITOS_OPERACION
import es.laterraza.tpv.domain.venta.normalizarNumeroOperacion
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

/** Más de esto no es un número de operación válido (20 dígitos y algún espacio): no se deja escribir más. */
private const val LIMITE_TEXTO_NUMERO = 30

/**
 * El número de operación del recibo del datáfono (spec §3): al cobrar con «Tarjeta (manual)», al saldar un fiado
 * con ella y en «Añadir nº» del cierre. [titulo] es «Tarjeta (manual) · 23,50 €» o el cobro que se completa.
 * [textoConfirmar] («Cobrar», «Guardar») solo se activa con un número válido: solo dígitos, de 1 a 20 (los espacios
 * se quitan); [alConfirmar] recibe el número ya normalizado. Con [alSinRecibo] sale «Sin recibo», que sigue sin
 * número. Bajo el campo va por qué no vale lo escrito o, si no, el [error] que haya.
 */
@Composable
fun DialogoNumeroOperacion(
    titulo: String,
    textoConfirmar: String,
    ocupado: Boolean,
    alConfirmar: (String) -> Unit,
    alCancelar: () -> Unit,
    alSinRecibo: (() -> Unit)? = null,
    error: String? = null,
) {
    var texto by remember { mutableStateOf("") }
    val numero = normalizarNumeroOperacion(texto)
    val malEscrito = texto.isNotBlank() && numero == null
    val bajoElCampo = if (malEscrito) "Solo números, hasta $MAX_DIGITOS_OPERACION cifras" else error
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it.take(LIMITE_TEXTO_NUMERO) },
                    label = { Text("Nº de operación del recibo") },
                    singleLine = true,
                    isError = bajoElCampo != null,
                    supportingText = bajoElCampo?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    textStyle = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { numero?.let(alConfirmar) }, enabled = !ocupado && numero != null) { Text(textoConfirmar) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                alSinRecibo?.let { TextButton(onClick = it, enabled = !ocupado) { Text("Sin recibo") } }
                TextButton(onClick = alCancelar) { Text("Cancelar") }
            }
        },
        modifier = Modifier.dialogoDeTablet(),
    )
}
