package es.laterraza.tpv.ui.core.cobro

import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.cuenta.CobrarACuenta
import es.laterraza.tpv.application.cuenta.ConsultarClientes
import es.laterraza.tpv.application.FakeCuentasCliente
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.application.fiscal.ModoFiscal
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.TipoIdOtroAeat
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.CasosDeCaja
import es.laterraza.tpv.ui.core.cuenta.CobroACuentaViewModel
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
    private var modo = ModoFiscal.ENSAYO
    private val vm by lazy { CobroViewModel(e.cuentas, e.cobrar, e.cobrarConTarjetaManual, modoFiscal = { modo }) }
    private val fichas = FakeCuentasCliente()
    private val aCuenta by lazy {
        CobroACuentaViewModel(
            ConsultarClientes(fichas),
            CobrarACuenta(e.tx, e.cuentas, fichas, e.ventas, e.emisores, e.trabajos, e.exigirTurno, e.reloj, e.ids, e.quien, e.exigirPermiso, e.auditoria, e.descontarVenta, e.sinCobroTarjeta),
        )
    }
    private var cobrada: String? = null

    private fun pantalla(ofreceCerrarCaja: Boolean = false, alCerrarCaja: () -> Unit = {}) {
        val cuentaId = runBlocking {
            var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
            c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
            e.enviar(c.id, c.version).id
        }
        val caja = CajaViewModel(CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta, e.anadirNumeroOperacion))
        compose.setContent {
            CobroPantalla(vm, caja, aCuenta, cuentaId, alVolver = {}, alCobrado = { cobrada = it }, ofreceCerrarCaja = ofreceCerrarCaja, alCerrarCaja = alCerrarCaja)
        }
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

    /** El «Cobrar» del diálogo del número, no el del cobro en efectivo que queda debajo. */
    private fun cobrarDelDialogo() = compose.onNode(hasText("Cobrar") and hasAnyAncestor(isDialog()))

    private fun numeroDeLaVenta() = e.numerosOperacion.guardadas.single { it.origenId == cobrada }.numero

    @Test
    fun `Tarjeta manual pide el número del recibo y Cobrar solo se activa con uno válido`() {
        pantalla()
        compose.onNodeWithText("Cobrar").assertExists()
        compose.onNodeWithText("A cuenta").assertExists()
        // Sin teclear nada de entregado: se puede pulsar y pide el número.
        compose.onNodeWithText("Tarjeta (manual)").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Tarjeta (manual) · 1,50 €").assertExists()
        compose.onNodeWithText("Sin recibo").assertExists()
        compose.onNodeWithText("Cancelar").assertExists()
        cobrarDelDialogo().assertIsNotEnabled()
        compose.onNodeWithText("Nº de operación del recibo").performTextInput("48-29")
        cobrarDelDialogo().assertIsNotEnabled()
        compose.onNodeWithText("Nº de operación del recibo").performTextClearance()
        compose.onNodeWithText("Nº de operación del recibo").performTextInput("482913")
        cobrarDelDialogo().assertIsEnabled()
        assertEquals(0, e.ventas.ventas.size)
        // El camarero sin permiso: tras el número pide el PIN del encargado y con él cobra con ese número.
        cobrarDelDialogo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("PIN del encargado").performTextInput("4321")
        compose.onNodeWithText("Cobrar con el PIN").performClick()
        compose.waitForIdle()
        assertTrue(cobrada != null)
        assertEquals(MetodoPago.TARJETA_MANUAL, e.ventas.ventas.values.single().pago.metodo)
        assertEquals("482913", numeroDeLaVenta())
    }

    @Test
    fun `Sin recibo cobra con tarjeta sin número`() {
        runBlocking { e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "1") }
        pantalla()
        compose.onNodeWithText("Tarjeta (manual)").performClick()
        compose.onNodeWithText("Sin recibo").performClick()
        compose.waitForIdle()
        assertTrue(cobrada != null)
        assertEquals(MetodoPago.TARJETA_MANUAL, e.ventas.ventas.values.single().pago.metodo)
        assertNull(numeroDeLaVenta())
    }

    @Test
    fun `en ENSAYO no hay nada de elegir factura`() {
        pantalla()
        compose.onNodeWithText("Cambiar factura").assertDoesNotExist()
        compose.onNodeWithText("Factura simplificada").assertDoesNotExist()
    }

    private fun enPruebasConPermiso() {
        modo = ModoFiscal.PRUEBAS
        runBlocking { e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "1") }
        pantalla()
    }

    @Test
    fun `en PRUEBAS se piden los datos del cliente y la factura completa sale con ellos`() {
        enPruebasConPermiso()
        compose.onNodeWithText("Factura simplificada").assertExists()
        compose.onNodeWithText("Cambiar factura").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Factura completa").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Usar esta factura").assertIsNotEnabled()
        compose.onNodeWithText("Nombre o razón social").performTextInput("Cliente de pruebas")
        compose.onNodeWithText("Domicilio").performTextInput("Calle Sintética 1")
        compose.onNodeWithText("NIF").performTextInput("x123")
        compose.onNodeWithText("Usar esta factura").assertIsNotEnabled()
        compose.onNodeWithText("NIF").performTextClearance()
        compose.onNodeWithText("NIF").performTextInput("x1234567t")
        compose.onNodeWithText("Usar esta factura").assertIsEnabled()
        compose.onNodeWithText("Usar esta factura").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Factura completa").assertExists()
        compose.onNodeWithText("Cliente de pruebas").assertExists()
        compose.onNodeWithText("Exacto").performClick()
        compose.onNodeWithText("Cobrar").performClick()
        compose.waitForIdle()
        val venta = e.ventas.ventas.values.single()
        assertEquals("F-000001", venta.ticket)
        assertEquals("X1234567T", venta.datosFactura.destinatario?.identificacion?.nif)
    }

    @Test
    fun `en PRUEBAS la factura elegida vale también para cobrar a cuenta`() {
        runBlocking { fichas.insertar(CuentaCliente("c-paco", "Paco"), Ejemplos.T0, "emp-encargado") }
        enPruebasConPermiso()
        vm.elegirFactura(
            DatosFactura(
                TipoDocumentoFactura.COMPLETA_ART_6,
                DestinatarioFiscal("Cliente de pruebas", "Calle 1", IdentificacionDestinatario(nif = "X1234567T")),
            ),
        )
        compose.onNodeWithText("A cuenta").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Paco").performClick()
        compose.onNodeWithText("Cobrar a cuenta").performClick()
        compose.waitForIdle()
        assertEquals("F-000001", e.ventas.ventas.values.single().ticket)
    }

    @Test
    fun `con otro documento se pide el tipo y el país`() {
        enPruebasConPermiso()
        compose.onNodeWithText("Cambiar factura").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Simplificada con datos del cliente").performClick()
        compose.onNodeWithText("Nombre o razón social").performTextInput("Cliente")
        compose.onNodeWithText("Domicilio").performTextInput("Rue 1")
        compose.onNodeWithText("Otro documento").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pasaporte").performClick()
        compose.onNodeWithText("Número del documento").performTextInput("AB123")
        compose.onNodeWithText("Usar esta factura").assertIsNotEnabled()
        compose.onNodeWithText("País (dos letras)").performTextInput("fr")
        compose.onNodeWithText("Usar esta factura").performClick()
        compose.waitForIdle()
        val identificacion = vm.estado.value.factura?.destinatario?.identificacion
        assertEquals("FR", identificacion?.codigoPais)
        assertEquals(TipoIdOtroAeat.PASAPORTE, identificacion?.tipoIdOtro)
        assertEquals("AB123", identificacion?.idFiscalAlternativo)
        assertNull(identificacion?.nif)
    }

    @Test
    fun `A cuenta enseña solo los nombres de los clientes activos, sin saldos, y el saldo por revisar no se elige`() {
        runBlocking {
            fichas.insertar(CuentaCliente("c-paco", "Paco", apodo = "El del coche"), Ejemplos.T0, "emp-encargado")
            fichas.insertar(CuentaCliente("c-ana", "Ana"), Ejemplos.T0, "emp-encargado")
            fichas.insertar(CuentaCliente("c-luis", "Luis", activa = false), Ejemplos.T0, "emp-encargado")
            fichas.insertarMovimiento(MovimientoFiado("m1", "c-paco", TipoMovimientoFiado.ALTA, Cents.of(12), null, Ejemplos.T0, "x"))
            fichas.insertarMovimiento(MovimientoFiado("m2", "c-ana", TipoMovimientoFiado.PAGO, Cents.of(1), null, Ejemplos.T0, "x"))
        }
        pantalla()
        compose.onNodeWithText("A cuenta").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Paco · «El del coche»").assertExists()
        compose.onNodeWithText("Luis", substring = true).assertDoesNotExist()
        // Ni el saldo de Paco ni la palabra «saldo» como importe.
        compose.onAllNodesWithText("12,00", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("saldo ", substring = true).assertCountEquals(0)
        compose.onNodeWithText("Ana · Saldo por revisar").assertIsNotEnabled()
        compose.onNodeWithText("Ana · Saldo por revisar").performClick()
        compose.onNodeWithText("Cobrar a cuenta").assertIsNotEnabled()
    }

    @Test
    fun `Cancelar en el número no cobra y la cuenta sigue abierta`() {
        pantalla()
        compose.onNodeWithText("Tarjeta (manual)").performClick()
        compose.onNodeWithText("Nº de operación del recibo").performTextInput("482913")
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nº de operación del recibo").assertDoesNotExist()
        assertEquals(0, e.ventas.ventas.size)
        assertNull(cobrada)
        assertEquals(EstadoCuenta.ABIERTA, runBlocking { e.cuenta(vm.estado.value.cuentaId!!) }.estado)
    }

    /** La caja abierta pasa a ser de ayer; el camarero puede cobrar sin PIN, así que lo que falla es la caja. */
    private fun cajaDeAyer() {
        runBlocking { e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "1") }
        e.reloj.ts += 86_400_000L
    }

    @Test
    fun `con la caja de otra jornada Cobrar enseña un diálogo que se queda y al camarero solo Entendido`() {
        cajaDeAyer()
        pantalla()
        compose.onNodeWithText("Exacto").performClick()
        compose.onNodeWithText("Cobrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Caja sin cerrar").assertExists()
        compose.onNodeWithText("Hay una caja sin cerrar del día", substring = true).assertExists()
        compose.onNodeWithText("Avisa al encargado para que la cierre en Caja › Cerrar caja.").assertExists()
        compose.onNodeWithText("Cerrar caja").assertDoesNotExist()
        // No es el aviso breve: no pasa por el mensaje.
        assertNull(vm.mensaje.value)
        compose.mainClock.advanceTimeBy(10_000)
        compose.onNodeWithText("Caja sin cerrar").assertExists()
        compose.onNodeWithText("Entendido").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Caja sin cerrar").assertDoesNotExist()
        assertNull(cobrada)
    }

    @Test
    fun `con la caja de otra jornada el encargado tiene un botón que lleva a cerrar la caja`() {
        cajaDeAyer()
        var aCerrar = 0
        pantalla(ofreceCerrarCaja = true, alCerrarCaja = { aCerrar++ })
        compose.onNodeWithText("Tarjeta (manual)").performClick()
        compose.onNodeWithText("Sin recibo").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Caja sin cerrar").assertExists()
        compose.onNodeWithText("Ciérrala en Caja › Cerrar caja.").assertExists()
        compose.onNodeWithText("Entendido").assertExists()
        compose.onNodeWithText("Cerrar caja").performClick()
        compose.waitForIdle()
        assertEquals(1, aCerrar)
        compose.onNodeWithText("Caja sin cerrar").assertDoesNotExist()
    }
}
