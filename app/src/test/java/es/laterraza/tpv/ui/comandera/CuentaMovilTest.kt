package es.laterraza.tpv.ui.comandera

import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.application.personal.Operador
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.abrirCaja
import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.FakeCatalogo
import es.laterraza.tpv.application.pantalla.CartaVigente
import es.laterraza.tpv.application.pantalla.CasosCuenta
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.application.pantalla.GestionCuenta
import es.laterraza.tpv.application.pantalla.PuertoCuenta
import es.laterraza.tpv.application.pantalla.PuertoCuentaLocal
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.OfertaDelDia
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.MostrarMensaje
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.cuenta.CuentaViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CuentaMovilTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    /** El Secreto lleva lácteos: su línea y su plato enseñan ⚠. */
    private val secreto = Ejemplos.SECRETO.copy(alergenos = setOf(Alergeno.LACTEOS))
    private val e = Escenario(FakeCatalogo(listOf(Ejemplos.CANA, Ejemplos.ENSALADA, secreto))).also { runBlocking { it.abrirCaja() } }
    private val tic = MutableStateFlow(e.reloj.ts)

    /** El estado solo se calcula con alguien mirando: este recolector hace de pantalla. */
    private val pantalla = CoroutineScope(Dispatchers.Unconfined)

    @After
    fun cerrarPantalla() = pantalla.cancel()

    /** El puerto de la tablet, con la conexión, el rol y la anulación de la cuenta que pide cada prueba. */
    private class PuertoMovil(
        private val base: PuertoCuenta,
        override val conexion: StateFlow<EstadoConexion>,
        private val sinPin: Boolean,
        private val encargado: Boolean,
        private val exigePinAlAnular: Boolean = false,
    ) : PuertoCuenta by base {
        val pinesAnularCuenta = mutableListOf<String?>()
        var puertaMarchar: CompletableDeferred<Unit>? = null
        var errorAlMarchar: ErrorCuenta? = null
        override suspend fun marchar(c: Cuenta, paseId: String): Cuenta {
            puertaMarchar?.await()
            errorAlMarchar?.let { throw it }
            return base.marchar(c, paseId)
        }
        override fun autorizaSinPin(): Boolean = sinPin
        override fun observarCarta(): Flow<CartaVigente> = base.observarCarta().map { it.copy(puedeMarcarAgotado = encargado) }
        override suspend fun anularCuenta(c: Cuenta, motivoId: String, nota: String?, pin: String?): Cuenta {
            pinesAnularCuenta += pin
            if (exigePinAlAnular && pin == null) throw ErrorCuenta.PinNecesario()
            return c
        }
    }

    private lateinit var puerto: PuertoMovil
    private var anulada = false

    private fun puertoLocal() = PuertoCuentaLocal(
        e.catalogo, e.cuentas,
        CasosCuenta(
            e.anadir, e.anotar, e.enviar, e.marchar, e.servir,
            e.precuenta, e.anularLinea, e.invitar, e.anularCuenta, e.cambiarCantidad,
        ),
        GestionCuenta(e.calendario, e.agotados, e.ofertas, e.ajustes, e.sesion, e.reloj, e.zona, e.marcarAgotado, e.quitarAgotado),
        tic,
        quien = e.quien,
        operador = MutableStateFlow(Operador(SesionEncargado.ENCARGADO_ID, "Encargado", RolEmpleado.ENCARGADO)),
    )

    @Test
    fun `abrir una cuenta sin conexión enseña la banda mientras espera y se puede volver`() {
        // Sin red la cuenta no llega nunca: la espera no acaba sola.
        val sinRed = object : PuertoCuenta by puertoLocal() {
            override fun observarCuenta(id: String): Flow<Cuenta?> = emptyFlow()
        }
        val vm = CuentaViewModel(sinRed)
        pantalla.launch { vm.estado.collect {} }
        var vuelta = false
        compose.setContent {
            CuentaMovil(
                vm, "c-1", remember { SnackbarHostState() },
                bandas = { BandaConexion(EstadoConexion.SIN_CONEXION) },
                alPedirVolver = { vuelta = true }, alAnulada = {},
            )
        }
        compose.onNodeWithText("Sin conexión con la caja. Lo que añadas se guarda en el móvil").assertExists()
        compose.onNodeWithContentDescription("Volver").performClick()
        assertTrue(vuelta)
    }

    /** Mesa I1 con una Caña marchada y un Secreto en espera, y la Cuenta del móvil en pantalla. */
    private fun montar(conexion: EstadoConexion = EstadoConexion.CONECTADO, sinPin: Boolean = false, encargado: Boolean = false, exigePinAlAnular: Boolean = false, sinEnviarEnCaja: Int = 0, platoDeLaCaja: Pair<String, String> = Ejemplos.ENSALADA.id to "fmt-ensalada") {
        puerto = PuertoMovil(puertoLocal(), MutableStateFlow(conexion), sinPin, encargado, exigePinAlAnular)
        val vm = CuentaViewModel(puerto)
        pantalla.launch { vm.estado.collect {} }
        val id = runBlocking { e.abrirMesa(Ejemplos.I1.id, comensales = 2).id }
        vm.abrir(id)
        vm.anadir(Ejemplos.CANA.id, "fmt-cana")
        vm.anadir(secreto.id, "fmt-secreto-racion")
        vm.enviar()
        // Líneas pedidas en la caja (actor «core») que siguen sin enviar.
        repeat(sinEnviarEnCaja) { vm.anadir(platoDeLaCaja.first, platoDeLaCaja.second) }
        compose.setContent {
            // Como ComanderaRaiz: un solo MostrarMensaje; el SnackbarHost del Scaffold queda detrás de la hoja,
            // así que aquí solo se comparte el estado y el aviso ha de salir dentro de la hoja.
            val avisos = remember { SnackbarHostState() }
            MostrarMensaje(vm, avisos)
            CuentaMovil(vm, id, avisos, bandas = { BandaConexion(conexion) }, alPedirVolver = {}, alAnulada = { anulada = true })
        }
    }

    /**
     * La pantalla de Robolectric (320×470) deja las últimas filas de la hoja fuera de la ventana, donde
     * no llega un toque, y con un tamaño de móvil los diálogos con campo de texto no quedan nunca en
     * reposo: se lanza la acción de pulsar del nodo, la misma que dispara el toque.
     */
    private fun SemanticsNodeInteraction.tocar() {
        performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    private fun abrirHoja() {
        compose.onNodeWithText("Toca para ver la cuenta").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `ofrecer el primer plato del día no cambia la familia que se está viendo`() {
        val delDia = Ejemplos.ENSALADA.copy(fueraDeCarta = true)
        e.catalogo.carta.value = e.catalogo.carta.value.let { c -> c.copy(productos = c.productos.map { if (it.id == delDia.id) delDia else it }) }
        montar()
        compose.onNodeWithText("Fuera de carta").assertDoesNotExist()
        compose.onNodeWithText("Caña").assertExists()

        runBlocking { e.ofertas.marcar(OfertaDelDia("of-1", delDia.id, e.reloj.ts, e.reloj.ts + 60_000, "emp-encargado")) }
        compose.waitForIdle()
        compose.onNodeWithText("Fuera de carta").assertExists()
        compose.onNodeWithText("Caña").assertExists()
        compose.onNodeWithText("Ensalada mixta").assertDoesNotExist()
    }

    @Test
    fun `la hoja ofrece marchar los Segundos y no ofrece cobrar`() {
        montar()
        abrirHoja()
        compose.onNodeWithText("Marchar Segundos").assertExists()
        compose.onNodeWithText("⋮ Cuenta").tocar()
        compose.onNodeWithText("Precuenta").assertExists()
        compose.onNodeWithText("Anular cuenta").assertExists()
        compose.onAllNodesWithText("Cobrar", substring = true).assertCountEquals(0)
    }

    @Test
    fun `tocar una línea enviada abre el diálogo con sus alérgenos`() {
        montar()
        abrirHoja()
        compose.onAllNodesWithContentDescription("Tiene alérgenos").assertCountEquals(1)
        compose.onNodeWithText("Secreto", substring = true).tocar()
        compose.onNodeWithText("Alérgenos", substring = true).assertExists()
        compose.onNodeWithText("Anular").assertExists()
    }

    @Test
    fun `con sesión de encargado invitar no pide PIN`() {
        montar(sinPin = true)
        abrirHoja()
        compose.onNodeWithText("Secreto", substring = true).tocar()
        compose.onNodeWithText("Invitar").tocar()
        compose.onNodeWithText("Motivo").assertExists()
        compose.onAllNodesWithText("PIN del encargado", substring = true).assertCountEquals(0)
    }

    @Test
    fun `un camarero invita con el PIN del encargado`() {
        montar()
        abrirHoja()
        compose.onNodeWithText("Secreto", substring = true).tocar()
        compose.onNodeWithText("Invitar").tocar()
        compose.onNodeWithText("PIN del encargado").assertExists()
    }

    @Test
    fun `con sesión de encargado anular la cuenta no manda PIN y vuelve a la sala`() {
        montar(sinPin = true)
        abrirHoja()
        compose.onNodeWithText("⋮ Cuenta").tocar()
        compose.onNodeWithText("Anular cuenta").tocar()
        compose.onAllNodesWithText("PIN del encargado", substring = true).assertCountEquals(0)
        compose.onNodeWithText(Ejemplos.ERROR_AL_PEDIR.texto).tocar()
        compose.onNodeWithText("Anular").tocar()
        assertEquals(listOf<String?>(null), puerto.pinesAnularCuenta)
        assertTrue(anulada)
    }

    @Test
    fun `si la caja pide el PIN aunque la sesión parezca de encargado, el diálogo enseña el campo`() {
        montar(sinPin = true, exigePinAlAnular = true)
        abrirHoja()
        compose.onNodeWithText("⋮ Cuenta").tocar()
        compose.onNodeWithText("Anular cuenta").tocar()
        compose.onAllNodesWithText("PIN del encargado", substring = true).assertCountEquals(0)
        compose.onNodeWithText(Ejemplos.ERROR_AL_PEDIR.texto).tocar()
        compose.onNodeWithText("Anular").tocar()
        compose.onNodeWithText("PIN del encargado").assertExists()
        assertTrue(!anulada)
    }

    @Test
    fun `sin conexión marchar y el menú de la cuenta salen desactivados`() {
        montar(conexion = EstadoConexion.SIN_CONEXION)
        abrirHoja()
        compose.onNodeWithText("Marchar Segundos").assertIsNotEnabled()
        compose.onNodeWithText("⋮ Cuenta").assertIsNotEnabled()
    }

    @Test
    fun `buscando la caja la banda aparece y las órdenes salen desactivadas`() {
        montar(conexion = EstadoConexion.BUSCANDO)
        compose.onNodeWithText("Buscando la caja…").assertExists()
        abrirHoja()
        compose.onNodeWithText("Marchar Segundos").assertIsNotEnabled()
        compose.onNodeWithText("⋮ Cuenta").assertIsNotEnabled()
    }

    @Test
    fun `conectado no hay banda y las órdenes siguen activas`() {
        montar()
        compose.onNodeWithText("Buscando la caja…").assertDoesNotExist()
        abrirHoja()
        compose.onNodeWithText("Marchar Segundos").assertIsEnabled()
    }

    @Test
    fun `sin conexión los botones de una línea enviada salen desactivados`() {
        montar(conexion = EstadoConexion.SIN_CONEXION)
        abrirHoja()
        compose.onNodeWithText("Secreto", substring = true).tocar()
        compose.onNodeWithText("Anular").assertIsNotEnabled()
        compose.onNodeWithText("Invitar").assertIsNotEnabled()
    }

    @Test
    fun `un camarero no tiene menú de agotados con pulsación larga`() {
        montar()
        compose.onNodeWithText("Caña").performTouchInput { longClick() }
        compose.onAllNodesWithText("Marcar agotado").assertCountEquals(0)
    }

    @Test
    fun `un encargado marca agotado con pulsación larga`() {
        montar(encargado = true)
        compose.onNodeWithText("Caña").performTouchInput { longClick() }
        compose.onNodeWithText("Marcar agotado").tocar()
        assertTrue(e.agotados.todos.value.any { it.productoId == Ejemplos.CANA.id })
    }

    @Test
    fun `una línea sin enviar de la caja sale de solo lectura en la hoja`() {
        montar(sinEnviarEnCaja = 1)
        abrirHoja()
        compose.onNodeWithText("Sin enviar (en la caja)", substring = true).assertExists()
        compose.onAllNodesWithText("Nota").assertCountEquals(0)
        compose.onAllNodesWithText("Quitar").assertCountEquals(0)
        compose.onNodeWithText("Ensalada", substring = true).assertHasNoClickAction()
    }

    @Test
    fun `una línea sin enviar de la caja con alérgenos enseña el aviso`() {
        montar(sinEnviarEnCaja = 1, platoDeLaCaja = secreto.id to "fmt-secreto-racion")
        abrirHoja()
        // La del Secreto enviado y la del Secreto pedido en la caja.
        compose.onAllNodesWithContentDescription("Tiene alérgenos").assertCountEquals(2)
    }

    @Test
    fun `con una orden en camino la hoja enseña la espera`() {
        montar()
        puerto.puertaMarchar = CompletableDeferred()
        abrirHoja()
        compose.onAllNodesWithTag("progreso-hoja").assertCountEquals(0)
        compose.onNodeWithText("Marchar Segundos").tocar()
        compose.onNodeWithTag("progreso-hoja").assertExists()
        puerto.puertaMarchar!!.complete(Unit)
        compose.waitForIdle()
        compose.onAllNodesWithTag("progreso-hoja").assertCountEquals(0)
    }

    @Test
    fun `el menú de la cuenta está a mano aunque la cuenta sea larga`() {
        montar(sinEnviarEnCaja = 40)
        abrirHoja()
        compose.onNodeWithText("⋮ Cuenta").assertExists()
        compose.onNodeWithText("Marchar Segundos").assertExists()
    }

    @Test
    fun `con la hoja abierta el aviso de una orden fallida sale dentro de la hoja`() {
        montar()
        puerto.errorAlMarchar = ErrorCuenta.CuentaModificada(1, 2)
        abrirHoja()
        compose.onNodeWithText("Marchar Segundos").tocar()
        val aviso = compose.onNodeWithText("La cuenta ha cambiado", substring = true)
        aviso.assertExists()
        // Arriba de la hoja, por encima de la primera línea: el pie puede quedar fuera de pantalla.
        val arribaAviso = aviso.getBoundsInRoot().top
        val arribaLinea = compose.onNodeWithText("× Caña", substring = true).getBoundsInRoot().top
        assertTrue("aviso $arribaAviso, línea $arribaLinea", arribaAviso < arribaLinea)
    }
}
