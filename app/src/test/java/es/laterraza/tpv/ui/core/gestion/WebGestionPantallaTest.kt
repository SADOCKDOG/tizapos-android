package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.web.CLAVE_WEB
import es.laterraza.tpv.application.web.ConfigWeb
import es.laterraza.tpv.application.web.DireccionesWeb
import es.laterraza.tpv.application.web.FakeAlmacenConfigWeb
import es.laterraza.tpv.application.web.FakeCartero
import es.laterraza.tpv.application.web.OTRA_CLAVE_WEB
import es.laterraza.tpv.application.web.ResultadoEnvio
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val WEB = "https://www.ejemplo.es/carta/"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WebGestionPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { it.sesion.abrir() }
    private val almacen = FakeAlmacenConfigWeb()
    private val cartero = FakeCartero { e.reloj.ts }
    private val alcance = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher())
    private val tic = MutableStateFlow(0L)

    @After
    fun parar() = alcance.cancel()

    private fun vm(servicio: Boolean = true, app: Boolean = false): WebGestionViewModel {
        val casos = casosWeb(e, almacen, cartero, app)
        if (servicio) alcance.launch { casos.publicador.mantener { throw it } }
        return WebGestionViewModel(casos, tic)
    }

    private fun pantalla(servicio: Boolean = true, app: Boolean = false, letra: Float = 1f) {
        val vm = vm(servicio, app)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, letra)) { WebGestionPantalla(vm) }
        }
        compose.waitForIdle()
    }

    private fun activada() {
        almacen.claveGuardada = CLAVE_WEB
        almacen.flujo.value = ConfigWeb(true, WEB)
        almacen.ultimo = e.reloj.ts
    }

    private fun toca(texto: String) {
        compose.onNodeWithText(texto).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun seVe(texto: String) = compose.onNodeWithText(texto, substring = true).assertExists()
    private fun noSeVe(texto: String) = compose.onNodeWithText(texto, substring = true).assertDoesNotExist()
    private fun campo(texto: String) = compose.onNode(hasSetTextAction() and hasText(texto, substring = true))

    private fun todo(n: SemanticsNode = compose.onRoot(useUnmergedTree = true).fetchSemanticsNode()): String =
        n.config.toString() + n.children.joinToString { todo(it) }

    @Test
    fun `el camino entero, de apagada a enviando`() {
        pantalla()
        seVe("Apagada")
        seVe("Se verán 3 productos")
        seVe("3 están sin los alérgenos revisados")
        campo("Dirección").performTextInput("www.ejemplo.es/carta")
        campo("Clave").performTextInput(CLAVE_WEB.chunked(4).joinToString(" ").lowercase())
        seVe("28 de 28")
        assertFalse("con puntos mientras se escribe", "afal" in todo().lowercase())
        toca("Activar")
        seVe("Última carta enviada a las")
        seVe(WEB)
        assertEquals(CLAVE_WEB, almacen.claveGuardada)
        noSeVe("Clave")
        toca("Enviar ahora")
        seVe("La web tiene la carta al día")
        assertFalse(CLAVE_WEB in todo().uppercase())
    }

    @Test
    fun `la clave no queda en el estado guardado de la pantalla`() {
        val vm = vm()
        val giro = StateRestorationTester(compose)
        giro.setContent { WebGestionPantalla(vm) }
        campo("Dirección").performTextInput("www.ejemplo.es/carta")
        campo("Clave").performTextInput(CLAVE_WEB)
        giro.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        seVe("www.ejemplo.es/carta")
        seVe("0 de 28")
    }

    @Test
    fun `dice qué familias no se ven y cuántos faltan por revisar, contados en lo que sale`() {
        val c = e.catalogo.carta.value
        val oculta = Ejemplos.SECRETO.familiaId
        e.catalogo.carta.value = c.copy(
            familias = c.familias.map { if (it.id == oculta) it.copy(nombre = "Carnes", enWeb = false) else it.copy(nombre = "F" + it.nombre) },
            productos = c.productos.map { if (it.id == Ejemplos.CANA.id) it.copy(alergenosRevisados = true) else it },
        )
        val visibles = c.productos.count { it.familiaId != oculta }
        pantalla()
        seVe("No se ven estas familias: Carnes")
        seVe(if (visibles == 1) "Se verá 1 producto" else "Se verán $visibles productos")
        val sinRevisar = visibles - 1
        seVe(if (sinRevisar == 1) "1 está sin los alérgenos revisados" else "$sinRevisar están sin los alérgenos revisados")
    }

    @Test
    fun `dejar de enviar pide confirmar y dice qué verá el cliente`() {
        activada()
        pantalla()
        cartero.siempre = ResultadoEnvio.SinConexion
        toca("Dejar de enviar")
        seVe("la carta fija")
        compose.onNodeWithText("Seguir enviando").performClick()
        compose.waitForIdle()
        assertTrue(almacen.flujo.value.activa)
        toca("Dejar de enviar")
        compose.onNodeWithText("Sí, dejar de enviar").performClick()
        compose.waitForIdle()
        assertFalse(almacen.flujo.value.activa)
        seVe("la web todavía no lo sabe")
        seVe("No hay conexión con la web")
        toca("Avisar ahora")
        seVe("No se ha podido")
    }

    @Test
    fun `con la carta activada no se puede escribir otra dirección`() {
        activada()
        pantalla()
        assertTrue(compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty())
        seVe("Para cambiar de web, primero deja de enviar")
    }

    @Test
    fun `los 10 minutos se dicen aunque el servicio no corra`() {
        activada()
        pantalla(servicio = false)
        noSeVe("10 minutos")
        e.reloj.ts += 11 * 60_000
        tic.value++
        compose.waitForIdle()
        seVe("más de 10 minutos")
    }

    @Test
    fun `la clave que la web no acepta se puede escribir otra vez`() {
        activada()
        cartero.siempre = ResultadoEnvio.ClaveMala
        pantalla()
        seVe("La web no acepta la clave")
        campo("Clave").performTextInput("abcd")
        toca("Guardar la clave")
        seVe("has escrito 4")
    }

    @Test
    fun `otra web con la anterior sin avisar pide confirmar`() {
        almacen.claveGuardada = CLAVE_WEB
        almacen.flujo.value = ConfigWeb(false, "https://vieja.ejemplo.es/", apagadaPendiente = true)
        almacen.ultimo = e.reloj.ts
        cartero.siempre = ResultadoEnvio.SinConexion
        pantalla(app = false)
        campo("Dirección").performTextReplacement("https://nueva.ejemplo.es/")
        toca("Activar")
        assertEquals(1, compose.onAllNodesWithText("todavía no sabe", substring = true).fetchSemanticsNodes().size)
        compose.onNodeWithText("Activar la nueva").performClick()
        compose.waitForIdle()
        assertTrue(almacen.flujo.value.activa)
    }

    @Test
    fun `ver lo que escribo solo mientras se pide, y se apaga al irse la app y al guardar`() {
        activada()
        cartero.siempre = ResultadoEnvio.ClaveMala
        val ciclo = object : LifecycleOwner {
            val registro = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
            override val lifecycle: Lifecycle get() = registro
        }
        val vm = vm()
        compose.setContent { CompositionLocalProvider(LocalLifecycleOwner provides ciclo) { WebGestionPantalla(vm) } }
        compose.waitForIdle()
        fun seLee() = "SEGUNDAFALSA" in todo()
        campo("Clave").performTextInput(OTRA_CLAVE_WEB)
        assertFalse("apagado al entrar", seLee())
        toca("Ver lo que escribo")
        assertTrue(seLee())
        compose.onNodeWithText(OTRA_CLAVE_WEB).assertExists()
        toca("Ocultar lo que escribo")
        assertFalse(seLee())
        toca("Ver lo que escribo")
        compose.runOnUiThread { ciclo.registro.currentState = Lifecycle.State.STARTED }
        compose.runOnUiThread { ciclo.registro.currentState = Lifecycle.State.RESUMED }
        compose.waitForIdle()
        assertFalse("la app se ha ido a segundo plano", seLee())
        toca("Ver lo que escribo")
        assertTrue(seLee())
        // La web sigue sin aceptarla: el campo sigue ahí, vacío y tapado.
        toca("Guardar la clave")
        assertEquals(OTRA_CLAVE_WEB, almacen.claveGuardada)
        assertFalse(seLee())
        seVe("0 de 28")
        compose.onNodeWithText("Ver lo que escribo").assertExists()
    }

    @Test
    fun `a una web que nunca ha recibido nada no se le insiste`() {
        almacen.claveGuardada = CLAVE_WEB
        almacen.flujo.value = ConfigWeb(false, WEB, apagadaPendiente = true)
        cartero.siempre = ResultadoEnvio.NoEsLaWeb
        pantalla()
        noSeVe("Avisar ahora")
        noSeVe("todavía no lo sabe")
        seVe("Puedes poner otra dirección")
        campo("Dirección").performTextReplacement("https://nueva.ejemplo.es/")
        toca("Activar")
        assertEquals(ConfigWeb(true, "https://nueva.ejemplo.es/"), almacen.flujo.value)
    }

    @Test
    fun `dejar de enviar se puede tocar mientras se espera a la web`() {
        activada()
        pantalla()
        cartero.colgado = CompletableDeferred()
        toca("Enviar ahora")
        compose.onNodeWithText("Esperando a la web…").assertIsNotEnabled()
        toca("Dejar de enviar")
        compose.onNodeWithText("Sí, dejar de enviar").performClick()
        compose.waitForIdle()
        assertFalse(almacen.flujo.value.activa)
    }

    @Test
    fun `en la app de pruebas explica qué se puede`() {
        pantalla(app = true)
        compose.onNodeWithText(DireccionesWeb.SOLO_LOCAL, substring = true).assertExists()
    }

    @Test
    @Config(qualifiers = "w600dp-h400dp")
    fun `con la letra grande se llega al último botón`() {
        pantalla(letra = 2f)
        compose.onNodeWithText("Activar").performScrollTo().assertIsDisplayed()
    }
}
