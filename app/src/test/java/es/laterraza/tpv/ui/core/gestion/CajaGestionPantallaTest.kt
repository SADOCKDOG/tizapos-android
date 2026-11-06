package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gestión › Caja: los dos campos con su Guardar, y el error en el campo si el valor no vale. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CajaGestionPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { it.sesion.abrir() }

    private fun pantalla() {
        val vm = CajaGestionViewModel(casosGestion(e))
        compose.setContent { CajaGestionPantalla(vm) }
        compose.waitForIdle()
    }

    @Test
    fun `enseña el fondo, la hora de inicio por defecto y un Guardar para cada uno`() {
        pantalla()
        compose.onNodeWithText("Fondo fijo").assertExists()
        compose.onNodeWithText("Hora de inicio de jornada").assertExists()
        compose.onNodeWithText("06:00").assertExists()
        compose.onAllNodesWithText("Guardar").assertCountEquals(2)
    }

    @Test
    fun `una hora no válida da error en el campo y no guarda`() {
        pantalla()
        compose.onNodeWithText("06:00").performTextClearance()
        compose.onNodeWithText("Hora de inicio de jornada").performTextInput("25:99")
        compose.onAllNodesWithText("Guardar")[1].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Escribe la hora como HH:mm, por ejemplo 06:00").assertExists()
        assertNull(runBlocking { e.ajustes.valor(Ajuste.INICIO_JORNADA) })
    }

    @Test
    fun `un fondo en euros se guarda en céntimos`() {
        pantalla()
        compose.onNodeWithText("Fondo fijo").performTextInput("150,50")
        compose.onAllNodesWithText("Guardar")[0].performClick()
        compose.waitForIdle()
        assertEquals("15050", runBlocking { e.ajustes.valor(Ajuste.FONDO_FIJO_CENTS) })
    }
}
