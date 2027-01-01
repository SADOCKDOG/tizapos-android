package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class ImpresorasGestionPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    @Test
    fun `tocar «Tiene cajón» lo marca, y la fila es un solo control`() {
        val e = Escenario().apply { sesion.abrir() }
        val vm = ImpresorasGestionViewModel(casosGestion(e))
        compose.setContent { ImpresorasGestionPantalla(vm) }
        vm.nueva()
        compose.waitForIdle()
        val fila = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox) and hasText("Tiene cajón")
        compose.onNode(fila).assertIsOff()
        compose.onNodeWithText("Tiene cajón").performScrollTo().performClick()
        compose.onNode(fila).assertIsOn()
        assertTrue(vm.estado.value.ficha!!.borrador.tieneCajon)
    }
}
