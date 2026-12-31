package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.carta.BorradorPlato

/**
 * «Fuera de carta» en la ficha del producto. La marca se guarda con la ficha; «Ofrecer hoy» y «Dejar de ofrecer» valen
 * al momento, y por eso solo salen si el producto ya está guardado como fuera de carta.
 */
@Composable
internal fun FueraDeCarta(b: BorradorPlato, activo: Boolean, v: VistaCartaGestion, vm: CartaGestionViewModel) {
    val marcado = b.fueraDeCarta == true
    Casilla("Fuera de carta", marcado) { vm.cambiarBorrador(b.copy(fueraDeCarta = it)) }
    val id = b.id
    when {
        !marcado || !activo -> Unit
        id == null || !v.sePuedeOfrecer -> Text("Guarda el producto para poder ofrecerlo hoy", style = MaterialTheme.typography.bodySmall)
        else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            // El nombre es el guardado: el de la ficha puede estar a medio cambiar y va al Registro.
            val nombre = v.original?.nombre ?: b.nombre
            if (id in v.ofrecidos) {
                OutlinedButton(onClick = { vm.dejarDeOfrecer(id, nombre) }) { Text("Dejar de ofrecer") }
                Text("Se ofrece hasta las 6:00", style = MaterialTheme.typography.bodySmall)
            } else {
                OutlinedButton(onClick = { vm.ofrecerHoy(id, nombre) }) { Text("Ofrecer hoy") }
            }
        }
    }
}

/** Una marca con su texto; se cambia tocando cualquiera de los dos. */
@Composable
internal fun Casilla(texto: String, marcada: Boolean, alCambiar: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(marcada, role = Role.Checkbox, onValueChange = alCambiar),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(marcada, onCheckedChange = null)
        Text(texto)
    }
}
