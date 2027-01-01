package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.tarjeta.ConfigDatafono
import es.laterraza.tpv.application.tarjeta.FormaTarjeta
import es.laterraza.tpv.data.tarjeta.CobroSimulado
import es.laterraza.tpv.data.tarjeta.RespuestaSimulada
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.cobro.DatafonoSimuladoDialogo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TarjetaGestionPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().also { it.sesion.abrir() }
    private val almacen = FakeConfigDatafono()

    private fun toca(texto: String) {
        compose.onNodeWithText(texto).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun seVe(texto: String) = compose.onNodeWithText(texto, substring = true).assertExists()

    @Test
    fun `conectar un datáfono de verdad`() {
        val vm = TarjetaGestionViewModel(casosTarjeta(e, almacen))
        compose.setContent { TarjetaGestionPantalla(vm) }
        seVe("Ahora: Datáfono o móvil aparte")
        toca("Datáfono conectado (Comercia)")
        compose.onNodeWithText("Usar el datáfono simulado").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextInput("192.168.1.60")
        toca("Buscar el datáfono")
        seVe("ABAB ABAB")
        toca("Sí, es el mío")
        compose.onNode(hasSetTextAction()).performTextInput("mi-clave")
        compose.onNodeWithText("••••••••").assertExists()
        fun todo(n: SemanticsNode): String = n.config.toString() + n.children.joinToString { todo(it) }
        assertFalse("mi-clave" in todo(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode()))
        toca("Conectar")
        seVe("DX4000")
        seVe("dinero de verdad")
        toca("Hacer cobro de prueba")
        seVe("Prueba aprobada")
        toca("Activar")
        seVe("Ahora: Datáfono de Comercia · DX4000 · 192.168.1.60")
        assertEquals("mi-clave", almacen.claveGuardada)
    }

    @Test
    fun `en el ejemplo se ofrece el simulado`() {
        val vm = TarjetaGestionViewModel(casosTarjeta(e, almacen, appDePruebas = true))
        compose.setContent { TarjetaGestionPantalla(vm) }
        toca("Datáfono conectado (Comercia)")
        toca("Usar el datáfono simulado")
        seVe("son de prueba")
        toca("Activar")
        seVe("Ahora: Datáfono simulado")
    }

    @Test
    fun `aparte y móvil explican qué hacer`() {
        almacen.flujo.value = ConfigDatafono(FormaTarjeta.COMERCIA, "192.168.1.60", "ab".repeat(32))
        val vm = TarjetaGestionViewModel(casosTarjeta(e, almacen))
        compose.setContent { TarjetaGestionPantalla(vm) }
        toca("Cobrar en el móvil con TizaPOS")
        seVe("✗ No: Lector sin contacto")
        seVe("AA:BB:CC")
        toca("Atrás")
        compose.onNodeWithText("Datáfono o móvil aparte").performScrollTo().performClick()
        toca("Móvil con la app del banco")
        seVe("Abre la app de cobro del banco")
        toca("Usar esta forma")
        assertEquals(ConfigDatafono(), almacen.flujo.value)
    }

    @Test
    fun `la ventana del datáfono simulado`() {
        val pulsados = mutableListOf<RespuestaSimulada>()
        compose.setContent { DatafonoSimuladoDialogo(CobroSimulado("t", Cents(1250))) { pulsados += it } }
        compose.onNodeWithText("12,50", substring = true).assertIsDisplayed()
        for (t in listOf("Aprobar", "Denegar", "Cancelar en el datáfono", "Cortar la conexión")) compose.onNodeWithText(t).assertIsEnabled().performClick()
        assertEquals(listOf(RespuestaSimulada.APROBAR, RespuestaSimulada.DENEGAR, RespuestaSimulada.CANCELAR, RespuestaSimulada.CORTAR), pulsados)
    }
}
