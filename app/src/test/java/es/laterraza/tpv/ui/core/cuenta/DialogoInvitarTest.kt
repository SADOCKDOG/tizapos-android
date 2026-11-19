package es.laterraza.tpv.ui.core.cuenta

import android.app.Application
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DialogoInvitarTest {

    @get:Rule(order = 0)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val linea = Ejemplos.linea(Ejemplos.CANA)

    @Test
    fun `sin pedir PIN no enseña el campo e invita con pin nulo`() {
        var recibido: Pair<String, String?>? = null
        compose.setContent {
            DialogoInvitar(linea, pidePin = false, errorPin = null, alInvitar = { m, p -> recibido = m to p }, alCancelar = {})
        }
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText("Motivo").performTextInput("Cumpleaños")
        compose.onNodeWithText("Invitar").performClick()
        assertEquals("Cumpleaños" to null, recibido)
    }

    @Test
    fun `pidiendo PIN lo pide y lo entrega`() {
        var recibido: Pair<String, String?>? = null
        compose.setContent {
            DialogoInvitar(linea, pidePin = true, errorPin = null, alInvitar = { m, p -> recibido = m to p }, alCancelar = {})
        }
        compose.onNodeWithText("PIN del encargado").performTextInput("1234")
        // Sin motivo no se invita: el botón espera a que se escriba.
        compose.onNodeWithText("Invitar").assertIsNotEnabled()
        compose.onNodeWithText("Motivo").performTextInput("Cumpleaños")
        compose.onNodeWithText("Invitar").performClick()
        assertEquals("Cumpleaños" to "1234", recibido)
    }
}
