package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Con un teclado flotante (que no cambia los insets) la pantalla se desplaza para llegar al último control. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PinPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    @Test
    fun `en una pantalla baja, Crear PIN se alcanza desplazando y se puede pulsar`() {
        var creados: Pair<String, String>? = null
        compose.setContent {
            Box(Modifier.height(400.dp)) {
                PinPantalla(crear = true, errores = emptyList(), ocupado = false, alCrear = { a, b -> creados = a to b }, alEntrar = {})
            }
        }
        compose.onNodeWithText("PIN").performTextInput("1234")
        compose.onNodeWithText("Repite el PIN").performScrollTo().performTextInput("1234")
        compose.onNodeWithText("Crear PIN").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("1234" to "1234", creados)
    }

    @Test
    fun `al pedir el PIN, Entrar se alcanza desplazando y se puede pulsar`() {
        var entrado: String? = null
        compose.setContent {
            Box(Modifier.height(400.dp)) {
                PinPantalla(crear = false, errores = emptyList(), ocupado = false, alCrear = { _, _ -> }, alEntrar = { entrado = it })
            }
        }
        compose.onNodeWithText("PIN").performTextInput("4321")
        compose.onNodeWithText("Entrar").performScrollTo().performClick()
        assertEquals("4321", entrado)
    }
}
