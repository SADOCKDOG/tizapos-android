package es.laterraza.tpv.ui.core

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/**
 * Oscuro y fijo: con edge-to-edge la barra de navegación es transparente y sus botones casi no se
 * ven sobre pantallas blancas. En Android 16 (targetSdk 36) el sistema ignora `navigationBarColor`,
 * así que la app pinta ella misma la franja con este color.
 */
val ColorBarraNavegacion = Color(0xFF1C1B1F)

/**
 * La franja opaca bajo el contenido, del alto de la barra de navegación que quede sin consumir:
 * con el teclado abierto (o dentro de un `navigationBarsPadding`) mide 0 y no flota nada.
 * En una ventana propia (la hoja inferior) deja además los iconos de la barra en blanco.
 */
@Composable
fun BarraNavegacionOpaca(modifier: Modifier = Modifier) {
    val vista = LocalView.current
    if (!vista.isInEditMode) {
        SideEffect {
            val ventana = (vista.parent as? DialogWindowProvider)?.window ?: (vista.context as? Activity)?.window
            if (ventana != null) {
                // Una ventana propia no hereda el estilo de la actividad: se fija aquí.
                if (vista.parent is DialogWindowProvider) ventana.navigationBarColor = ColorBarraNavegacion.toArgb()
                WindowCompat.getInsetsController(ventana, vista).isAppearanceLightNavigationBars = false
            }
        }
    }
    // El fondo va antes del relleno: la franja es justo el relleno de la barra, sin contenido.
    Box(modifier.fillMaxWidth().background(ColorBarraNavegacion).navigationBarsPadding())
}
