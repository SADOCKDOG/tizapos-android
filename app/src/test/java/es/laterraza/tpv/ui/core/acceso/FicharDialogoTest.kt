package es.laterraza.tpv.ui.core.acceso

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.personal.SesionTablet
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** «Fichar» en la tablet (spec §3): desde «¿Quién eres?» y tras entrar sin la entrada fichada. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class FicharDialogoTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private lateinit var tablet: SesionTablet
    private val e = Escenario(quien = QuienOpera { tablet.actor() }).also {
        tablet = it.sesionTablet
        it.almacenPin.pin = "4321"
        it.reloj.ts = ts(it, "2026-11-08T12:03")
    }
    private val paco: String = runBlocking {
        e.sesion.abrir()
        e.personal.alta("Paco", "1234", "1234").also { e.sesion.cerrar() }
    }
    private val vm by lazy { accesoDePrueba(e) }

    private fun pantalla() {
        compose.setContent {
            TabletIdentificada(vm, alEntrar = {}) { op -> Column { Text("Sala de ${op.nombre}") } }
        }
    }

    /** Lo que está dentro del diálogo: «¿Quién eres?» sigue debajo con los mismos nombres y teclas. */
    private fun enDialogo(texto: String): SemanticsNodeInteraction =
        compose.onNode(hasText(texto) and hasAnyAncestor(isDialog()))

    private fun teclearEnDialogo(pin: String) = pin.forEach { enDialogo(it.toString()).performClick() }

    @Test
    fun `desde quién eres el botón Fichar abre la lista sin el encargado`() {
        pantalla()
        compose.onNodeWithText("Fichar").performClick()
        compose.waitForIdle()
        enDialogo("¿Quién ficha?").assertExists()
        enDialogo("Paco").assertExists()
        enDialogo("Encargado").assertDoesNotExist()
        enDialogo("Fichar entrada").assertExists()
        enDialogo("Entrar").assertDoesNotExist()
    }

    @Test
    fun `fichar la entrada enseña el mensaje unos segundos, no abre la sesión y vuelve a quién eres`() {
        pantalla()
        compose.onNodeWithText("Fichar").performClick()
        enDialogo("Paco").performClick()
        teclearEnDialogo("1234")
        enDialogo("Fichar entrada").performClick()
        compose.waitForIdle()
        enDialogo("Entrada fichada a las 12:03 · PACO").assertExists()
        assertNull(e.sesionTablet.operador.value)
        assertEquals(TipoEvento.FICHAJE_ENTRADA, e.auditoria.eventos.last().tipo)
        compose.mainClock.advanceTimeBy(2_500)
        enDialogo("Entrada fichada a las 12:03 · PACO").assertExists()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.onNodeWithText("Entrada fichada a las 12:03 · PACO").assertDoesNotExist()
        assertNull(vm.fichar.value)
        compose.onNodeWithText("¿Quién eres?").assertExists()
        assertNull(e.sesionTablet.operador.value)
    }

    @Test
    fun `con la entrada fichada el botón ofrece la salida desde esa hora`() {
        runBlocking { e.fichar(paco, "1234") }
        pantalla()
        compose.onNodeWithText("Fichar").performClick()
        enDialogo("Paco").performClick()
        compose.waitForIdle()
        enDialogo("Fichar salida · desde las 12:03").assertExists()
    }

    @Test
    fun `un PIN malo al fichar enseña el error de entrar`() {
        pantalla()
        compose.onNodeWithText("Fichar").performClick()
        enDialogo("Paco").performClick()
        teclearEnDialogo("9999")
        enDialogo("Fichar entrada").performClick()
        compose.waitForIdle()
        enDialogo("PIN incorrecto").assertExists()
        assertNull(runBlocking { e.estadoFichaje(paco) })
    }

    @Test
    fun `cancelar cierra el diálogo sin fichar`() {
        pantalla()
        compose.onNodeWithText("Fichar").performClick()
        enDialogo("Cancelar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("¿Quién ficha?").assertDoesNotExist()
        assertNull(vm.fichar.value)
    }

    @Test
    fun `al entrar sin la entrada fichada avisa y Fichar ahora abre Fichar con él elegido`() {
        pantalla()
        compose.onNodeWithText("Paco").performClick()
        "1234".forEach { compose.onNodeWithText(it.toString()).performClick() }
        compose.onNodeWithText("Entrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sala de Paco").assertExists()
        compose.onNodeWithText("No has fichado la entrada").assertExists()
        compose.onNodeWithText("Fichar ahora").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("No has fichado la entrada").assertDoesNotExist()
        assertEquals(paco, vm.fichar.value?.elegido)
        teclearEnDialogo("1234")
        enDialogo("Fichar entrada").performClick()
        compose.waitForIdle()
        enDialogo("Entrada fichada a las 12:03 · PACO").assertExists()
        assertNotNull(runBlocking { e.estadoFichaje(paco) })
        compose.mainClock.advanceTimeBy(3_500)
        compose.waitForIdle()
        // Vuelve a donde estaba: la Sala de Paco, con su sesión.
        compose.onNodeWithText("Sala de Paco").assertExists()
        assertEquals(paco, e.sesionTablet.operador.value?.empleadoId)
    }

    @Test
    fun `Seguir sin fichar deja entrar sin fichar`() {
        pantalla()
        compose.onNodeWithText("Paco").performClick()
        "1234".forEach { compose.onNodeWithText(it.toString()).performClick() }
        compose.onNodeWithText("Entrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Seguir sin fichar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("No has fichado la entrada").assertDoesNotExist()
        compose.onNodeWithText("Sala de Paco").assertExists()
        assertNull(runBlocking { e.estadoFichaje(paco) })
    }

    @Test
    fun `el diálogo de Fichar retiene la sesión mientras está abierto`() {
        pantalla()
        compose.onNodeWithText("Paco").performClick()
        "1234".forEach { compose.onNodeWithText(it.toString()).performClick() }
        compose.onNodeWithText("Entrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Fichar ahora").performClick()
        compose.waitForIdle()
        e.reloj.ts += 30 * 60_000
        runBlocking { e.sesionTablet.comprobar() }
        compose.waitForIdle()
        assertEquals(paco, e.sesionTablet.operador.value?.empleadoId)
    }

    @Test
    fun `el mensaje enseña la salida pendiente de otra jornada`() {
        var cerrado = false
        compose.setContent {
            FicharDialogo(
                EstadoFicharUi(
                    hecho = "Entrada fichada a las 12:03 · PACO",
                    salidaPendiente = "Tu salida del 07/11 quedó sin fichar: díselo al encargado",
                ),
                alElegir = {}, alTeclear = {}, alBorrar = {}, alFichar = {}, alCerrar = { cerrado = true },
            )
        }
        compose.onNodeWithText("Entrada fichada a las 12:03 · PACO").assertExists()
        compose.onNodeWithText("Tu salida del 07/11 quedó sin fichar: díselo al encargado").assertExists()
        // No se cierra solo: queda hasta «Aceptar».
        compose.mainClock.advanceTimeBy(MENSAJE_FICHAJE_MS + 2_000)
        compose.waitForIdle()
        assertEquals(false, cerrado)
        compose.onNodeWithText("Tu salida del 07/11 quedó sin fichar: díselo al encargado").assertExists()
        compose.onNodeWithText("Aceptar").performClick()
        assertEquals(true, cerrado)
    }

    @Test
    fun `el mensaje sin salida pendiente se cierra solo`() {
        var cerrado = false
        compose.setContent {
            FicharDialogo(
                EstadoFicharUi(hecho = "Salida fichada a las 18:30 · PACO"),
                alElegir = {}, alTeclear = {}, alBorrar = {}, alFichar = {}, alCerrar = { cerrado = true },
            )
        }
        compose.onNodeWithText("Salida fichada a las 18:30 · PACO").assertExists()
        compose.mainClock.advanceTimeBy(MENSAJE_FICHAJE_MS + 2_000)
        compose.waitForIdle()
        assertEquals(true, cerrado)
    }
}
