package es.laterraza.tpv.ui.core.acceso

import android.app.Application
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.gestion.CrearPin
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.personal.SesionTablet
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** «¿Quién eres?» en la tablet: entrar, el toque que alarga la sesión, las retenciones y la caducidad. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class AccesoPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    // Los casos de la cuenta firman con quien esté en la tablet, como en la app.
    private lateinit var tablet: SesionTablet
    private val e = Escenario(quien = QuienOpera { tablet.actor() }).also {
        tablet = it.sesionTablet
        it.almacenPin.pin = "4321"
    }
    private val paco: String = runBlocking {
        e.sesion.abrir()
        e.personal.alta("Paco", "1234", "1234").also { e.sesion.cerrar() }
    }
    private val vm by lazy {
        AccesoViewModel(e.sesionTablet, e.personal.consultar, e.ajustes, e.almacenPin, CrearPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids))
    }
    private var entradas = 0

    private fun pantalla() {
        compose.setContent {
            TabletIdentificada(vm, alEntrar = { entradas++ }) { op ->
                var dialogo by remember { mutableStateOf(false) }
                Text("Sala de ${op.nombre}")
                Button(onClick = { dialogo = true }) { Text("Abrir diálogo") }
                if (dialogo) {
                    AlertDialog(
                        onDismissRequest = { dialogo = false },
                        text = { RetenerSesion(); Text("Diálogo abierto") },
                        confirmButton = { TextButton(onClick = { dialogo = false }) { Text("Terminar") } },
                    )
                }
            }
        }
    }

    private fun entrarComoPaco() {
        compose.onNodeWithText("Paco").performClick()
        "1234".forEach { compose.onNodeWithText(it.toString()).performClick() }
        compose.onNodeWithText("Entrar").performClick()
        compose.waitForIdle()
    }

    private fun comprobar() {
        runBlocking { e.sesionTablet.comprobar() }
        compose.waitForIdle()
    }

    @Test
    fun `sin sesión pide quién eres, con el encargado, y al entrar se ve la Sala`() {
        pantalla()
        compose.onNodeWithText("¿Quién eres?").assertExists()
        compose.onNodeWithText("Encargado").assertExists()
        compose.onNodeWithText("Paco").assertExists()
        entrarComoPaco()
        compose.onNodeWithText("Sala de Paco").assertExists()
        compose.onNodeWithText("¿Quién eres?").assertDoesNotExist()
        assertEquals(1, entradas)
    }

    @Test
    fun `un PIN malo enseña el error y no entra`() {
        pantalla()
        compose.onNodeWithText("Paco").performClick()
        "9999".forEach { compose.onNodeWithText(it.toString()).performClick() }
        compose.onNodeWithText("Entrar").performClick()
        compose.onNodeWithText("PIN incorrecto").assertExists()
        assertNull(e.sesionTablet.operador.value)
    }

    @Test
    fun `un toque en cualquier sitio alarga la sesión`() {
        pantalla()
        entrarComoPaco()
        e.reloj.ts += 9 * 60_000
        compose.onNodeWithText("Sala de Paco").performClick()
        e.reloj.ts += 9 * 60_000
        comprobar()
        compose.onNodeWithText("Sala de Paco").assertExists()
    }

    @Test
    fun `con un diálogo abierto no caduca y al cerrarlo sí`() {
        pantalla()
        entrarComoPaco()
        compose.onNodeWithText("Abrir diálogo").performClick()
        compose.onNodeWithText("Diálogo abierto").assertExists()
        e.reloj.ts += 30 * 60_000
        comprobar()
        compose.onNodeWithText("Diálogo abierto").assertExists()
        compose.onNodeWithText("Terminar").performClick()
        compose.waitForIdle()
        comprobar()
        compose.onNodeWithText("¿Quién eres?").assertExists()
    }

    @Test
    fun `al caducar vuelve a quién eres sin perder la mesa abierta`() {
        pantalla()
        entrarComoPaco()
        val cuenta = runBlocking { e.abrirMesa(Ejemplos.I1.id, 2) }
        assertEquals(paco, cuenta.abiertaPor.empleadoId)
        e.reloj.ts += 10 * 60_000
        comprobar()
        compose.onNodeWithText("¿Quién eres?").assertExists()
        compose.onNodeWithText("Sala de Paco").assertDoesNotExist()
        val abiertas = runBlocking { e.cuentas.observarAbiertas().first() }
        assertTrue(abiertas.any { it.id == cuenta.id })
        // Entra otro y la mesa sigue ahí, a nombre de quien la abrió.
        entrarComoPaco()
        assertEquals(2, entradas)
    }

    @Test
    fun `cambiar de persona vuelve a quién eres`() {
        pantalla()
        entrarComoPaco()
        vm.cambiarPersona()
        compose.waitForIdle()
        compose.onNodeWithText("¿Quién eres?").assertExists()
        assertNull(e.sesionTablet.operador.value)
    }
}
