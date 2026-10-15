package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.carta.ErrorCampo

/** Crear el PIN (dos veces) o pedirlo. [ocupado]: se está verificando; el botón espera. */
@Composable
fun PinPantalla(
    crear: Boolean,
    errores: List<ErrorCampo>,
    ocupado: Boolean,
    alCrear: (String, String) -> Unit,
    alEntrar: (String) -> Unit,
) {
    // Al cambiar de paso (crear a pedir) los campos empiezan vacíos; si no, se conservan.
    var pin by remember(crear) { mutableStateOf("") }
    var repetido by remember(crear) { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(
            if (crear) "Crea el PIN del encargado (de 4 a 6 cifras)" else "PIN del encargado",
            style = MaterialTheme.typography.titleLarge,
        )
        val aceptar = {
            if (!ocupado) {
                if (crear) {
                    alCrear(pin, repetido) // si la validación falla, se corrige sin reescribir todo
                } else {
                    alEntrar(pin)
                    pin = "" // un PIN incorrecto se vuelve a escribir
                }
            }
        }
        // Al crear, Enter en el primero pasa al segundo; en el último, Enter acepta.
        CampoPin("PIN", pin, errores.firstOrNull { it.campo == "pin" }?.texto, alAceptar = if (crear) null else aceptar) { pin = it }
        if (crear) CampoPin("Repite el PIN", repetido, errores.firstOrNull { it.campo == "repetido" }?.texto, alAceptar = aceptar) { repetido = it }
        Button(enabled = !ocupado, onClick = aceptar) {
            Text(if (ocupado) "Comprobando…" else if (crear) "Crear PIN" else "Entrar")
        }
    }
}

@Composable
private fun CampoPin(etiqueta: String, valor: String, error: String?, alAceptar: (() -> Unit)?, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = { v -> alCambiar(v.filter { it.isDigit() }.take(6)) },
        label = { Text(etiqueta) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.NumberPassword,
            imeAction = if (alAceptar != null) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onDone = alAceptar?.let { { it() } }),
        modifier = Modifier.width(280.dp),
    )
}
