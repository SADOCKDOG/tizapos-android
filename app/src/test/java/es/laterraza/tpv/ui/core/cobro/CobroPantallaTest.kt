package es.laterraza.tpv.ui.core.cobro

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.CasosDeCaja
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El cobro de la tablet con un camarero sin permiso para cobrar: pide el PIN del encargado al pulsar Cobrar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class CobroPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario(quien = QuienCambiable(Ejemplos.CAMARERO_TABLET)).also {
        it.almacenPin.pin = "4321"
        runBlocking { it.abrirCaja(); it.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0") }
    }
    private val vm by lazy { CobroViewModel(e.cuentas, e.cobrar) }
    private var cobrada: String? = null

    private fun pantalla() {
        val cuentaId = runBlocking {
            var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
            c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
            e.enviar(c.id, c.version).id
        }
        val caja = CajaViewModel(CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno))
        compose.setContent { CobroPantalla(vm, caja, cuentaId, alVolver = {}, alCobrado = { cobrada = it }) }
        compose.waitForIdle()
    }

    @Test
    fun `cobrar como camarero con el interruptor apagado pide el PIN del encargado`() {
        pantalla()
        compose.onNodeWithText("Exacto").performClick()
        compose.onNodeWithText("Cobrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("PIN del encargado").assertExists()
        assertNull(cobrada)
        compose.onNodeWithText("PIN del encargado").performTextInput("4321")
        compose.onNodeWithText("Cobrar con el PIN").performClick()
        compose.waitForIdle()
        assertTrue(cobrada != null)
        assertEquals(1, e.ventas.ventas.size)
    }
}
