package es.laterraza.tpv.ui.core.caja

import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El cierre de caja por pasos, contra los casos de uso reales en memoria. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CierreCajaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { it.almacenPin.pin = "1234" }
    private val vm by lazy {
        CajaViewModel(CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno))
    }

    /** Fondo de 150 € y una entrada de 37,50 €: esperado 187,50 €. */
    private fun cajaConEsperado(fondoFijo: Boolean = true) = runBlocking {
        if (fondoFijo) e.ajustes.guardar(Ajuste.FONDO_FIJO_CENTS, "15000")
        e.abrirCaja(Cents.of(150))
        e.configurarCaja()
        e.registrarMovimiento(MotivoMovimiento.CAMBIO, Cents.of(37, 50), null, null)
    }

    private fun pantalla() {
        compose.setContent {
            val paso = vm.pasoCierre.collectAsState().value
            val errorPin = vm.errorPin.collectAsState().value
            if (paso != PasoCierre.Ninguno) {
                CierreCaja(
                    paso = paso,
                    errorPin = errorPin,
                    ocupado = false,
                    alCerrarIgualmente = vm::cerrarIgualmente,
                    alContar = vm::contar,
                    alCerrarCaja = vm::cerrar,
                    alVolver = vm::volver,
                    alTerminar = vm::terminarCierre,
                )
            }
        }
        vm.prepararCierre()
        compose.waitForIdle()
    }

    private fun contarTotal(texto: String) {
        compose.onNodeWithText("Escribir el total").performScrollTo().performClick()
        compose.onNodeWithTag(ETIQUETA_TOTAL_ESCRITO).performTextInput(texto)
        compose.onNodeWithText("Continuar").performClick()
        compose.waitForIdle()
    }

    private fun escribirPin(pin: String) {
        compose.onNodeWithText("PIN del encargado").performScrollTo().performTextInput(pin)
    }

    private fun cerrarCaja() {
        compose.onNodeWithText("Cerrar caja").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `con cuentas abiertas las enumera y Cerrar igualmente sigue al recuento`() {
        cajaConEsperado()
        runBlocking { e.abrirMesa(Ejemplos.I1.id, comensales = 2) }
        pantalla()
        compose.onNodeWithText("Hay cuentas sin cobrar").assertExists()
        compose.onNodeWithText("· Mesa I1").assertExists()
        compose.onNodeWithText("187,50 €", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Cerrar igualmente").performClick()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
    }

    @Test
    fun `el recuento es ciego, con una fila por denominación y el total al pie`() {
        cajaConEsperado()
        pantalla()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
        // Nada del esperado: ni su importe ni la palabra.
        compose.onNodeWithText("187,50 €", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Esperado", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Total contado: 0,00 €").assertExists()
        for (d in listOf(50000L, 5000L, 1L)) compose.onNodeWithTag(etiquetaCantidad(d)).performScrollTo().assertExists()
        compose.onNodeWithTag(etiquetaCantidad(10000)).performScrollTo().performTextInput("1")
        compose.onNodeWithTag(etiquetaCantidad(2000)).performScrollTo().performTextInput("2")
        compose.onNodeWithTag(etiquetaCantidad(50)).performScrollTo().performTextInput("3")
        compose.onNodeWithText("Total contado: 141,50 €").assertExists()
        compose.onNodeWithText("187,50 €", substring = true).assertDoesNotExist()
        // El estado visible tampoco lo lleva.
        assertEquals(PasoCierre.Recuento, vm.pasoCierre.value)
    }

    @Test
    fun `contar por piezas lleva al resultado con esperado, contado y Faltan`() {
        cajaConEsperado()
        pantalla()
        compose.onNodeWithTag(etiquetaCantidad(10000)).performScrollTo().performTextInput("1")
        compose.onNodeWithTag(etiquetaCantidad(5000)).performScrollTo().performTextInput("1")
        compose.onNodeWithTag(etiquetaCantidad(2000)).performScrollTo().performTextInput("1")
        compose.onNodeWithTag(etiquetaCantidad(500)).performScrollTo().performTextInput("3")
        compose.onNodeWithTag(etiquetaCantidad(50)).performScrollTo().performTextInput("1")
        compose.onNodeWithText("Continuar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Esperado: 187,50 €").assertExists()
        compose.onNodeWithText("Contado: 185,50 €").assertExists()
        compose.onNodeWithText("Faltan 2,00 €").assertExists()
        compose.onNodeWithText("Cambio mal dado").assertExists()
        compose.onNodeWithText("Cerrar caja").assertIsNotEnabled()
    }

    @Test
    fun `el motivo es obligatorio con descuadre y Otro pide nota`() {
        cajaConEsperado()
        pantalla()
        contarTotal("193")
        compose.onNodeWithText("Sobran 5,50 €").assertExists()
        escribirPin("1234")
        compose.onNodeWithText("Cerrar caja").assertIsNotEnabled()
        compose.onNodeWithText("Error al contar").performScrollTo().performClick()
        compose.onNodeWithText("Cerrar caja").assertIsEnabled()
        compose.onNodeWithText("Otro").performScrollTo().performClick()
        compose.onNodeWithText("Cerrar caja").assertIsNotEnabled()
        compose.onNodeWithText("Nota").performScrollTo().performTextInput("Propina")
        compose.onNodeWithText("Cerrar caja").assertIsEnabled()
    }

    @Test
    fun `cuando cuadra no pide motivo y la retirada deja el fondo`() {
        cajaConEsperado()
        pantalla()
        contarTotal("187,50")
        compose.onNodeWithText("Cuadra").assertExists()
        compose.onNodeWithText("Cambio mal dado").assertDoesNotExist()
        compose.onNodeWithText("Retira 37,50 € y deja el fondo de 150,00 €").assertExists()
        escribirPin("1234")
        compose.onNodeWithText("Cerrar caja").assertIsEnabled()
    }

    @Test
    fun `la retirada del ejemplo y el aviso cuando no llega al fondo`() {
        cajaConEsperado()
        pantalla()
        contarTotal("444")
        compose.onNodeWithText("Retira 294,00 € y deja el fondo de 150,00 €").assertExists()
        compose.onNodeWithText("Volver").performClick()
        compose.waitForIdle()
        contarTotal("100")
        compose.onNodeWithText("Lo contado no llega al fondo de 150,00 €: no se retira nada").assertExists()
    }

    @Test
    fun `sin fondo fijo solo dice Retira todo lo contado`() {
        cajaConEsperado(fondoFijo = false)
        pantalla()
        contarTotal("187,50")
        compose.onNodeWithText("Retira 187,50 €").assertExists()
        compose.onNodeWithText("fondo", substring = true).assertDoesNotExist()
    }

    @Test
    fun `un PIN malo se queda con el error y deja reintentar con el mismo recuento`() {
        cajaConEsperado()
        pantalla()
        contarTotal("187,50")
        escribirPin("9999")
        cerrarCaja()
        compose.onNodeWithText("Esperado: 187,50 €").assertExists()
        assertNotNull(vm.errorPin.value)
        assertNull(runBlocking { e.turnos.abierto() }?.cerrado)
        escribirPin("1234")
        cerrarCaja()
        compose.onNodeWithText("Caja cerrada · Z-0001").assertExists()
        assertNull(runBlocking { e.turnos.abierto() })
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.CIERRE })
    }

    @Test
    fun `volver antes de confirmar no guarda nada`() {
        cajaConEsperado()
        pantalla()
        contarTotal("187,50")
        compose.onNodeWithText("Volver").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
        compose.onNodeWithText("Esperado", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Volver").performClick()
        compose.waitForIdle()
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
        assertNotNull(runBlocking { e.turnos.abierto() })
        assertNull(runBlocking { e.turnos.abierto() }?.cerrado)
        assertFalse(e.trabajos.flujo.value.any { it.tipo == TipoTrabajo.CIERRE })
    }

    @Test
    fun `con descuadre y motivo cierra, enseña el Z y Listo sale del cierre`() {
        cajaConEsperado()
        pantalla()
        contarTotal("180")
        compose.onNodeWithText("Faltan 7,50 €").assertExists()
        compose.onNodeWithText("Venta sin cobrar").performScrollTo().performClick()
        escribirPin("1234")
        cerrarCaja()
        compose.onNodeWithText("Caja cerrada · Z-0001").assertExists()
        compose.onNodeWithText("Listo").performClick()
        compose.waitForIdle()
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
        val cierre = runBlocking { e.turnos.observarCerrados().first() }.single().cerrado!!
        assertEquals(MotivoDescuadre.VENTA_SIN_COBRAR, cierre.motivo)
        assertEquals(Recuento.deTotal(Cents.of(180)), cierre.recuento)
        assertTrue(cierre.numeroZ == 1)
    }

    @Test
    fun `con descuadre la nota es opcional con cualquier motivo y se guarda`() {
        cajaConEsperado()
        pantalla()
        contarTotal("180")
        compose.onNodeWithText("Venta sin cobrar").performScrollTo().performClick()
        compose.onNodeWithText("Nota (opcional)").performScrollTo().performTextInput("Faltó apuntar una caña")
        escribirPin("1234")
        compose.onNodeWithText("Cerrar caja").assertIsEnabled()
        cerrarCaja()
        compose.onNodeWithText("Caja cerrada · Z-0001").assertExists()
        val cierre = runBlocking { e.turnos.observarCerrados().first() }.single().cerrado!!
        assertEquals(MotivoDescuadre.VENTA_SIN_COBRAR, cierre.motivo)
        assertEquals("Faltó apuntar una caña", cierre.nota)
    }

    @Test
    fun `con descuadre y un motivo normal se cierra sin nota`() {
        cajaConEsperado()
        pantalla()
        contarTotal("180")
        compose.onNodeWithText("Venta sin cobrar").performScrollTo().performClick()
        compose.onNodeWithText("Nota (opcional)").performScrollTo().assertExists()
        escribirPin("1234")
        cerrarCaja()
        val cierre = runBlocking { e.turnos.observarCerrados().first() }.single().cerrado!!
        assertNull(cierre.nota)
    }
}
