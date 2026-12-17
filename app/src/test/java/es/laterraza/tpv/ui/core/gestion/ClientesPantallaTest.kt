package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.nuevoCliente
import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.cuenta.TotalFiado
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.CasosDeCaja
import es.laterraza.tpv.ui.core.cuenta.SaldarViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gestión › Clientes: Saldar abre el diálogo común (con abrir caja) y la ficha reimprime los justificantes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class ClientesPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario()

    private fun pantalla() {
        e.sesion.abrir()
        val vm = ClientesViewModel(casosGestion(e))
        val saldar = SaldarViewModel(e.clientes, e.saldarCliente, e.detalleFiado, e.imprimirDetalleFiado, e.zona)
        val caja = CajaViewModel(CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta, e.anadirNumeroOperacion))
        compose.setContent { ClientesPantalla(vm, saldar, caja) }
        compose.waitForIdle()
    }

    @Test
    fun `arriba de la lista sale lo que deben los clientes en total`() {
        runBlocking {
            val paco = e.nuevoCliente("Paco")
            val ana = e.nuevoCliente("Ana")
            e.nuevoCliente("Luis")
            e.clientes.insertarMovimiento(MovimientoFiado("a1", paco.id, TipoMovimientoFiado.ALTA, Cents.of(3), null, Ejemplos.T0, "emp-encargado"))
            e.clientes.insertarMovimiento(MovimientoFiado("a2", ana.id, TipoMovimientoFiado.ALTA, Cents.of(1, 50), null, Ejemplos.T0, "emp-encargado"))
        }
        pantalla()
        compose.onNodeWithText("Total pendiente: 4,50 €").assertExists()
        compose.onNodeWithText("2 clientes con deuda").assertExists()
    }

    @Test
    fun `sin deudas lo dice`() {
        runBlocking { e.nuevoCliente("Paco") }
        pantalla()
        compose.onNodeWithText("Total pendiente: 0,00 €").assertExists()
        compose.onNodeWithText("Ningún cliente con deuda").assertExists()
    }

    @Test
    fun `Saldar desde la ficha abre el diálogo común, que con la caja cerrada ofrece abrirla, y la ficha lista el justificante`() {
        runBlocking {
            e.configurarCaja()
            val paco = e.nuevoCliente("Paco")
            e.clientes.insertarMovimiento(MovimientoFiado("alta", paco.id, TipoMovimientoFiado.ALTA, Cents.of(3), null, Ejemplos.T0, "emp-encargado"))
        }
        pantalla()
        compose.onNodeWithText("Ver ficha").performClick()
        compose.onNodeWithText("Saldar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Saldar: Paco").assertExists()
        // La ficha y el diálogo enseñan el mismo saldo.
        compose.onAllNodesWithText("Saldo pendiente: 3,00 €").assertCountEquals(2)
        compose.onNodeWithText("Tarjeta (manual)").performClick()
        // La ficha sigue debajo, con su propio «Saldar»: el del diálogo es el último.
        compose.onAllNodesWithText("Saldar").onLast().performClick()
        compose.waitForIdle()
        // Con tarjeta, antes el número del recibo.
        compose.onNodeWithText("Tarjeta (manual) · 3,00 €").assertExists()
        compose.onNodeWithText("Sin recibo").performClick()
        compose.waitForIdle()
        // Sin caja: se ofrece abrirla y, al abrirla, se salda.
        compose.onNodeWithText("Importe en caja (€)").performTextInput("100")
        compose.onNodeWithText("Abrir").performClick()
        compose.waitForIdle()
        val pago = e.clientes.guardados.single { it.tipo == TipoMovimientoFiado.PAGO }
        assertEquals(MetodoPago.TARJETA_MANUAL, pago.formaPago)

        compose.onNodeWithText("Pago · 3,00 € · P-000001").assertExists()
        runBlocking {
            e.trabajos.flujo.value.filter { it.tipo == TipoTrabajo.JUSTIFICANTE }.forEach { e.trabajos.actualizar(it.impreso("imp-caja", e.reloj.ts)) }
        }
        compose.onNodeWithText("Reimprimir").performClick()
        compose.waitForIdle()
        assertTrue(e.trabajos.flujo.value.last().esCopia)
    }

    @Test
    fun `la ficha de un cliente anonimizado no ofrece Cambiar nombre ni Anonimizar`() {
        val paco = runBlocking { e.nuevoCliente("Paco") }
        pantalla()
        compose.onNodeWithText("Ver ficha").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cambiar nombre").assertExists()
        compose.onNodeWithText("Anonimizar").performClick()
        compose.waitForIdle()
        // La confirmación tiene su propio «Anonimizar»: es el último.
        compose.onAllNodesWithText("Anonimizar").onLast().performClick()
        compose.waitForIdle()
        assertEquals("Cliente 0001", runBlocking { e.clientes.cliente(paco.id)!!.nombre })
        compose.onNodeWithText("Cambiar nombre").assertDoesNotExist()
        compose.onNodeWithText("Anonimizar").assertDoesNotExist()
    }
}
