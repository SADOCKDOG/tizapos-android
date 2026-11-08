package es.laterraza.tpv.ui.core.tickets

import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.ticket.ConsultarTickets
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** La pestaña Cierres de Tickets: una fila por Z, su resumen al tocarla y Reimprimir. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CierresListaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { it.almacenPin.pin = "1234" }
    private val vm by lazy {
        TicketsViewModel(
            ConsultarTickets(e.ventas, e.cuentas, e.catalogo, e.reloj), ZoneOffset.UTC,
            e.reimprimir, e.sinImprimir, e.reimprimirFallido, e.turnos, e.reimprimirCierre,
        )
    }

    private fun pantalla(puedeReimprimir: Boolean = true) {
        runBlocking {
            e.abrirCaja(Cents.of(10))
            e.reloj.ts += 3_600_000
            e.cerrarTurno("1234", Recuento.deTotal(Cents.of(8)), MotivoDescuadre.ERROR_AL_CONTAR, null)
        }
        vm.ver(Filtro.CIERRES)
        compose.setContent {
            val v = vm.estado.collectAsState().value
            CierresLista(v.cierres, v.detalle, false, vm::verCierre, vm::reimprimirCierre, vm::cerrarDetalle, puedeReimprimir)
        }
        compose.waitForIdle()
    }

    @Test
    fun `una fila por Z con número, jornada, total y descuadre`() {
        pantalla()
        compose.onNodeWithText("Z-0001").assertExists()
        compose.onNodeWithText("09/10/2025").assertExists()
        compose.onNodeWithText("Faltan ${Cents.of(2).format()}").assertExists()
        compose.onNodeWithText("Reimprimir").assertExists()
    }

    @Test
    fun `al tocar la fila se ve el resumen y se puede cerrar`() {
        pantalla()
        compose.onNodeWithText("Z-0001").performClick()
        compose.onNodeWithText("Arqueo").assertExists()
        compose.onNodeWithText("Descuadre").assertExists()
        compose.onNodeWithText("Cerrar").performClick()
        compose.onAllNodesWithText("Arqueo").assertCountEquals(0)
        assertEquals(null, vm.estado.value.detalle)
    }

    // Con la ventana de tablet: en la de Robolectric por defecto (320 px) el botón queda fuera de la pantalla.
    @Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
    @Test
    fun `pulsar Reimprimir en una fila no abre además su detalle`() {
        runBlocking { e.configurarCaja() }
        pantalla()
        runBlocking { e.trabajos.actualizar(e.trabajos.flujo.value.single().impreso("imp-caja", e.reloj.ts)) }
        compose.onNodeWithText("Reimprimir", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(null, vm.estado.value.detalle)
        compose.onAllNodesWithText("Arqueo").assertCountEquals(0)
        assertEquals("Copia del cierre enviada a la impresora", vm.mensaje.value)
    }

    @Test
    fun `a un camarero no se le ofrece reimprimir un Z`() {
        pantalla(puedeReimprimir = false)
        compose.onNodeWithText("Z-0001").assertExists()
        compose.onNodeWithText("Reimprimir").assertDoesNotExist()
        compose.onNodeWithText("Z-0001").performClick()
        compose.onNodeWithText("Arqueo").assertExists()
        compose.onNodeWithText("Reimprimir").assertDoesNotExist()
        compose.onNodeWithText("Cerrar").performClick()
        compose.onAllNodesWithText("Arqueo").assertCountEquals(0)
    }
}
