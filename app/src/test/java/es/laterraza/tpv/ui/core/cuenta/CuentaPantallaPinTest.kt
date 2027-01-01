package es.laterraza.tpv.ui.core.cuenta

import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.pantalla.CasosCuenta
import es.laterraza.tpv.application.pantalla.GestionCuenta
import es.laterraza.tpv.application.pantalla.PuertoCuentaLocal
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.OfertaDelDia
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.avisos.AvisosImpresionViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La cuenta de la tablet: el encargado identificado invita y anula sin escribir su PIN (spec de roles y permisos,
 * §3 y §5); un camarero sigue necesitando el del encargado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class CuentaPantallaPinTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }

    private val encargado = Operador(SesionEncargado.ENCARGADO_ID, "Encargado", RolEmpleado.ENCARGADO)
    private val camarero = Operador("emp-camarero", "Camarero", RolEmpleado.CAMARERO)

    private val tic = MutableStateFlow(e.reloj.ts)

    private lateinit var cuentaId: String

    /** Mesa I1 con una Caña enviada, y la Cuenta de la tablet con [operador] identificado. */
    private fun montar(operador: Operador) {
        val puerto = PuertoCuentaLocal(
            e.catalogo, e.cuentas,
            CasosCuenta(e.anadir, e.anotar, e.enviar, e.marchar, e.servir, e.precuenta, e.anularLinea, e.invitar, e.anularCuenta, e.cambiarCantidad),
            GestionCuenta(e.calendario, e.agotados, e.ofertas, e.ajustes, e.sesion, e.reloj, e.zona, e.marcarAgotado, e.quitarAgotado),
            tic,
            quien = e.quien,
            operador = MutableStateFlow(operador),
        )
        cuentaId = runBlocking {
            var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
            c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
            e.enviar(c.id, c.version).id
        }
        val vm = CuentaViewModel(puerto)
        val impresion = AvisosImpresionViewModel(
            e.salud, e.impresoras, e.ajustes, e.catalogo, e.trabajos, e.sinImprimir,
            {}, e.reimprimirFallido, flowOf(e.reloj.ahora()), e.reloj,
        )
        compose.setContent { CuentaPantalla(vm, impresion, cuentaId, alVolver = {}, alCobrar = {}, alAnulada = {}) }
        compose.waitForIdle()
    }

    @Test
    fun `al caducar lo de fuera de carta, su familia elegida deja paso a la primera`() {
        val plato = Ejemplos.SECRETO.copy(fueraDeCarta = true)
        e.catalogo.carta.value = e.catalogo.carta.value.let { c -> c.copy(productos = c.productos.map { if (it.id == plato.id) plato else it }) }
        val hasta = e.reloj.ts + 60_000
        runBlocking { e.ofertas.marcar(OfertaDelDia("of-1", plato.id, e.reloj.ts, hasta, "emp-encargado")) }
        montar(encargado)
        compose.onNodeWithText("Fuera de carta").performClick()
        compose.onNodeWithText("Secreto ibérico").assertExists()

        e.reloj.ts = hasta
        tic.value = hasta
        compose.waitForIdle()
        compose.onNodeWithText("Fuera de carta").assertDoesNotExist()
        compose.onNodeWithText("Secreto ibérico").assertDoesNotExist()
        compose.onNodeWithText("Caña").assertExists()
    }

    private fun fueraDeCarta() {
        val plato = Ejemplos.SECRETO.copy(fueraDeCarta = true)
        e.catalogo.carta.value = e.catalogo.carta.value.let { c -> c.copy(productos = c.productos.map { if (it.id == plato.id) plato else it }) }
    }

    private fun ofrecer(id: String, hasta: Long) {
        runBlocking { e.ofertas.marcar(OfertaDelDia(id, Ejemplos.SECRETO.id, e.reloj.ts, hasta, "emp-encargado")) }
        compose.waitForIdle()
    }

    @Test
    fun `ofrecer el primer plato del día no cambia la familia que se está viendo`() {
        fueraDeCarta()
        montar(encargado)
        compose.onNodeWithText("Caña").assertExists()
        val hasta = e.reloj.ts + 60_000
        ofrecer("of-1", hasta)
        compose.onNodeWithText("Fuera de carta").assertExists()
        compose.onNodeWithText("Caña").assertExists()
        compose.onNodeWithText("Secreto ibérico").assertDoesNotExist()

        // Elegida y caducada, deja paso a la primera; si vuelve a haberla, tampoco se cambia sola.
        compose.onNodeWithText("Fuera de carta").performClick()
        compose.onNodeWithText("Secreto ibérico").assertExists()
        e.reloj.ts = hasta
        tic.value = hasta
        compose.waitForIdle()
        ofrecer("of-2", hasta + 60_000)
        compose.onNodeWithText("Fuera de carta").assertExists()
        compose.onNodeWithText("Caña").assertExists()
        compose.onNodeWithText("Secreto ibérico").assertDoesNotExist()
    }

    @Test
    fun `una cuenta que se abre con algo ofrecido empieza por Fuera de carta`() {
        fueraDeCarta()
        ofrecer("of-1", e.reloj.ts + 60_000)
        montar(encargado)
        compose.onNodeWithText("Secreto ibérico").assertExists()
        compose.onNodeWithText("Caña").assertDoesNotExist()
    }

    private fun abrirLinea() {
        compose.onNodeWithText("1 × Caña").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `con el encargado identificado invitar no pide PIN y el botón se activa con el motivo`() {
        montar(encargado)
        abrirLinea()
        compose.onNodeWithText("Invitar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Invitar: Caña").assertExists()
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onAllNodesWithText("Invitar").onLast().assertIsNotEnabled()
        compose.onNodeWithText("Motivo").performTextInput("Cumpleaños")
        compose.onAllNodesWithText("Invitar").onLast().assertIsEnabled().performClick()
        compose.waitForIdle()
        assertTrue(runBlocking { e.cuenta(cuentaId) }.lineas.single().esInvitacion)
    }

    @Test
    fun `con el encargado identificado anular una línea enviada no pide PIN`() {
        montar(encargado)
        abrirLinea()
        compose.onNodeWithText("Anular").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Anular: Caña").assertExists()
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText(MOTIVO_SIN_NOTA).performClick()
        compose.onAllNodesWithText("Anular").onLast().assertIsEnabled().performClick()
        compose.waitForIdle()
        assertTrue(!runBlocking { e.cuenta(cuentaId) }.lineas.single().viva)
    }

    @Test
    fun `con el encargado identificado anular la cuenta no pide PIN`() {
        montar(encargado)
        compose.onNodeWithText("Anular cuenta").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Anular toda la cuenta").assertExists()
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        compose.onNodeWithText(MOTIVO_SIN_NOTA).performClick()
        compose.onAllNodesWithText("Anular").onLast().assertIsEnabled()
    }

    @Test
    fun `un camarero invita con el PIN del encargado`() {
        montar(camarero)
        abrirLinea()
        compose.onNodeWithText("Invitar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("PIN del encargado").assertExists()
        compose.onNodeWithText("Motivo").performTextInput("Cumpleaños")
        compose.onAllNodesWithText("Invitar").onLast().assertIsNotEnabled()
    }

    @Test
    fun `un camarero anula una línea enviada y la cuenta con el PIN del encargado`() {
        montar(camarero)
        abrirLinea()
        compose.onNodeWithText("Anular").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("PIN del encargado").assertExists()
        compose.onNodeWithText(MOTIVO_SIN_NOTA).performClick()
        compose.onAllNodesWithText("Anular").onLast().assertIsNotEnabled()
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Anular cuenta").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("PIN del encargado").assertExists()
        compose.onNodeWithText(MOTIVO_SIN_NOTA).performClick()
        compose.onAllNodesWithText("Anular").onLast().assertIsNotEnabled()
    }

    private companion object {
        const val MOTIVO_SIN_NOTA = "Rotura o caída"
    }
}
