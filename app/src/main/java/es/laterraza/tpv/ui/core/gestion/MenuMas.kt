package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

internal data class OpcionMas(val texto: String, val habilitada: Boolean = true, val accion: () -> Unit)

/** «Más ▾»: lo que se usa de vez en cuando, para dejar el sitio a la lista. Elegir una opción cierra el menú. */
@Composable
internal fun MenuMas(opciones: List<OpcionMas>, modifier: Modifier = Modifier) {
    var abierto by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { abierto = true }, modifier = modifier) { Text("Más ▾") }
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }, modifier = Modifier.dialogoDeTablet()) {
            opciones.forEach { o ->
                DropdownMenuItem(
                    text = { Text(o.texto) },
                    enabled = o.habilitada,
                    onClick = {
                        abierto = false
                        o.accion()
                    },
                )
            }
        }
    }
}
