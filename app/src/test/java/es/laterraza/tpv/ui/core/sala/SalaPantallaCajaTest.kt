package es.laterraza.tpv.ui.core.sala

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.gestion.ConsultarEmisor
import es.laterraza.tpv.application.lan.EstadoServidor
import es.laterraza.tpv.application.pantalla.ExtrasCaja
import es.laterraza.tpv.application.pantalla.PuertoSalaLocal
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.avisos.AvisosImpresionViewModel
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.CasosDeCaja
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El botón Caja de la Sala de la tablet y el cajón con motivo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SalaPantallaCajaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { it.almacenPin.pin = "1234" }

    private fun pantalla() {
        val sala = SalaViewModel(
            PuertoSalaLocal(e.catalogo, e.cuentas, e.abrirMesa, e.abrirBarra),
            ExtrasCaja(ConsultarEmisor(e.emisores), e.abrirCajon, e.trabajos),
        )
        val caja = CajaViewModel(CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno))
        val impresion = AvisosImpresionViewModel(
            e.salud, e.impresoras, e.ajustes, e.catalogo, e.trabajos, e.sinImprimir,
            {}, e.reimprimirFallido, flowOf(e.reloj.ahora()), e.reloj,
        )
        compose.setContent {
            SalaPantalla(
                sala, caja, impresion, MutableStateFlow<EstadoServidor>(EstadoServidor.Parado), e.reloj,
                alAbrirCuenta = {}, alTickets = {}, alGestion = {}, alDatosFiscales = {}, alSalir = {},
            )
        }
    }

    @Test
    fun `el botón Caja enseña la caja cerrada y abrirla la deja abierta`() {
        pantalla()
        compose.onNodeWithText("Caja").performClick()
        compose.onNodeWithText("Caja cerrada").assertExists()
        compose.onNodeWithText("Abrir caja").performClick()
        compose.onNodeWithText("Importe en caja (€)").performTextInput("100")
        compose.onNodeWithText("Abrir").performClick()
        compose.waitForIdle()
        assertNotNull(runBlocking { e.turnos.abierto() })
        compose.onNodeWithText("Importe en caja (€)").assertDoesNotExist()
    }

    @Test
    fun `con la caja abierta el botón Caja ofrece las acciones`() {
        runBlocking { e.abrirCaja(Cents.of(150)) }
        pantalla()
        compose.onNodeWithText("Caja").performClick()
        compose.onNodeWithText("Movimiento de caja").assertExists()
        compose.onNodeWithText("Informe X").assertExists()
        compose.onNodeWithText("Cerrar caja").assertExists()
    }

    @Test
    fun `Cerrar caja abre el cierre por pasos y volver no cierra el turno`() {
        runBlocking { e.abrirCaja(Cents.of(150)) }
        pantalla()
        compose.onNodeWithText("Caja").performClick()
        compose.onNodeWithText("Cerrar caja").performClick()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
        compose.onNodeWithText("Volver").performClick()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertDoesNotExist()
        assertNotNull(runBlocking { e.turnos.abierto() })
        assertNull(runBlocking { e.turnos.abierto() }?.cerrado)
    }

    @Test
    fun `con la caja cerrada Abrir cajón ofrece abrirla en vez de pedir el PIN`() {
        pantalla()
        compose.onNodeWithText("Abrir cajón").performClick()
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText("La caja está cerrada: ábrela para abrir el cajón").assertExists()
        compose.onNodeWithText("Abrir caja").performClick()
        compose.onNodeWithText("Importe en caja (€)").assertExists()
        assertEquals(0, e.trabajos.flujo.value.size)
    }

    @Test
    fun `con la caja abierta Abrir cajón pide motivo y PIN`() {
        runBlocking { e.abrirCaja(Cents.of(150)) }
        pantalla()
        compose.onNodeWithText("Abrir cajón").performClick()
        compose.onNodeWithText("Motivo").assertExists()
        compose.onNodeWithText("PIN del encargado").assertExists()
    }
}
