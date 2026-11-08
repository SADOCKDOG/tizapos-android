package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Gestión › Personal: el estado de cada ficha, el alta rápida de temporales y el cambio de fechas. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h1600dp")
class PersonalGestionPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { it.sesion.abrir() }

    // Ejemplos.T0 es el jueves 9 de octubre de 2025: la jornada en curso.
    private val hoy = LocalDate.of(2025, 10, 9)

    private fun pantalla(): PersonalGestionViewModel {
        val vm = PersonalGestionViewModel(e.personal)
        compose.setContent { PersonalGestionPantalla(vm) }
        compose.waitForIdle()
        return vm
    }

    private fun altas() = runBlocking {
        e.personal.alta("Ana", "1234", "1234", desde = hoy.minusDays(30), hasta = hoy.minusDays(8))
        e.personal.alta("Berta", "1234", "1234")
        e.personal.alta("Carla", "1234", "1234", hasta = LocalDate.of(2025, 10, 12))
        e.personal.alta("Diana", "1234", "1234", desde = LocalDate.of(2025, 10, 20))
    }

    @Test
    fun `cada ficha muestra su estado`() {
        altas()
        pantalla()
        compose.onNodeWithText("Vencido el 01/10").assertExists()
        compose.onNodeWithText("Indefinido").assertExists()
        compose.onNodeWithText("Hasta el 12/10").assertExists()
        compose.onNodeWithText("Desde el 20/10").assertExists()
    }

    @Test
    fun `el encargado no ofrece cambiar fechas y los camareros sí`() {
        altas()
        pantalla()
        compose.onAllNodesWithText("Cambiar fechas").assertCountEquals(4)
    }

    @Test
    fun `el interruptor oculta los vencidos`() {
        altas()
        pantalla()
        compose.onNodeWithText("Ocultar vencidos").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Vencido el 01/10").assertDoesNotExist()
        compose.onNodeWithText("Hasta el 12/10").assertExists()
    }

    @Test
    fun `el alta ofrece Desde y los atajos de Hasta`() {
        val vm = pantalla()
        compose.onNodeWithText("Añadir empleado").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Desde: 09/10/2025").assertExists()
        compose.onNodeWithText("Hasta: Indefinido").assertExists()
        compose.onNodeWithText("Indefinido").assertExists()
        compose.onNodeWithText("Elegir fecha").assertExists()
        compose.onNodeWithText("Fin de semana").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Hasta: 12/10/2025").assertExists()
        compose.onNodeWithText("Solo hoy").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Hasta: 09/10/2025").assertExists()
        assertEquals(hoy, vm.estado.value.ficha!!.hasta)
    }

    @Test
    fun `con Hasta anterior a Desde aparece el mensaje y no se guarda`() {
        val vm = pantalla()
        compose.onNodeWithText("Añadir empleado").performClick()
        compose.waitForIdle()
        vm.elegirHasta(hoy.minusDays(1))
        vm.cambiar(vm.estado.value.ficha!!.copy(nombre = "Paco", pin = "1234", repetido = "1234"))
        compose.waitForIdle()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("«Hasta» no puede ser anterior a «Desde»").assertExists()
        assertEquals(listOf("Encargado"), vm.estado.value.empleados.map { it.nombre })
    }

    @Test
    fun `cambiar fechas de una ficha las guarda`() {
        runBlocking { e.personal.alta("Berta", "1234", "1234") }
        val vm = pantalla()
        compose.onNodeWithText("Cambiar fechas").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Fechas de Berta").assertExists()
        compose.onNodeWithText("Desde: 09/10/2025").assertExists()
        compose.onNodeWithText("Solo hoy").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        assertEquals(hoy, vm.estado.value.empleados.single { it.nombre == "Berta" }.validoHasta)
        compose.onNodeWithText("Hasta el 09/10").assertExists()
    }
}
