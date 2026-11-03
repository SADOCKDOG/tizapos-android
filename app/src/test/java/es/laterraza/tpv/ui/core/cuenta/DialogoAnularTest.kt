package es.laterraza.tpv.ui.core.cuenta

import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class DialogoAnularTest {

    @get:Rule(order = 0)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val aviso = "No se han podido cargar los motivos: cierra y vuelve a abrir la mesa."

    @Test
    fun `con motivos, elegir uno habilita Anular y lo entrega`() {
        var recibido: String? = null
        compose.setContent {
            DialogoAnular("Anular línea", Ejemplos.MOTIVOS, pidePin = false, errorPin = null, alAnular = { m, _, _ -> recibido = m }, alCancelar = {})
        }
        compose.onNodeWithText(aviso).assertDoesNotExist()
        compose.onNodeWithText("Anular", substring = false).assertIsNotEnabled()
        compose.onNodeWithText(Ejemplos.ROTURA.texto).performClick()
        compose.onNodeWithText("Anular", substring = false).assertIsEnabled()
        compose.onNodeWithText("Anular", substring = false).performClick()
        assertEquals(Ejemplos.ROTURA.id, recibido)
    }

    @Test
    fun `sin motivos explica por qué no se puede anular`() {
        compose.setContent {
            DialogoAnular("Anular línea", emptyList(), pidePin = false, errorPin = null, alAnular = { _, _, _ -> }, alCancelar = {})
        }
        compose.onNodeWithText(aviso).assertExists()
        compose.onNodeWithText("Anular", substring = false).assertIsNotEnabled()
    }
}
