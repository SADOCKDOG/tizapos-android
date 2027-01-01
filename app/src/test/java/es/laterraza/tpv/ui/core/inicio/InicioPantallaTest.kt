package es.laterraza.tpv.ui.core.inicio

import android.app.Application
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.FakeCalendario
import es.laterraza.tpv.application.FakeCodificadorPin
import es.laterraza.tpv.application.copias.ErrorImportar
import es.laterraza.tpv.application.copias.ResultadoImportar
import es.laterraza.tpv.application.gestion.CrearPin
import es.laterraza.tpv.application.gestion.GuardarEmisor
import es.laterraza.tpv.application.gestion.GuardarFranja
import es.laterraza.tpv.application.inicio.BarDemo
import es.laterraza.tpv.application.inicio.BaseDemo
import es.laterraza.tpv.application.inicio.BorrarDemo
import es.laterraza.tpv.application.inicio.CajaSinDatos
import es.laterraza.tpv.application.inicio.CargarDemo
import es.laterraza.tpv.application.inicio.FuenteDemo
import es.laterraza.tpv.application.inicio.PIN_DEMO
import es.laterraza.tpv.application.inicio.SinEstrenar
import es.laterraza.tpv.application.inventario.AltaProductoStock
import es.laterraza.tpv.application.personal.AltaEmpleado
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.web.AlmacenConfigWeb
import es.laterraza.tpv.application.web.CLAVE_WEB
import es.laterraza.tpv.application.web.ConfigWeb
import es.laterraza.tpv.application.web.FakeAlmacenConfigWeb
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.gestion.CopiasViewModel
import es.laterraza.tpv.ui.core.gestion.casosGestion
import java.time.DayOfWeek
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class InicioPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { it.sinDatos = true }

    /** Las franjas con las que nace una caja. */
    private val calendario = FakeCalendario(
        Calendario(
            listOf(
                Franja("franja-comidas", "Comidas", DayOfWeek.entries.toSet(), 780, 990, conCocina = true, orden = 1),
                Franja("franja-cenas", "Cenas", DayOfWeek.entries.toSet(), 1230, 0, conCocina = true, orden = 2),
                Franja.FUERA_DE_SERVICIO,
            ),
        ),
    )
    private val web = FakeAlmacenConfigWeb(ConfigWeb(true, "https://www.ejemplo.es/"), CLAVE_WEB)
    private var empezados = 0
    private var cargados = 0
    private var borrados = 0

    /** Un ejemplo mínimo: el de verdad lo prueba `CargarDemoTest`. */
    private inner class Fuente(val fallo: Exception? = null, val puerta: CompletableDeferred<Unit>? = null) : FuenteDemo {
        override suspend fun sembrarCarta() { e.sinDatos = false }
        override suspend fun bar(): BarDemo {
            puerta?.await()
            fallo?.let { throw it }
            return BarDemo(BorradorEmisor("Bar", "Titular de Ejemplo", "00000000T"), emptyList(), emptyList(), emptyList(), emptyMap())
        }
    }

    private fun casos(fuente: FuenteDemo = Fuente(), ajustes: AjustesRepository = e.ajustes) = CasosInicio(
        e.sinEstrenar,
        CargarDemo(
            e.tx, ajustes, e.sinEstrenar, fuente, e.sesion,
            GuardarEmisor(e.tx, e.emisores, e.sesion, e.auditoria, e.reloj, e.ids),
            AltaEmpleado(e.tx, e.empleados, FakeCodificadorPin(), e.jornada, e.sesion, e.auditoria, e.reloj, e.ids), e.altaCliente,
            AltaProductoStock(e.tx, e.stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
            GuardarFranja(e.tx, calendario, e.sesion, e.auditoria, e.reloj, e.ids),
            e.maestrosStock, e.escandallos, calendario, CrearPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids), e.almacenPin,
        ),
        BorrarDemo(e.ajustes, QuienOpera { Ejemplos.ACTOR.copy(empleadoId = ENCARGADO_ID) }, e.almacenPin, object : BaseDemo {
            override suspend fun borrarYReiniciar() { borrados++ }
        }),
        e.ajustes,
        e.almacenPin,
        web,
    )

    private class RegistroFalso(val uri: Uri?) : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            @Suppress("UNCHECKED_CAST")
            dispatchResult(requestCode, uri as O)
        }
    }

    private fun pantalla(fuente: FuenteDemo = Fuente()): InicioViewModel {
        val vm = InicioViewModel(casos(fuente))
        val copias = CopiasViewModel(casosGestion(e))
        val dueno = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = RegistroFalso(Uri.parse("content://x/laterraza-copia.ltcopia"))
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides dueno) {
                InicioPantalla(vm, copias, alEmpezar = { empezados++ }, alCargarEjemplo = { cargados++ })
            }
        }
        compose.waitForIdle()
        return vm
    }

    private fun pulsar(texto: String) {
        compose.onNodeWithText(texto).performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun `solo pregunta en una caja sin estrenar`() {
        assertEquals(true, InicioViewModel(casos()).estado.value.preguntar)
        e.sinDatos = false
        assertEquals(false, InicioViewModel(casos()).estado.value.preguntar)
        e.sinDatos = true
        e.almacenPin.pin = "4321"
        assertEquals(false, InicioViewModel(casos()).estado.value.preguntar)
    }

    @Test
    fun `empezar de cero no escribe nada y lleva una vez a los datos del bar`() {
        val vm = pantalla()
        pulsar("Empezar de cero")

        assertEquals(1, empezados)
        assertEquals(false, vm.estado.value.preguntar)
        assertTrue(e.auditoria.eventos.isEmpty())
        assertTrue(vm.tocanDatosDelBar())
        assertFalse(vm.tocanDatosDelBar())
    }

    @Test
    fun `empezar de cero olvida la carta en la web`() {
        pantalla()
        assertTrue(web.flujo.value.activa)
        pulsar("Empezar de cero")
        assertEquals(1, empezados)
        assertEquals(ConfigWeb(), web.flujo.value)
        assertNull(web.claveGuardada)
    }

    @Test
    fun `mientras empieza de cero no se puede pulsar otra vez ni cargar el ejemplo`() {
        val puerta = CompletableDeferred<Unit>()
        val lenta = object : AlmacenConfigWeb by web {
            override suspend fun borrar() {
                puerta.await()
                web.borrar()
            }
        }
        val c = casos()
        val vm = InicioViewModel(CasosInicio(c.sinEstrenar, c.cargarDemo, c.borrarDemo, c.ajustes, c.pin, lenta))
        repeat(2) { vm.empezarDeCero { empezados++ } }
        vm.probarEjemplo { cargados++ }
        assertEquals(VistaInicio(preguntar = true, empezando = true), vm.estado.value)
        puerta.complete(Unit)
        compose.waitForIdle()
        assertEquals(1 to 0, empezados to cargados)
        assertEquals(VistaInicio(preguntar = false), vm.estado.value)
        assertFalse(vm.esDemo.value)
    }

    @Test
    fun `si no se puede olvidar, no se empieza y se dice`() {
        val rota = object : AlmacenConfigWeb by web {
            override suspend fun borrar() = throw IllegalStateException("sin sitio")
        }
        val c = casos()
        val vm = InicioViewModel(CasosInicio(c.sinEstrenar, c.cargarDemo, c.borrarDemo, c.ajustes, c.pin, rota))
        vm.empezarDeCero { empezados++ }
        assertEquals(0, empezados)
        assertEquals(VistaInicio(preguntar = true, error = NO_EMPEZADO), vm.estado.value)
        assertFalse(vm.tocanDatosDelBar())
    }

    @Test
    fun `el ejemplo se carga y deja el PIN y la marca puestos`() {
        val vm = pantalla()
        pulsar("Probar con un bar de ejemplo")

        assertEquals(1, cargados)
        assertEquals(false, vm.estado.value.preguntar)
        assertTrue(vm.esDemo.value)
        assertEquals(PIN_DEMO, e.almacenPin.pin)
        assertFalse(vm.tocanDatosDelBar())
    }

    @Test
    fun `mientras carga no se puede elegir otra cosa`() {
        val puerta = CompletableDeferred<Unit>()
        pantalla(Fuente(puerta = puerta))
        pulsar("Probar con un bar de ejemplo")
        compose.onNodeWithText("Cargando el ejemplo…").assertExists()
        pulsar("Empezar de cero")
        assertEquals(0, empezados)

        puerta.complete(Unit)
        compose.waitForIdle()
        assertEquals(1, cargados)
    }

    @Test
    fun `si el ejemplo falla lo dice y sigue preguntando`() {
        val vm = pantalla(Fuente(fallo = IllegalStateException("roto")))
        pulsar("Probar con un bar de ejemplo")

        compose.onNodeWithText(EJEMPLO_NO_CARGADO).assertExists()
        assertEquals(true, vm.estado.value.preguntar)
        assertNull(e.almacenPin.pin)
        assertEquals(0, cargados)
    }

    @Test
    fun `restaurar pide el fichero y la contraseña, sin PIN, y una mala se puede corregir`() {
        e.restauracion.fallo = ErrorImportar.ContrasenaMala()
        pantalla()
        pulsar("Restaurar una copia")
        compose.onNodeWithText("Contraseña de la copia").performTextInput("mala")
        compose.onNodeWithText("Continuar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("La contraseña no abre la copia.").assertExists()

        e.restauracion.fallo = null
        compose.onNodeWithText("Continuar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Importar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Importar").performClick()
        compose.waitForIdle()
        assertEquals(1, e.restauracion.reinicios)
    }

    @Test
    fun `al volver de una restauración fallida lo dice`() {
        e.almacenCopias.resultadoImportar = ResultadoImportar.FALLIDO
        pantalla()
        compose.onNodeWithText("No se pudo importar la copia. La caja sigue como estaba.").assertExists()
    }

    @Test
    fun `si no se puede saber, no pregunta ni se queda cargando`() {
        val rota = casos().let { c -> CasosInicio(SinEstrenar(e.almacenPin, CajaSinDatos { throw IllegalStateException("base ocupada") }), c.cargarDemo, c.borrarDemo, c.ajustes, c.pin, c.web) }
        assertEquals(false, InicioViewModel(rota).estado.value.preguntar)
    }

    @Test
    fun `si la base no deja leer los ajustes, tampoco se queda cargando`() {
        val rotos = object : AjustesRepository by e.ajustes {
            override suspend fun valor(clave: String): String? = throw IllegalStateException("base ocupada")
        }
        assertEquals(true, InicioViewModel(casos(ajustes = rotos)).estado.value.preguntar)
        e.almacenPin.pin = "4321"
        assertEquals(false, InicioViewModel(casos(ajustes = rotos)).estado.value.preguntar)
    }

    @Test
    fun `nada más cargar el ejemplo, la banda ya a la vista enseña el PIN`() {
        val vm = InicioViewModel(casos())
        compose.setContent { BandaDemo(vm, esEncargado = false) }
        compose.onNodeWithText("DEMOSTRACIÓN · nada de esto es real").assertIsDisplayed()

        vm.probarEjemplo {}
        compose.waitForIdle()
        compose.onNodeWithText("DEMOSTRACIÓN · nada de esto es real · PIN del encargado: 1234").assertIsDisplayed()
    }

    @Test
    fun `con otro PIN la banda no dice el del ejemplo`() {
        runBlocking { e.ajustes.guardar(Ajuste.DEMO, "1") }
        e.almacenPin.pin = "9999"
        val vm = InicioViewModel(casos())
        compose.setContent { BandaDemo(vm, esEncargado = false) }
        compose.onNodeWithText("DEMOSTRACIÓN · nada de esto es real").assertIsDisplayed()
    }

    @Test
    fun `la banda enseña el PIN y solo el encargado puede borrar`() {
        runBlocking { e.ajustes.guardar(Ajuste.DEMO, "1") }
        val vm = InicioViewModel(casos())
        assertEquals("repone el PIN que faltaba", PIN_DEMO, e.almacenPin.pin)
        val quien = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent { BandaDemo(vm, quien.value) }
        compose.onNodeWithText("DEMOSTRACIÓN · nada de esto es real · PIN del encargado: 1234").assertIsDisplayed()
        compose.onNodeWithText("Borrar la demostración").assertDoesNotExist()

        quien.value = true
        compose.waitForIdle()
        compose.onNodeWithText("Borrar la demostración").performClick()
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()
        assertEquals(0, borrados)

        compose.onNodeWithText("Borrar la demostración").performClick()
        compose.onNodeWithText("Borrar").performClick()
        compose.waitForIdle()
        assertEquals(1, borrados)
    }
}
