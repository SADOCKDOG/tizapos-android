package es.laterraza.tpv.ui.core.sala

import es.laterraza.tpv.application.nuevoCliente
import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.gestion.ConsultarEmisor
import es.laterraza.tpv.application.lan.EstadoServidor
import es.laterraza.tpv.application.pantalla.ExtrasCaja
import es.laterraza.tpv.application.pantalla.PuertoSalaLocal
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.AjustesPermisos
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.acceso.PermisosOperador
import es.laterraza.tpv.ui.core.avisos.AvisosImpresionViewModel
import es.laterraza.tpv.ui.core.avisos.avisosStockVacios
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.CasosDeCaja
import es.laterraza.tpv.ui.core.cuenta.SaldarViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Sala › Cobrar fiado (spec §4): cualquiera que pueda cobrar elige el cliente, ve su saldo y salda con el diálogo común. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class SalaPantallaFiadoTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario(quien = QuienCambiable(Ejemplos.CAMARERO_TABLET)).also { it.almacenPin.pin = "1234" }
    private val paco = Operador(Ejemplos.CAMARERO_TABLET.empleadoId, "Paco", RolEmpleado.CAMARERO)
    private val saldar = SaldarViewModel(e.clientes, e.saldarCliente, e.detalleFiado, e.imprimirDetalleFiado, e.zona)

    private fun pagos() = e.clientes.guardados.filter { it.tipo == TipoMovimientoFiado.PAGO }

    private fun conDeuda(nombre: String, importe: Cents) = runBlocking {
        val c = e.nuevoCliente(nombre)
        e.clientes.insertarMovimiento(MovimientoFiado("alta-$nombre", c.id, TipoMovimientoFiado.ALTA, importe, null, Ejemplos.T0, "emp-encargado"))
        c
    }

    private var abierta: String? = null

    private fun pantalla(permisos: PermisosOperador) {
        val sala = SalaViewModel(
            PuertoSalaLocal(e.catalogo, e.cuentas, e.abrirMesa, e.abrirBarra),
            ExtrasCaja(ConsultarEmisor(e.emisores), e.abrirCajon, e.trabajos, e.consultarClientes),
        )
        val caja = CajaViewModel(CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta, e.anadirNumeroOperacion))
        val impresion = AvisosImpresionViewModel(
            e.salud, e.impresoras, e.ajustes, e.catalogo, e.trabajos, e.sinImprimir,
            {}, e.reimprimirFallido, flowOf(e.reloj.ahora()), e.reloj,
        )
        compose.setContent {
            SalaPantalla(
                sala, caja, impresion, avisosStockVacios(), MutableStateFlow<EstadoServidor>(EstadoServidor.Parado), e.reloj,
                bateria = flowOf(null),
                operador = paco, permisos = permisos,
                alAbrirCuenta = { abierta = it }, alTickets = {}, alGestion = {}, alDatosFiscales = {},
                alExportarCopia = {},
                alCambiarPersona = {}, alFichar = {}, alSalir = {},
                saldar = saldar,
            )
        }
        compose.waitForIdle()
    }

    private fun camarero(cobran: Boolean) =
        PermisosOperador(RolEmpleado.CAMARERO, AjustesPermisos(camarerosCobran = cobran, camarerosAbrenCajon = true))

    @Test
    fun `el camarero elige el cliente sin ver saldos, ve el suyo y salda en efectivo con el cambio`() {
        runBlocking { e.abrirCaja() }
        conDeuda("Ana", Cents.of(7))
        conDeuda("Luis", Cents.of(3))
        pantalla(camarero(cobran = true))
        compose.onNodeWithText("Cobrar fiado").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Ana").assertExists()
        compose.onNodeWithText("Luis").assertExists()
        compose.onAllNodesWithText("7,00", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("3,00", substring = true).assertCountEquals(0)

        compose.onNodeWithText("Luis").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Saldo pendiente: 3,00 €").assertExists()
        compose.onAllNodesWithText("7,00", substring = true).assertCountEquals(0)
        compose.onNodeWithText("Entrega (€)").performTextInput("5")
        compose.onNodeWithText("Cambio: 2,00 €").assertExists()
        compose.onNodeWithText("Saldar").performClick()
        compose.waitForIdle()
        val pago = pagos().single()
        assertEquals(MetodoPago.EFECTIVO, pago.formaPago)
        assertEquals(Cents.of(3), pago.importe)
        assertEquals(Ejemplos.CAMARERO_TABLET.empleadoId, pago.empleadoId)
        compose.onNodeWithText("Saldo pendiente: 3,00 €").assertDoesNotExist()
        compose.onNodeWithText("Justificante P-000001 enviado a la impresora · cambio 2,00 €").assertExists()
    }

    @Test
    fun `con el interruptor apagado se ofrece y pide el PIN del encargado`() {
        runBlocking {
            e.abrirCaja()
            e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        }
        conDeuda("Luis", Cents.of(3))
        pantalla(camarero(cobran = false))
        compose.onNodeWithText("Cobrar fiado").performClick()
        compose.onNodeWithText("Luis").performClick()
        compose.onNodeWithText("Tarjeta (manual)").performClick()
        compose.onNodeWithText("Saldar").performClick()
        compose.waitForIdle()
        // Antes del PIN, el número del recibo; «Cobrar» solo con uno válido.
        compose.onNodeWithText("Cobrar").assertIsNotEnabled()
        compose.onNodeWithText("Nº de operación del recibo").performTextInput("48 29 13")
        compose.onNodeWithText("Cobrar").performClick()
        compose.waitForIdle()
        assertTrue(pagos().isEmpty())
        compose.onNodeWithText("PIN del encargado").performTextInput("1234")
        compose.onNodeWithText("Saldar con el PIN").performClick()
        compose.waitForIdle()
        assertEquals(MetodoPago.TARJETA_MANUAL, pagos().single().formaPago)
        assertEquals("482913", e.numerosOperacion.guardadas.single { it.origenId == pagos().single().id }.numero)
    }

    @Test
    fun `quien no puede cobrar no ve Cobrar fiado`() {
        pantalla(PermisosOperador.NADIE)
        compose.onNodeWithText("Cobrar fiado").assertDoesNotExist()
    }

    @Test
    fun `con la caja cerrada ofrece abrirla y después salda`() {
        conDeuda("Luis", Cents.of(3))
        pantalla(camarero(cobran = true))
        compose.onNodeWithText("Cobrar fiado").performClick()
        compose.onNodeWithText("Luis").performClick()
        compose.onNodeWithText("Tarjeta (manual)").performClick()
        compose.onNodeWithText("Saldar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sin recibo").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Importe en caja (€)").performTextInput("100")
        compose.onNodeWithText("Abrir").performClick()
        compose.waitForIdle()
        assertEquals(1, pagos().size)
        assertEquals(1L, pagos().single().justificante)
    }

    private fun enBarra() {
        compose.onNodeWithText("Barra").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `el encargado abre la cuenta de barra eligiendo al cliente y ve lo que debe`() {
        conDeuda("Pepe", Cents.of(4, 20))
        runBlocking { e.nuevoCliente("Ana") }
        pantalla(PermisosOperador.ENCARGADO)
        enBarra()
        compose.onNodeWithText("+ Nueva cuenta").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Ana · sin deuda").assertExists()
        compose.onNodeWithText("Nombre o apodo").performTextInput("pe")
        compose.waitForIdle()
        compose.onNodeWithText("Ana · sin deuda").assertDoesNotExist()
        compose.onNodeWithText("Pepe · debe 4,20 €").performClick()
        compose.waitForIdle()
        assertEquals("Pepe", runBlocking { e.cuentas.cuenta(abierta!!) }!!.nombre)
        compose.onNodeWithText("Cliente de fiado · debe 4,20 €").assertExists()
    }

    @Test
    fun `el camarero elige al cliente en la barra sin ver lo que debe`() {
        conDeuda("Pepe", Cents.of(4, 20))
        pantalla(camarero(cobran = true))
        enBarra()
        compose.onNodeWithText("+ Nueva cuenta").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pepe").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cliente de fiado").assertExists()
        compose.onAllNodesWithText("4,20", substring = true).assertCountEquals(0)
    }

    @Test
    fun `al cobrar fiado se ve lo pendiente y, si se pide, todo el historial`() {
        runBlocking {
            e.abrirCaja()
            val pepe = e.nuevoCliente("Pepe")
            repeat(2) {
                var c = e.abrirBarra("Pepe")
                c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = it + 1)
                c = e.enviar(c.id, c.version)
                e.cobrarACuenta(c.id, c.version, pepe.id)
            }
            e.saldarCliente(pepe.id, Cents.of(1, 50), MetodoPago.EFECTIVO, entregado = Cents.of(2))
        }
        pantalla(PermisosOperador.ENCARGADO)
        compose.onNodeWithText("Cobrar fiado").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pepe · debe 3,00 €").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("2 × Caña").assertExists()
        compose.onNodeWithText("1 × Caña").assertDoesNotExist()
        compose.onNodeWithText("Ver todo el historial (3)").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("1 × Caña").assertExists()
        compose.onNodeWithText("Pagado").assertExists()
        compose.onNodeWithText("Pago P-000001", substring = true).assertExists()
    }
}
