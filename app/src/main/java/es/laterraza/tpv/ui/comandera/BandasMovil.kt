package es.laterraza.tpv.ui.comandera

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.application.impresion.Tono
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.data.lan.ImpresoraLanDto

@Composable
private fun Banda(texto: String, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = modifier.fillMaxWidth()) {
        Text(texto, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

/** Hay una versión nueva en la caja: solo en la Sala; al tocarla empieza a actualizar (spec de la entrega 5, §5.2). */
@Composable
fun BandaActualizacion(alPulsar: () -> Unit, activa: Boolean = true) {
    // Con un envío en camino no se actualiza: Android cerraría la app a medias (spec §5.3.1).
    if (activa) Banda("Hay una versión nueva: toca para actualizar", Modifier.clickable(onClick = alPulsar))
    else Banda("Hay una versión nueva: espera a que acabe el envío")
}

/** La conexión con la caja: con conexión, nada (spec de la entrega 4, §6). */
@Composable
fun BandaConexion(estado: EstadoConexion) {
    when (estado) {
        EstadoConexion.CONECTADO -> Unit
        EstadoConexion.BUSCANDO -> Banda("Buscando la caja…")
        EstadoConexion.SIN_CONEXION -> Banda("Sin conexión con la caja. Lo que añadas se guarda en el móvil")
    }
}

/**
 * «Cocina: sin papel · 2 sin imprimir». El estado es el mismo texto que el chip de la tablet, salvo si hay
 * una avería: a los 2 minutos sin papel el chip dice «Sin respuesta», y quien va a cambiar el rollo es el camarero.
 */
private fun ImpresoraLanDto.textoBanda(): String {
    val estado = (averia ?: texto).lowercase()
    val suma = if (fallidos > 0 && "sin imprimir" !in estado) " · $fallidos sin imprimir" else ""
    return "$nombre: $estado$suma"
}

/**
 * Una fila por impresora con problema; con todo bien, nada (spec de la entrega 4, §5). Solo informa:
 * reintentar y reimprimir se hacen en la caja. El detalle sigue abierto aunque la impresora se
 * arregle mientras se lee, y no vuelve a abrirse solo si cae otra vez.
 */
@Composable
fun BandaImpresoras(lista: List<ImpresoraLanDto>) {
    var abierta by rememberSaveable { mutableStateOf<String?>(null) }
    lista.filter { it.tono != Tono.BIEN.name }.forEach { i ->
        Banda(i.textoBanda(), Modifier.clickable { abierta = i.nombre })
    }
    lista.firstOrNull { it.nombre == abierta }?.let { i ->
        AlertDialog(
            onDismissRequest = { abierta = null },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(i.textoBanda())
                    Text("Pendientes: ${i.pendientes}")
                    Text("Avisa en la caja para reimprimir")
                }
            },
            confirmButton = { TextButton(onClick = { abierta = null }) { Text("Cerrar") } },
        )
    }
}
