package es.laterraza.tpv.ui.core.sala

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.gestion.ConsultarEmisor
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.lan.EstadoServidor
import es.laterraza.tpv.application.pantalla.ExtrasCaja
import es.laterraza.tpv.application.pantalla.PuertoSalaLocal
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.domain.apagado.EstadoBateria
import es.laterraza.tpv.domain.personal.AjustesPermisos
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.acceso.PermisosOperador
import es.laterraza.tpv.ui.core.avisos.AvisosImpresionViewModel
import es.laterraza.tpv.ui.core.avisos.avisosStockVacios
import es.laterraza.tpv.ui.core.caja.CajaViewModel
import es.laterraza.tpv.ui.core.caja.CasosDeCaja
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/** La banda de batería de la Sala (fase 7, entrega 3): solo con la caja abierta y la tablet sin enchufar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class BandaBateriaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario()
    private val encargado = Operador(SesionEncargado.ENCARGADO_ID, "Encargado", RolEmpleado.ENCARGADO)
    private val bateria = MutableStateFlow<EstadoBateria?>(EstadoBateria(82, false))

    /** El ciclo de vida de la Sala, para taparla y destaparla. */
    private class CicloDePantalla : LifecycleOwner {
        val registro = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registro
    }

    private val ciclo = CicloDePantalla()

    private fun pantalla(flujo: Flow<EstadoBateria?> = bateria, servidor: EstadoServidor = EstadoServidor.Parado) {
        val sala = SalaViewModel(
            PuertoSalaLocal(e.catalogo, e.cuentas, e.abrirMesa, e.abrirBarra),
            ExtrasCaja(ConsultarEmisor(e.emisores), e.abrirCajon, e.trabajos),
        )
        val caja = CajaViewModel(CasosDeCaja(e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta, e.anadirNumeroOperacion))
        val impresion = AvisosImpresionViewModel(
            e.salud, e.impresoras, e.ajustes, e.catalogo, e.trabajos, e.sinImprimir,
            {}, e.reimprimirFallido, flowOf(e.reloj.ahora()), e.reloj,
        )
        val avisosStock = avisosStockVacios()
        val estadoServidor = MutableStateFlow(servidor)
        val permisos = PermisosOperador(encargado.rol, AjustesPermisos(camarerosCobran = true, camarerosAbrenCajon = true))
        ciclo.registro.currentState = Lifecycle.State.RESUMED
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides ciclo) {
                SalaPantalla(
                    sala, caja, impresion, avisosStock, estadoServidor, e.reloj,
                    bateria = flujo,
                    operador = encargado, permisos = permisos,
                    alAbrirCuenta = {}, alTickets = {}, alGestion = {}, alDatosFiscales = {},
                    alExportarCopia = {},
                    alCambiarPersona = {}, alFichar = {}, alSalir = {},
                )
            }
        }
        compose.waitForIdle()
    }

    private fun cambia(estado: EstadoBateria?) {
        bateria.value = estado
        compose.waitForIdle()
    }

    private fun sinBanda() {
        compose.onAllNodesWithText("Caja desenchufada", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Batería baja", substring = true).assertCountEquals(0)
    }

    @Test
    fun `con la caja abierta y desenchufada se ve la batería que queda`() {
        runBlocking { e.abrirCaja() }
        pantalla()
        compose.onNodeWithText("Caja desenchufada · batería 82 %").assertExists()
    }

    @Test
    fun `la banda sigue al porcentaje y pide enchufar ya cuando queda poca`() {
        runBlocking { e.abrirCaja() }
        pantalla()
        cambia(EstadoBateria(28, false))
        compose.onNodeWithText("Batería baja: 28 %. Enchufa la caja ya").assertExists()
        compose.onNodeWithText("Caja desenchufada · batería 82 %").assertDoesNotExist()
    }

    @Test
    fun `al enchufar la caja la banda desaparece`() {
        runBlocking { e.abrirCaja() }
        pantalla()
        cambia(EstadoBateria(28, false))
        compose.onNodeWithText("Batería baja: 28 %. Enchufa la caja ya").assertExists()
        cambia(EstadoBateria(28, true))
        sinBanda()
    }

    @Test
    fun `con la caja cerrada no hay banda y sale al abrirla`() {
        bateria.value = EstadoBateria(10, false)
        pantalla()
        sinBanda()
        runBlocking { e.abrirCaja() }
        compose.waitForIdle()
        compose.onNodeWithText("Batería baja: 10 %. Enchufa la caja ya").assertExists()
    }

    @Test
    fun `sin dato de la batería no hay banda`() {
        runBlocking { e.abrirCaja() }
        bateria.value = null
        pantalla()
        sinBanda()
        cambia(EstadoBateria(82, false))
        compose.onNodeWithText("Caja desenchufada · batería 82 %").assertExists()
        cambia(null)
        sinBanda()
    }

    @Test
    fun `si leer la batería falla la Sala se ve, no hay banda y queda en el log`() {
        runBlocking { e.abrirCaja() }
        pantalla(flow { error("sin batería") })
        compose.onNodeWithText("Sala").assertExists()
        compose.onNodeWithText("Faltan los datos fiscales del bar").assertExists()
        sinBanda()
        compose.onNodeWithText("Caja").performClick()
        compose.onNodeWithText("Movimiento de caja").assertExists()
        assertTrue(ShadowLog.getLogs().any { it.tag == "SalaPantalla" && it.throwable?.message == "sin batería" })
    }

    @Test
    fun `si la batería falla después de un dato la banda no se queda fija`() {
        runBlocking { e.abrirCaja() }
        val fallo = CompletableDeferred<Unit>()
        pantalla(
            flow {
                emit(EstadoBateria(82, false))
                fallo.await()
                error("se acabó la batería")
            },
        )
        compose.onNodeWithText("Caja desenchufada · batería 82 %").assertExists()
        compose.runOnIdle { fallo.complete(Unit) }
        compose.waitForIdle()
        sinBanda()
        compose.onNodeWithText("Sala").assertExists()
    }

    @Test
    fun `la banda va la primera y no se puede pulsar`() {
        runBlocking { e.abrirCaja() }
        pantalla(servidor = EstadoServidor.Fallo("puerto ocupado"))
        val banda = compose.onNodeWithText("Caja desenchufada · batería 82 %")
        banda.assertHasNoClickAction()
        val arriba = banda.getUnclippedBoundsInRoot().top
        assertTrue(arriba < compose.onNodeWithText("Faltan los datos fiscales del bar").getUnclippedBoundsInRoot().top)
        assertTrue(arriba < compose.onNodeWithText("Las comanderas no pueden conectarse").getUnclippedBoundsInRoot().top)
    }

    @Test
    fun `la batería solo se escucha mientras la Sala se ve`() {
        runBlocking { e.abrirCaja() }
        pantalla()
        assertEquals(1, bateria.subscriptionCount.value)
        compose.runOnIdle { ciclo.registro.currentState = Lifecycle.State.CREATED }
        compose.waitForIdle()
        assertEquals(0, bateria.subscriptionCount.value)
        bateria.value = EstadoBateria(28, false)
        compose.runOnIdle { ciclo.registro.currentState = Lifecycle.State.RESUMED }
        compose.waitForIdle()
        assertEquals(1, bateria.subscriptionCount.value)
        compose.onNodeWithText("Batería baja: 28 %. Enchufa la caja ya").assertExists()
    }

    @Test
    fun `al redibujar la Sala no se vuelve a escuchar la batería`() {
        runBlocking { e.abrirCaja() }
        var veces = 0
        pantalla(
            flow {
                veces++
                emitAll(bateria)
            },
        )
        cambia(EstadoBateria(70, false))
        cambia(EstadoBateria(28, false))
        compose.onNodeWithText("Caja").performClick()
        compose.waitForIdle()
        assertEquals(1, veces)
    }
}
