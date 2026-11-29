package es.laterraza.tpv.ui.core.sala

import android.app.Application
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.MotivoCajon
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.personal.AjustesPermisos
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.ui.core.acceso.PermisosOperador
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.gestion.ConsultarEmisor
import es.laterraza.tpv.application.lan.EstadoServidor
import es.laterraza.tpv.application.pantalla.ExtrasCaja
import es.laterraza.tpv.application.pantalla.PuertoSalaLocal
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.avisos.AvisosImpresionViewModel
import es.laterraza.tpv.ui.core.avisos.avisosStockVacios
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

    private val quien = QuienCambiable()
    private val e = Escenario(quien = quien).also { it.almacenPin.pin = "1234" }
    private var cambios = 0
    private var fichajes = 0

    private val encargado = Operador(SesionEncargado.ENCARGADO_ID, "Encargado", RolEmpleado.ENCARGADO)
    private val paco = Operador(Ejemplos.CAMARERO_TABLET.empleadoId, "Paco", RolEmpleado.CAMARERO)

    /** Como camarero: los casos de uso firman con él y la pantalla oculta lo que no le toca. */
    private fun comoCamarero(): Operador {
        quien.actor = Ejemplos.CAMARERO_TABLET
        return paco
    }

    private fun permisosDe(op: Operador) = PermisosOperador(
        op.rol,
        AjustesPermisos(
            camarerosCobran = e.ajustes.flujo.value[Ajuste.CAMAREROS_COBRAN] != "0",
            camarerosAbrenCajon = e.ajustes.flujo.value[Ajuste.CAMAREROS_ABREN_CAJON] != "0",
        ),
    )

    private fun pantalla(op: Operador = encargado) {
        val sala = SalaViewModel(
            PuertoSalaLocal(e.catalogo, e.cuentas, e.abrirMesa, e.abrirBarra),
            ExtrasCaja(ConsultarEmisor(e.emisores), e.abrirCajon, e.trabajos),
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
                operador = op, permisos = permisosDe(op),
                alAbrirCuenta = {}, alTickets = {}, alGestion = {}, alDatosFiscales = {},
                alExportarCopia = {},
                alCambiarPersona = { cambios++ }, alFichar = { fichajes++ }, alSalir = {},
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
    fun `el cajón ofrece los tres motivos, pide nota con Otro y el encargado no escribe PIN`() {
        runBlocking { e.abrirCaja(Cents.of(150)); e.configurarCaja() }
        pantalla()
        compose.onNodeWithText("Abrir cajón").performClick()
        compose.onNodeWithText("Dar cambio").assertExists()
        compose.onNodeWithText("Error en un cobro").assertExists()
        compose.onNodeWithText("Otro").assertExists()
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText("Nota").assertDoesNotExist()
        compose.onNodeWithText("Abrir").assertIsNotEnabled()
        compose.onNodeWithText("Otro").performClick()
        compose.onNodeWithText("Nota").assertExists()
        compose.onNodeWithText("Abrir").assertIsNotEnabled()
        compose.onNodeWithText("Nota").performTextInput("Cambio de rollo")
        compose.onNodeWithText("Abrir").assertIsEnabled()
        compose.onNodeWithText("Abrir").performClick()
        compose.waitForIdle()
        val evento = e.auditoria.eventos.last { it.tipo == TipoEvento.CAJON_ABIERTO }
        assertEquals(MotivoCajon.OTRO.name, evento.datos["motivoCajon"])
        assertEquals("Cambio de rollo", evento.datos["nota"])
        compose.onNodeWithText("Dar cambio").assertDoesNotExist()
    }

    @Test
    fun `el camarero abre el cajón sin PIN con el interruptor encendido`() {
        runBlocking { e.abrirCaja(Cents.of(150)); e.configurarCaja() }
        pantalla(comoCamarero())
        compose.onNodeWithText("Abrir cajón").performClick()
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText("Dar cambio").performClick()
        compose.onNodeWithText("Abrir").performClick()
        compose.waitForIdle()
        val evento = e.auditoria.eventos.last { it.tipo == TipoEvento.CAJON_ABIERTO }
        assertEquals(Ejemplos.CAMARERO_TABLET.empleadoId, evento.empleadoId)
    }

    @Test
    fun `con el interruptor apagado el camarero abre el cajón con el PIN del encargado`() {
        runBlocking { e.abrirCaja(Cents.of(150)); e.configurarCaja(); e.ajustes.guardar(Ajuste.CAMAREROS_ABREN_CAJON, "0") }
        pantalla(comoCamarero())
        compose.onNodeWithText("Abrir cajón").performClick()
        compose.onNodeWithText("Dar cambio").performClick()
        compose.onNodeWithText("Abrir").assertIsNotEnabled()
        compose.onNodeWithText("PIN del encargado").performTextInput("1234")
        compose.onNodeWithText("Abrir").performClick()
        compose.waitForIdle()
        val evento = e.auditoria.eventos.last { it.tipo == TipoEvento.CAJON_ABIERTO }
        assertEquals(Ejemplos.CAMARERO_TABLET.empleadoId, evento.empleadoId)
        assertEquals(SesionEncargado.ENCARGADO_ID, evento.datos["autorizadoPor"])
    }

    @Test
    fun `el nombre de quien está sale arriba y ofrece cambiar de persona`() {
        pantalla(comoCamarero())
        compose.onNodeWithText("PACO ▾").performClick()
        compose.onNodeWithText("Cambiar de persona").performClick()
        assertEquals(1, cambios)
    }

    @Test
    fun `el menú del nombre ofrece fichar`() {
        pantalla(comoCamarero())
        compose.onNodeWithText("PACO ▾").performClick()
        compose.onNodeWithText("Fichar").performClick()
        assertEquals(1, fichajes)
        assertEquals(0, cambios)
    }

    @Test
    fun `el camarero no ve Gestión, ni Informe X ni Cerrar caja`() {
        runBlocking { e.abrirCaja(Cents.of(150)) }
        pantalla(comoCamarero())
        compose.onNodeWithText("Gestión").assertDoesNotExist()
        compose.onNodeWithText("Caja").performClick()
        compose.onNodeWithText("Movimiento de caja").assertExists()
        compose.onNodeWithText("Informe X").assertDoesNotExist()
        compose.onNodeWithText("Cerrar caja").assertDoesNotExist()
    }

    @Test
    fun `el encargado ve Gestión`() {
        pantalla()
        compose.onNodeWithText("Gestión").assertExists()
        compose.onNodeWithText("ENCARGADO ▾").assertExists()
    }

    @Test
    fun `una salida de dinero pide el PIN al camarero`() {
        runBlocking { e.abrirCaja(Cents.of(150)) }
        pantalla(comoCamarero())
        compose.onNodeWithText("Caja").performClick()
        compose.onNodeWithText("Movimiento de caja").performClick()
        compose.onNodeWithText("Salida").performClick()
        compose.onNodeWithText("PIN del encargado").assertExists()
    }

    @Test
    fun `el encargado apunta una salida sin PIN`() {
        runBlocking { e.abrirCaja(Cents.of(150)) }
        pantalla()
        compose.onNodeWithText("Caja").performClick()
        compose.onNodeWithText("Movimiento de caja").performClick()
        compose.onNodeWithText("Salida").performClick()
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
    }

    @Test
    fun `el encargado saca el informe X sin escribir el PIN`() {
        runBlocking { e.abrirCaja(Cents.of(150)); e.configurarCaja() }
        pantalla()
        // Con la impresora dada de alta, su chip también se llama «Caja»: se pulsa el botón.
        compose.onNode(hasText("Caja") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).performClick()
        compose.onNodeWithText("Informe X").performClick()
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText("Imprimir").performClick()
        compose.waitForIdle()
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.INFORME_X })
    }

    @Test
    fun `con la caja de otra jornada Abrir cajón enseña el diálogo y el encargado va a cerrarla`() {
        runBlocking { e.abrirCaja(Cents.of(150)); e.configurarCaja() }
        e.reloj.ts += 86_400_000L
        pantalla()
        compose.onNodeWithText("Abrir cajón").performClick()
        compose.onNodeWithText("Dar cambio").performClick()
        compose.onNodeWithText("Abrir").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Caja sin cerrar").assertExists()
        compose.onNodeWithText("Hay una caja sin cerrar del día", substring = true).assertExists()
        compose.onNodeWithText("Ciérrala en Caja › Cerrar caja.").assertExists()
        assertEquals(0, e.trabajos.flujo.value.size)
        compose.onNodeWithText("Cerrar caja").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Caja sin cerrar").assertDoesNotExist()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
    }

    @Test
    fun `con la caja de otra jornada el camarero ve el diálogo solo con Entendido`() {
        runBlocking { e.abrirCaja(Cents.of(150)); e.configurarCaja() }
        e.reloj.ts += 86_400_000L
        pantalla(comoCamarero())
        compose.onNodeWithText("Abrir cajón").performClick()
        compose.onNodeWithText("Dar cambio").performClick()
        compose.onNodeWithText("Abrir").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Avisa al encargado para que la cierre en Caja › Cerrar caja.").assertExists()
        compose.onNodeWithText("Cerrar caja").assertDoesNotExist()
        compose.onNodeWithText("Entendido").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Caja sin cerrar").assertDoesNotExist()
    }
}
