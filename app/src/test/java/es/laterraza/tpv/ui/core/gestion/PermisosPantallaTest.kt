package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gestión › Permisos: los interruptores de los camareros y los minutos de la sesión de la tablet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PermisosPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { it.sesion.abrir() }

    private fun pantalla() {
        val vm = GestionViewModel(casosGestion(e))
        compose.setContent { PermisosPantalla(vm) }
        compose.waitForIdle()
    }

    @Test
    fun `enseña los dos interruptores nuevos y los minutos de la sesión de la tablet`() {
        pantalla()
        compose.onNodeWithText("Los camareros pueden cobrar").assertExists()
        compose.onNodeWithText("Los camareros pueden abrir el cajón sin cobrar").assertExists()
        compose.onNodeWithText("Cerrar la sesión de la tablet tras").assertExists()
        // Una fila de minutos para Gestión y otra para la tablet.
        listOf("2 min", "5 min", "10 min", "15 min", "30 min").forEach { compose.onAllNodesWithText(it).assertCountEquals(2) }
    }

    @Test
    fun `sin valor guardado los camareros cobran y abren el cajón`() {
        pantalla()
        assertNull(runBlocking { e.ajustes.valor(Ajuste.CAMAREROS_COBRAN) })
        assertNull(runBlocking { e.ajustes.valor(Ajuste.CAMAREROS_ABREN_CAJON) })
    }

    @Test
    fun `apagar cobrar y cajón lo guarda y lo apunta en el Registro`() {
        pantalla()
        // Los conmutadores, en orden: agotado, cobrar y cajón.
        val interruptores = compose.onAllNodes(androidx.compose.ui.test.isToggleable())
        interruptores[1].performClick()
        interruptores[2].performClick()
        compose.waitForIdle()
        assertEquals("0", runBlocking { e.ajustes.valor(Ajuste.CAMAREROS_COBRAN) })
        assertEquals("0", runBlocking { e.ajustes.valor(Ajuste.CAMAREROS_ABREN_CAJON) })
        val claves = e.auditoria.eventos.filter { it.tipo == TipoEvento.AJUSTE_CAMBIADO }.map { it.entidadId }
        assertEquals(setOf(Ajuste.CAMAREROS_COBRAN, Ajuste.CAMAREROS_ABREN_CAJON), claves.toSet())
    }

    @Test
    fun `elegir los minutos de la tablet los guarda y la sesión abierta los usa`() {
        e.almacenPin.pin = "4321"
        runBlocking { e.sesionTablet.entrar("emp-encargado", "4321") }
        pantalla()
        compose.onAllNodesWithText("2 min")[1].performClick()
        compose.waitForIdle()
        assertEquals("2", runBlocking { e.ajustes.valor(Ajuste.MINUTOS_SESION_TABLET) })
        assertNull(runBlocking { e.ajustes.valor(Ajuste.CIERRE_GESTION_MIN) }) // la otra fila no se toca
        e.reloj.ts += 3 * 60_000
        runBlocking { e.sesionTablet.comprobar() }
        assertNull(e.sesionTablet.operador.value)
        assertNotNull(e.auditoria.eventos.firstOrNull { it.entidadId == Ajuste.MINUTOS_SESION_TABLET })
    }
}
