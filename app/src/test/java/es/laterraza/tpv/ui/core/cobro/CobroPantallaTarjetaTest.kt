package es.laterraza.tpv.ui.core.cobro

import es.laterraza.tpv.application.cuenta.AltaClienteAlFiar
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.cuenta.CobrarACuenta
import es.laterraza.tpv.application.cuenta.ConsultarClientes
import es.laterraza.tpv.application.FakeCuentasCliente
import es.laterraza.tpv.application.tarjeta.COBRO_NO_ENVIADO
import es.laterraza.tpv.application.tarjeta.ChargeResult
import es.laterraza.tpv.application.tarjeta.FakeCardPayment
import es.laterraza.tpv.application.tarjeta.ProviderRef
import es.laterraza.tpv.application.tarjeta.RespuestaFake
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.CasosDeCaja
import es.laterraza.tpv.ui.core.cuenta.CobroACuentaViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El cobro con tarjeta integrado en la pantalla de cobro, con el datáfono falso (spec §3–§5). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class CobroPantallaTarjetaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val fake = FakeCardPayment()
    private val alcance = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher())
    private var conDatafono = true
    private var camarero = false

    private val e by lazy {
        Escenario(quien = QuienCambiable(if (camarero) Ejemplos.CAMARERO_TABLET else Ejemplos.ACTOR)).also {
            it.almacenPin.pin = "4321"
            runBlocking {
                it.abrirCaja()
                if (camarero) it.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
            }
        }
    }
    private val tarjeta by lazy { e.cobrosTarjeta(if (conDatafono) fake else null, alcance) }
    private val vm by lazy { CobroViewModel(e.cuentas, e.cobrar, e.cobrarConTarjetaManual, tarjeta, e.resolverCobroTarjeta) }
    private val aCuenta by lazy {
        val fichas = FakeCuentasCliente()
        CobroACuentaViewModel(
            ConsultarClientes(fichas),
            CobrarACuenta(e.tx, e.cuentas, fichas, e.ventas, e.emisores, e.trabajos, e.exigirTurno, e.reloj, e.ids, e.quien, e.exigirPermiso, e.auditoria, e.descontarVenta, e.sinCobroTarjeta), AltaClienteAlFiar(e.tx, fichas, e.quien, e.exigirPermiso, e.auditoria, e.reloj, e.ids))
    }
    private var cobrada: String? = null
    private lateinit var cuentaId: String

    @After
    fun cerrar() = alcance.cancel()

    /** Una caña enviada en la I1: 1,50 €. */
    private fun cuenta(): String = runBlocking {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        e.enviar(c.id, c.version).id
    }

    private fun pantalla(id: String = cuenta()) {
        cuentaId = id
        val caja = CajaViewModel(CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta, e.anadirNumeroOperacion))
        compose.setContent {
            CobroPantalla(vm, caja, aCuenta, id, alVolver = {}, alCobrado = { cobrada = it })
        }
        compose.waitForIdle()
    }

    private fun esperando(despues: ChargeResult): CompletableDeferred<Unit> {
        val puerta = CompletableDeferred<Unit>()
        fake.programarCharge(RespuestaFake.Espera(puerta, RespuestaFake.Resultado(despues)))
        return puerta
    }

    private fun tocar(texto: String) {
        compose.onNodeWithText(texto).performClick()
        compose.waitForIdle()
    }

    private fun estadoCuenta() = runBlocking { e.cuenta(cuentaId) }.estado

    private fun intento() = e.intentos.todos.last()

    @Test
    fun `sin datáfono no hay botón Tarjeta y la pantalla es la de siempre`() {
        conDatafono = false
        pantalla()
        compose.onNodeWithText("Tarjeta (manual)").assertExists()
        compose.onNodeWithText("Tarjeta").assertDoesNotExist()
    }

    @Test
    fun `con datáfono Tarjeta enseña la espera y el aprobado va al ticket`() {
        val puerta = esperando(ChargeResult.Approved(ProviderRef("prov-1"), "TX123"))
        pantalla()
        tocar("Tarjeta")
        compose.onNodeWithText("Tarjeta · 1,50 €").assertExists()
        compose.onNodeWithText("Esperando al datáfono…").assertExists()
        compose.onNodeWithText("Pide al cliente que pase la tarjeta").assertExists()
        compose.onNodeWithText("Cancelar").assertExists()
        assertNull(cobrada)

        puerta.complete(Unit)
        compose.waitForIdle()
        val venta = e.ventas.ventas.values.single()
        assertEquals(venta.id, cobrada)
        assertEquals(MetodoPago.TARJETA, venta.pago.metodo)
        compose.onNodeWithText("Esperando al datáfono…").assertDoesNotExist()
    }

    @Test
    fun `si el datáfono no responde no culpa a la tarjeta y el aviso se queda`() {
        fake.programarCharge(RespuestaFake.Resultado(ChargeResult.Declined(null, COBRO_NO_ENVIADO + "el datáfono no responde.")))
        pantalla()
        tocar("Tarjeta")
        compose.onNodeWithText("El cobro no ha empezado").assertExists()
        compose.onNodeWithText("Tarjeta denegada", substring = true).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(20_000)
        compose.onNodeWithText("el datáfono no responde.", substring = true).assertExists()
        tocar("Entendido")
        compose.onNodeWithText("El cobro no ha empezado").assertDoesNotExist()
        assertEquals(EstadoCuenta.ABIERTA, estadoCuenta())
    }

    @Test
    fun `antes de dar por no cobrado se pregunta al datáfono y manda lo que conteste`() {
        fake.programarCharge(RespuestaFake.Resultado(ChargeResult.Unknown(ProviderRef("prov-1"))))
        pantalla()
        tocar("Tarjeta")
        tocar("Resolver a mano")
        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-1"), "TX9")))
        tocar("No se cobró")
        assertEquals(1, e.ventas.ventas.size)
        assertEquals(EstadoCuenta.COBRADA, estadoCuenta())
    }

    private fun denegado() = fake.programarCharge(RespuestaFake.Resultado(ChargeResult.Declined(ProviderRef("prov-1"), "Fondos insuficientes")))

    private fun seVe(texto: String) = compose.onNodeWithText(texto).assertIsDisplayed()

    private fun noSeVe(texto: String) = compose.onNodeWithText(texto).assertDoesNotExist()

    @Test
    fun `denegado se queda a la vista con el motivo hasta que se cierra, y se puede cobrar`() {
        denegado()
        pantalla()
        tocar("Tarjeta")
        noSeVe("Esperando al datáfono…")
        compose.mainClock.advanceTimeBy(60_000)
        compose.waitForIdle()
        seVe("Tarjeta denegada")
        seVe("Fondos insuficientes")
        seVe("La cuenta sigue sin cobrar.")
        assertNull("no es el aviso breve", vm.mensaje.value)
        assertNull(cobrada)
        assertEquals(EstadoCuenta.ABIERTA, estadoCuenta())
        for (b in listOf("Tarjeta", "Tarjeta (manual)", "A cuenta")) compose.onNodeWithText(b).assertIsDisplayed().assertIsEnabled()
        tocar("Cerrar aviso")
        noSeVe("Tarjeta denegada")
    }

    @Test
    fun `denegado sin motivo no deja un hueco`() {
        fake.programarCharge(RespuestaFake.Resultado(ChargeResult.Declined(ProviderRef("prov-1"), " ")))
        pantalla()
        tocar("Tarjeta")
        seVe("Tarjeta denegada")
        seVe("La cuenta sigue sin cobrar.")
    }

    @Test
    fun `el aviso de denegada sigue tras girar la tablet y al volver a la misma cuenta`() {
        denegado()
        cuentaId = cuenta()
        val caja = CajaViewModel(CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta, e.anadirNumeroOperacion))
        var visita by mutableStateOf(0)
        // Otra `key` tira la pantalla entera y la hace de nuevo con el mismo ViewModel, como al girar.
        compose.setContent { key(visita) { CobroPantalla(vm, caja, aCuenta, cuentaId, alVolver = {}, alCobrado = { cobrada = it }) } }
        tocar("Tarjeta")
        seVe("Tarjeta denegada")
        visita++
        compose.waitForIdle()
        seVe("Tarjeta denegada")
        seVe("Fondos insuficientes")
    }

    @Test
    fun `otro cobro con tarjeta quita el aviso anterior`() {
        denegado()
        pantalla()
        tocar("Tarjeta")
        seVe("Tarjeta denegada")
        val puerta = esperando(ChargeResult.Cancelled(ProviderRef("prov-2")))
        tocar("Tarjeta")
        noSeVe("Tarjeta denegada")
        puerta.complete(Unit)
        compose.waitForIdle()
        noSeVe("Tarjeta denegada")
        seVe("Cobro cancelado")
    }

    @Test
    fun `cobrar de otra forma o cambiar de cuenta quita el aviso`() {
        denegado()
        denegado()
        pantalla()
        tocar("Tarjeta")
        seVe("Tarjeta denegada")
        tocar("Exacto")
        tocar("Cobrar")
        assertTrue(cobrada != null)
        noSeVe("Tarjeta denegada")

        val otra = runBlocking {
            var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
            c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
            e.enviar(c.id, c.version).id
        }
        vm.abrir(otra)
        vm.cobrarConDatafono()
        assertEquals("Tarjeta denegada", vm.avisoTarjeta.value?.titulo)
        vm.abrir("ninguna")
        assertNull(vm.avisoTarjeta.value)
    }

    @Test
    fun `cobrado sin venta se queda hasta cerrarlo a mano, aunque se empiece otro cobro o se cambie de cuenta`() {
        val puerta = esperando(ChargeResult.Approved(ProviderRef("prov-1"), "TX5"))
        pantalla()
        tocar("Tarjeta")
        // Una reparación de datos cambia la cuenta mientras se cobra: el aprobado no puede dejar venta.
        val c = runBlocking { e.cuenta(cuentaId) }
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (cuentaId to c.copy(version = c.version + 1))
        puerta.complete(Unit)
        compose.mainClock.advanceTimeBy(60_000)
        compose.waitForIdle()
        assertNull(vm.mensaje.value)
        assertTrue(e.ventas.ventas.isEmpty())
        seVe("Cobro con tarjeta sin venta")
        compose.onNodeWithText("1,50 € (Op. TX5)", substring = true).assertIsDisplayed()
        compose.onNodeWithText("devuelve el dinero en el datáfono", substring = true).assertIsDisplayed()

        denegado()
        tocar("Tarjeta")
        seVe("Tarjeta denegada")
        seVe("Cobro con tarjeta sin venta")
        // Anulada la cuenta ya no se cobra, pero el dinero sigue por devolver.
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (cuentaId to c.copy(version = c.version + 2, estado = EstadoCuenta.ANULADA))
        compose.waitForIdle()
        noSeVe("Tarjeta denegada")
        seVe("Cobro con tarjeta sin venta")
        vm.abrir("otra")
        assertEquals("TX5", vm.cobrosSinVenta.value.single().codigo)
        vm.abrir(cuentaId)
        compose.waitForIdle()
        tocar("Ya lo he revisado")
        noSeVe("Cobro con tarjeta sin venta")
    }

    @Test
    fun `cancelado en el datáfono se queda a la vista`() {
        fake.programarCharge(RespuestaFake.Resultado(ChargeResult.Cancelled(ProviderRef("prov-1"))))
        pantalla()
        tocar("Tarjeta")
        compose.mainClock.advanceTimeBy(60_000)
        compose.waitForIdle()
        seVe("Cobro cancelado")
        seVe("Se ha cancelado en el datáfono.")
        assertNull(vm.mensaje.value)
        assertNull(cobrada)
        assertEquals(EstadoCuenta.ABIERTA, estadoCuenta())
    }

    @Test
    fun `cancelado desde la caja solo da el aviso breve`() {
        val puerta = esperando(ChargeResult.Cancelled(ProviderRef("prov-1")))
        pantalla()
        tocar("Tarjeta")
        tocar("Cancelar")
        puerta.complete(Unit)
        compose.waitForIdle()
        assertEquals("Cobro cancelado", vm.mensaje.value)
        noSeVe("Se ha cancelado en el datáfono.")
        compose.mainClock.advanceTimeBy(20_000)
        compose.waitForIdle()
        noSeVe("Cobro cancelado")
    }

    @Test
    fun `si la caja pidió cancelar y el datáfono dijo que no, lo que pase después es del datáfono`() {
        val puerta = esperando(ChargeResult.Cancelled(ProviderRef("prov-1")))
        fake.cancelarDevuelve = false
        pantalla()
        tocar("Tarjeta")
        tocar("Cancelar")
        puerta.complete(Unit)
        compose.waitForIdle()
        seVe("Se ha cancelado en el datáfono.")
    }

    @Test
    fun `Cancelar con el proveedor diciendo que no sigue esperando`() {
        esperando(ChargeResult.Approved(ProviderRef("prov-1"), "TX123"))
        fake.cancelarDevuelve = false
        pantalla()
        tocar("Tarjeta")
        tocar("Cancelar")
        assertEquals(1, fake.cancelaciones.size)
        compose.onNodeWithText("Esperando al datáfono…").assertExists()
        assertEquals(EstadoIntento.IN_PROGRESS, intento().estado)
    }

    @Test
    fun `el camarero sin permiso da el PIN antes de llamar al datáfono`() {
        camarero = true
        fake.programarCharge(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-1"), "TX123")))
        pantalla()
        tocar("Tarjeta")
        compose.onNodeWithText("PIN del encargado").assertExists()
        assertTrue(fake.cobros.isEmpty())
        compose.onNodeWithText("PIN del encargado").performTextInput("4321")
        tocar("Cobrar con el PIN")
        assertEquals(1, fake.cobros.size)
        assertTrue(cobrada != null)
    }

    /** El datáfono no contesta: queda desconocido. */
    private fun desconocido() {
        fake.programarCharge(RespuestaFake.Resultado(ChargeResult.Unknown(ProviderRef("prov-1"))))
        pantalla()
        tocar("Tarjeta")
    }

    @Test
    fun `desconocido enseña sus botones y comprueba solo cada 10 segundos`() {
        desconocido()
        compose.onNodeWithText("Tarjeta · 1,50 €").assertExists()
        compose.onNodeWithText("No sabemos si se ha cobrado.").assertExists()
        compose.onNodeWithText("Comprobando con el datáfono…").assertExists()
        compose.onNodeWithText("Comprobar ahora").assertExists()
        compose.onNodeWithText("Resolver a mano").assertExists()

        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Unknown(ProviderRef("prov-1"))))
        compose.mainClock.advanceTimeBy(10_500)
        compose.waitForIdle()
        assertEquals(1, fake.consultas.size)
        compose.onNodeWithText("No sabemos si se ha cobrado.").assertExists()

        // «Comprobar ahora» con el datáfono diciendo que sí se cobró: va al ticket.
        fake.programarQuery(RespuestaFake.Resultado(ChargeResult.Approved(ProviderRef("prov-1"), "TX9")))
        tocar("Comprobar ahora")
        assertEquals(2, fake.consultas.size)
        assertEquals(e.ventas.ventas.values.single().id, cobrada)
    }

    @Test
    fun `Resolver a mano, Sí se cobró y el número cierran la cuenta y van al ticket`() {
        desconocido()
        tocar("Resolver a mano")
        compose.onNodeWithText("Mira el datáfono: ¿se cobró este importe?").assertExists()
        tocar("Sí se cobró")
        compose.onNodeWithText("Sin recibo").assertExists()
        compose.onNodeWithText("Nº de operación del recibo").performTextInput("482913")
        compose.onNode(hasText("Guardar") and hasAnyAncestor(isDialog())).performClick()
        compose.waitForIdle()
        val venta = e.ventas.ventas.values.single()
        assertEquals(venta.id, cobrada)
        assertEquals(MetodoPago.TARJETA, venta.pago.metodo)
        assertEquals(ResolucionIntento.MANUAL, intento().resolucion)
        assertEquals("482913", e.numerosOperacion.guardadas.single { it.origen == OrigenCobroTarjeta.SALE }.numero)
    }

    @Test
    fun `Resolver a mano y No se cobró vuelve al cobro con la cuenta libre`() {
        desconocido()
        tocar("Resolver a mano")
        tocar("No se cobró")
        assertEquals(EstadoIntento.FAILED, intento().estado)
        compose.onNodeWithText("No sabemos si se ha cobrado.").assertDoesNotExist()
        assertNull(cobrada)
        assertEquals(EstadoCuenta.ABIERTA, estadoCuenta())
        // La cuenta queda libre: se cobra en efectivo.
        tocar("Exacto")
        tocar("Cobrar")
        assertTrue(cobrada != null)
    }

    @Test
    fun `al abrir el cobro de una cuenta con un cobro pendiente se entra en su espera`() {
        val id = cuenta()
        fake.programarCharge(RespuestaFake.Resultado(ChargeResult.Unknown(null)))
        runBlocking { e.cuenta(id).let { tarjeta.empezar(it.id, it.version) } }
        pantalla(id)
        compose.onNodeWithText("No sabemos si se ha cobrado.").assertExists()
        compose.onNodeWithText("Resolver a mano").assertExists()
    }

    @Test
    fun `un cobro en curso que ya no espera al datáfono (colgado) ofrece Comprobar ahora y Resolver a mano`() {
        val id = cuenta()
        val c = runBlocking { e.cuenta(id) }
        runBlocking {
            e.intentos.insertar(
                IntentoCobroTarjeta(
                    id = "int-colgado", cuentaId = id, versionCuenta = c.version, importe = c.total(), proveedor = ProveedorTarjeta.FAKE,
                    referenciaCliente = "ref-colgado", referenciaProveedor = "prov-1", estado = EstadoIntento.IN_PROGRESS,
                    codigoTransaccion = null, motivoDenegacion = null, resolucion = null, ventaId = null, creadoTs = e.reloj.ts,
                    actualizadoTs = e.reloj.ts, empleadoId = Ejemplos.ACTOR.empleadoId, resueltoPor = null,
                ),
            )
        }
        pantalla(id)
        compose.onNodeWithText("Esperando al datáfono…").assertDoesNotExist()
        compose.onNodeWithText("Comprobar ahora").assertExists()
        tocar("Resolver a mano")
        tocar("No se cobró")
        assertEquals(EstadoIntento.FAILED, intento().estado)
        assertEquals(EstadoCuenta.ABIERTA, estadoCuenta())
    }
}
