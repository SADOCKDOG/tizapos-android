package es.laterraza.tpv.ui.core.acceso

import android.app.Application
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.gestion.CrearPin
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.personal.SesionTablet
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.ui.core.sala.DialogoComensales
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.flow.first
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
    private val maria: String = runBlocking {
        e.sesion.abrir()
        e.personal.alta("María", "5678", "5678").also { e.sesion.cerrar() }
    }
    private var cobrado = false
    private val vm by lazy {
        accesoDePrueba(e)
    }
    private var entradas = 0

    private fun pantalla() {
        compose.setContent {
            TabletIdentificada(vm, alEntrar = { entradas++ }) { op ->
                var dialogo by remember { mutableStateOf(false) }
                var comensales by remember { mutableStateOf(false) }
                var enCobro by remember { mutableStateOf(false) }
                Column {
                    Text("Sala de ${op.nombre}")
                    Button(onClick = { dialogo = true }) { Text("Abrir diálogo") }
                    Button(onClick = { comensales = true }) { Text("Abrir mesa") }
                    Button(onClick = { enCobro = true }) { Text("Ir a cobrar") }
                    if (enCobro) {
                        // Como la pantalla de cobro: retiene mientras se ve.
                        RetenerSesion()
                        Button(onClick = { cobrado = true }) { Text("Cobrar") }
                    }
                }
                if (dialogo) {
                    AlertDialog(
                        onDismissRequest = { dialogo = false },
                        modifier = Modifier.dialogoDeTablet(),
                        text = { Text("Diálogo abierto") },
                        confirmButton = { TextButton(onClick = { dialogo = false }) { Text("Terminar") } },
                    )
                }
                // Un diálogo real de la Sala.
                if (comensales) DialogoComensales("I1", alElegir = { comensales = false }, alCancelar = { comensales = false })
            }
        }
    }

    private fun entrarComo(nombre: String, pin: String) {
        compose.onNodeWithText(nombre).performClick()
        pin.forEach { compose.onNodeWithText(it.toString()).performClick() }
        compose.onNodeWithText("Entrar").performClick()
        compose.waitForIdle()
        // Sin la entrada fichada sale el aviso, que retiene la sesión como todo diálogo: aquí se sigue sin fichar.
        // Ya fichado o como encargado no sale.
        if (compose.onAllNodesWithText("Seguir sin fichar").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Seguir sin fichar").performClick()
            compose.waitForIdle()
        }
    }

    private fun entrarComoPaco() = entrarComo("Paco", "1234")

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
        compose.waitForIdle()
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
    fun `al caducar vuelve a quién eres sin perder la mesa abierta ni sus líneas sin enviar`() {
        pantalla()
        entrarComoPaco()
        val cuenta = runBlocking {
            val c = e.abrirMesa(Ejemplos.I1.id, 2)
            e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        }
        assertEquals(paco, cuenta.abiertaPor.empleadoId)
        e.reloj.ts += 10 * 60_000
        comprobar()
        compose.onNodeWithText("¿Quién eres?").assertExists()
        compose.onNodeWithText("Sala de Paco").assertDoesNotExist()
        // Entra otra persona: la mesa sigue abierta a nombre de Paco, con su línea sin enviar.
        entrarComo("María", "5678")
        compose.onNodeWithText("Sala de María").assertExists()
        assertEquals(maria, e.sesionTablet.actor().empleadoId)
        val abierta = runBlocking { e.cuentas.observarAbiertas().first() }.single { it.id == cuenta.id }
        assertEquals(paco, abierta.abiertaPor.empleadoId)
        assertEquals(listOf(EstadoLinea.PENDIENTE), abierta.lineas.map { it.estado })
        assertEquals(2, entradas)
    }

    // Ronda 1

    @Test
    fun `una pantalla de cobro abandonada no deja operar a otro con la sesión del anterior`() {
        pantalla()
        entrarComoPaco()
        compose.onNodeWithText("Ir a cobrar").performClick()
        compose.waitForIdle()
        e.reloj.ts += 30 * 60_000
        comprobar()
        // La retención la mantiene mientras nadie toca…
        compose.onNodeWithText("Sala de Paco").assertExists()
        // …pero el primer toque con el tiempo pasado la cierra y no llega al botón.
        compose.onNodeWithText("Cobrar").performClick()
        compose.waitForIdle()
        assertFalse(cobrado)
        compose.onNodeWithText("¿Quién eres?").assertExists()
        assertNull(e.sesionTablet.operador.value)
    }

    @Test
    fun `los toques dentro de un diálogo cuentan como uso`() {
        pantalla()
        entrarComoPaco()
        compose.onNodeWithText("Abrir diálogo").performClick()
        compose.waitForIdle()
        e.reloj.ts += 9 * 60_000
        compose.onNodeWithText("Diálogo abierto").performClick()
        e.reloj.ts += 9 * 60_000
        compose.onNodeWithText("Terminar").performClick()
        compose.waitForIdle()
        comprobar()
        compose.onNodeWithText("Sala de Paco").assertExists()
    }

    @Test
    fun `un diálogo de la Sala no caduca a mitad de uso`() {
        pantalla()
        entrarComoPaco()
        compose.onNodeWithText("Abrir mesa").performClick()
        compose.waitForIdle()
        e.reloj.ts += 30 * 60_000
        comprobar()
        // Abierto, no se cierra solo.
        compose.onNodeWithText("Mesa I1: ¿cuántos comensales?").assertExists()
        assertEquals(paco, e.sesionTablet.operador.value?.empleadoId)
    }

    @Test
    fun `en un diálogo de la Sala los toques alargan la sesión`() {
        pantalla()
        entrarComoPaco()
        compose.onNodeWithText("Abrir mesa").performClick()
        compose.waitForIdle()
        e.reloj.ts += 9 * 60_000
        compose.onNodeWithText("Más").performClick()
        e.reloj.ts += 9 * 60_000
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()
        comprobar()
        compose.onNodeWithText("Sala de Paco").assertExists()
    }

    @Test
    fun `lo que se escribe con el teclado en pantalla cuenta como un toque`() {
        var toques = 0
        val base = BaseInputConnection(View(ApplicationProvider.getApplicationContext()), true)
        val conexion = conTeclasComoToques(base) { toques++ }
        conexion.commitText("1", 1)
        conexion.deleteSurroundingText(1, 0)
        conexion.setComposingText("ho", 1)
        conexion.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_0))
        assertEquals(4, toques)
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
