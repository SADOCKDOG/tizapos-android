package es.laterraza.tpv.ui.core

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Colores de las mesas (especificación, §5.1). */
object ColoresSala {
    val libre = Color(0xFF8A8F98)
    val abierta = Color(0xFF1E6FD9)
    val precuenta = Color(0xFFE07B00)
    /** Algo lleva en espera más de lo que marca su pase. */
    val espera = Color(0xFFC62828)
    /** Una impresora que responde. */
    val lista = Color(0xFF2E7D32)
}

private val esquema = lightColorScheme(
    primary = ColoresSala.abierta,
    secondary = ColoresSala.precuenta,
)

/** Tema claro: la tablet está en la barra, con luz de día. */
@Composable
fun TemaTerraza(contenido: @Composable () -> Unit) {
    MaterialTheme(colorScheme = esquema, content = contenido)
}
