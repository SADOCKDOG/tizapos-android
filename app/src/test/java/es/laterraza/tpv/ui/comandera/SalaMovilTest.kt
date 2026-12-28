package es.laterraza.tpv.ui.comandera

import android.app.Application
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.application.pantalla.PuertoSala
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.sala.SalaViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SalaMovilTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private class PuertoFalso(private val plano: PlanoSala, private val abiertas: List<Cuenta>, private val pases: Map<String, Pase> = Ejemplos.PASES) : PuertoSala {
        val barrasAbiertas = mutableListOf<String>()
        override fun observarSala(): Flow<PlanoSala> = flowOf(plano)
        override fun observarAbiertas(): Flow<List<Cuenta>> = flowOf(abiertas)
        override fun observarPases(): Flow<Map<String, Pase>> = flowOf(pases)
        override suspend fun abrirMesa(mesaId: String, comensales: Int?): Cuenta = error("no se usa")
        override suspend fun abrirBarra(nombre: String): Cuenta {
            barrasAbiertas += nombre
            return Cuenta.deBarra("cuenta-nueva", Ejemplos.BARRA.id, nombre, Ejemplos.T0, Ejemplos.ACTOR)
        }
    }

    private val puerto = PuertoFalso(
        PlanoSala(listOf(Ejemplos.INTERIOR, Ejemplos.BARRA), listOf(Ejemplos.I1)),
        listOf(Ejemplos.barra("Luis")),
    )
    private val vm = SalaViewModel(puerto, extras = null)

    @Test
    fun `la pestaña Barra lista sus cuentas y abre una nueva con nombre`() {
        var abierta: String? = null
        compose.setContent {
            SalaMovil(vm, "Paco", MutableStateFlow(EstadoConexion.CONECTADO), bandas = {}, alAbrirCuenta = { abierta = it }, alCerrarSesion = {})
        }
        compose.onNodeWithText("Barra").performClick()
        compose.onNodeWithText("Luis", substring = true).assertExists()
        compose.onNodeWithText("+ Nueva cuenta").performClick()
        compose.onNodeWithText("Nueva cuenta de barra").assertExists()
        compose.onNodeWithText("Nombre o apodo").performTextInput("Marta")
        compose.onNodeWithText("Abrir").performClick()
        compose.waitForIdle()
        assertEquals("cuenta-nueva", abierta)
        assertEquals(listOf("Marta"), puerto.barrasAbiertas)
    }

    @Test
    fun `el móvil no tiene botón Caja ni Abrir cajón`() {
        compose.setContent {
            SalaMovil(vm, "Paco", MutableStateFlow(EstadoConexion.CONECTADO), bandas = {}, alAbrirCuenta = {}, alCerrarSesion = {})
        }
        compose.onNodeWithText("Caja").assertDoesNotExist()
        compose.onNodeWithText("Abrir cajón").assertDoesNotExist()
    }

    @Test
    fun `buscando la caja no se abre cuenta de barra`() {
        compose.setContent { SalaMovil(vm, "Paco", MutableStateFlow(EstadoConexion.BUSCANDO), bandas = {}, alAbrirCuenta = {}, alCerrarSesion = {}) }
        compose.onNodeWithText("Barra").performClick()
        compose.onNodeWithText("+ Nueva cuenta").assertIsNotEnabled()
    }

    @Test
    fun `sin conexión no se abre cuenta de barra`() {
        compose.setContent { SalaMovil(vm, "Paco", MutableStateFlow(EstadoConexion.SIN_CONEXION), bandas = {}, alAbrirCuenta = {}, alCerrarSesion = {}) }
        compose.onNodeWithText("Barra").performClick()
        compose.onNodeWithText("+ Nueva cuenta").assertIsNotEnabled()
    }

    private fun salaCon(conexion: EstadoConexion, abiertas: List<Cuenta> = emptyList(), alAbrir: (String) -> Unit = {}): SalaViewModel {
        val sala = SalaViewModel(PuertoFalso(PlanoSala(listOf(Ejemplos.INTERIOR), listOf(Ejemplos.I1)), abiertas), extras = null)
        compose.setContent { SalaMovil(sala, "Paco", MutableStateFlow(conexion), bandas = {}, alAbrirCuenta = alAbrir, alCerrarSesion = {}) }
        return sala
    }

    @Test
    fun `conectado una mesa libre pide los comensales`() {
        salaCon(EstadoConexion.CONECTADO)
        compose.onNodeWithText(Ejemplos.I1.nombre).performClick()
        compose.onNodeWithText("comensales", substring = true).assertExists()
    }

    @Test
    fun `buscando la caja una mesa libre no se abre y se dice por qué`() {
        val sala = salaCon(EstadoConexion.BUSCANDO)
        compose.onNodeWithText(Ejemplos.I1.nombre).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("comensales", substring = true).assertDoesNotExist()
        assertEquals("Sin conexión con la caja: inténtalo cuando vuelva", sala.mensaje.value)
    }

    @Test
    fun `sin conexión una mesa libre no se abre`() {
        salaCon(EstadoConexion.SIN_CONEXION)
        compose.onNodeWithText(Ejemplos.I1.nombre).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("comensales", substring = true).assertDoesNotExist()
    }

    @Test
    fun `sin conexión una mesa con cuenta se sigue abriendo, que el borrador depende de ella`() {
        var abierta: String? = null
        val cuenta = Ejemplos.mesaI1()
        salaCon(EstadoConexion.SIN_CONEXION, listOf(cuenta)) { abierta = it }
        compose.onNodeWithText(Ejemplos.I1.nombre).performClick()
        compose.waitForIdle()
        assertEquals(cuenta.id, abierta)
    }

    @Test
    fun `una mesa con un pase esperando de más lo dice, como en la tablet`() {
        // Enviada en T0, hace mucho; Segundos avisa a los 20 minutos.
        val pases = Ejemplos.PASES + (Ejemplos.SEGUNDOS.id to Ejemplos.SEGUNDOS.copy(avisoMinutos = 20))
        val enviada = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(Ejemplos.SECRETO))
            .enviar(pases, Ejemplos.PUESTOS, Ejemplos.T0, Ejemplos.ACTOR, Ejemplos.ids()).cuenta
        val sala = SalaViewModel(PuertoFalso(PlanoSala(listOf(Ejemplos.INTERIOR), listOf(Ejemplos.I1)), listOf(enviada), pases), extras = null)
        compose.setContent { SalaMovil(sala, "Paco", MutableStateFlow(EstadoConexion.CONECTADO), bandas = {}, alAbrirCuenta = {}, alCerrarSesion = {}) }
        compose.onNodeWithText("Segundos en espera desde hace", substring = true).assertExists()
    }

    @Test
    fun `las bandas salen en la Sala y la Sala ya no pinta la suya`() {
        compose.setContent {
            SalaMovil(
                vm, "Paco", MutableStateFlow(EstadoConexion.SIN_CONEXION),
                bandas = { BandaConexion(EstadoConexion.SIN_CONEXION) },
                alAbrirCuenta = {}, alCerrarSesion = {},
            )
        }
        compose.onNodeWithText("Sin conexión con la caja. Lo que añadas se guarda en el móvil").assertExists()
        compose.onNodeWithText("Sin conexión con la caja").assertDoesNotExist()
    }

    @Test
    fun `el botón Tickets abre los tickets de hoy`() {
        var abiertos = false
        compose.setContent {
            SalaMovil(vm, "Paco", MutableStateFlow(EstadoConexion.CONECTADO), bandas = {}, alAbrirCuenta = {}, alCerrarSesion = {}, alTickets = { abiertos = true })
        }
        compose.onNodeWithText("Tickets").performClick()
        org.junit.Assert.assertTrue(abiertos)
    }

    @Test
    fun `la sala del móvil dice la versión instalada`() {
        compose.setContent {
            SalaMovil(vm, "Paco", MutableStateFlow(EstadoConexion.CONECTADO), bandas = {}, alAbrirCuenta = {}, alCerrarSesion = {})
        }
        compose.onNodeWithText("Versión ${es.laterraza.tpv.BuildConfig.VERSION_NAME}").assertExists()
    }
}
