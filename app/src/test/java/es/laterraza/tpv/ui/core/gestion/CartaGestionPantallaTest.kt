package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gestión › Carta en pantalla: el apartado Escandallo del formato, con su coste calculado y su margen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class CartaGestionPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario().apply {
        runBlocking {
            stock.insertar(ProductoStock(BARRIL, "Cerveza barril", UnidadStock.L, Cents(250), null, activo = true, creadoTs = Ejemplos.T0))
            stock.insertar(ProductoStock(LIMON, "Limón", UnidadStock.UD, Cents(10), null, activo = true, creadoTs = Ejemplos.T0))
            stock.insertar(ProductoStock(VIEJO, "Barril viejo", UnidadStock.L, Cents(200), null, activo = false, creadoTs = Ejemplos.T0))
        }
    }

    /** Abre la ficha de la ensalada (8 €, 10 % de IVA, 2,40 € de coste manual). */
    private fun fichaDeLaEnsalada(escandallos: EscandallosRepository = e.escandallos): CartaGestionViewModel {
        e.sesion.abrir()
        val vm = CartaGestionViewModel(casosGestion(e, escandallos = escandallos))
        compose.setContent { CartaGestionPantalla(vm) }
        compose.waitForIdle()
        // La ensalada está en la familia «fam-varios»; al abrir se ve la primera.
        compose.onNodeWithText("fam-varios").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(Ejemplos.ENSALADA.nombre).performClick()
        compose.waitForIdle()
        return vm
    }

    @Test
    fun `sin escandallo, el formato enseña el coste manual y su margen`() {
        fichaDeLaEnsalada()
        compose.onNodeWithText("2,40").assertExists()
        compose.onNodeWithText("Margen: 4,87 € · 67 %").assertExists()
        compose.onNodeWithText("Referencia a inventario").assertExists()
    }

    @Test
    fun `con escandallo, el error del coste manual oculto se ve junto al coste calculado`() {
        runBlocking { e.escandallos.guardar(ENSALADA, listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        val vm = fichaDeLaEnsalada()
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.map { it.copy(coste = "abc") }))
        vm.guardar()
        compose.waitForIdle()

        compose.onNodeWithText("Coste: 0,50 € (calculado)").assertExists()
        compose.onNodeWithText("Coste manual: coste no válido «abc»").assertExists()
    }

    @Test
    fun `con escandallo, el coste es calculado, el manual se oculta y al vaciarlo vuelve`() {
        runBlocking { e.escandallos.guardar(ENSALADA, listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        fichaDeLaEnsalada()
        compose.onNodeWithText("Coste: 0,50 € (calculado)").assertExists()
        compose.onNodeWithText("Margen: 6,77 € · 93 %").assertExists()
        compose.onNodeWithText("2,40").assertDoesNotExist()

        compose.onNodeWithText("Referencia a inventario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Referencia a inventario · Ensalada mixta · Unidad").assertExists()
        compose.onNodeWithText("Cerveza barril").assertExists()
        compose.onNodeWithText("0,2").assertExists()
        compose.onNodeWithText("L").assertExists()
        compose.onAllNodesWithText("Quitar").onLast().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Guardar").onLast().performClick()
        compose.waitForIdle()

        assertTrue(runBlocking { e.escandallos.todos() }.isEmpty())
        compose.onNodeWithText("Coste: 0,50 € (calculado)").assertDoesNotExist()
        compose.onNodeWithText("2,40").assertExists()
    }

    @Test
    fun `Añadir ingrediente ofrece los activos, guarda con su cantidad y una mal escrita lo dice`() {
        fichaDeLaEnsalada()
        compose.onNodeWithText("Referencia a inventario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Añadir producto de inventario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Limón").assertExists()
        compose.onNodeWithText("Barril viejo").assertDoesNotExist()
        compose.onNodeWithText("Cerveza barril").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cantidad").performTextInput("0,2,5")
        compose.onAllNodesWithText("Guardar").onLast().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cantidad no válida").assertExists()
        assertTrue(runBlocking { e.escandallos.todos() }.isEmpty())

        compose.onNodeWithText("0,2,5").performTextReplacement("0,2")
        compose.waitForIdle()
        compose.onAllNodesWithText("Coste: 0,50 € (calculado)").onLast().assertExists()
        compose.onAllNodesWithText("Guardar").onLast().performClick()
        compose.waitForIdle()
        assertEquals(listOf(LineaEscandallo(BARRIL, Milesimas(200))), runBlocking { e.escandallos.escandallo(ENSALADA) })
    }

    /** Un puerto que espera al guardar hasta que se abre [puerta]. */
    private class EscandallosQueEsperan(private val base: EscandallosRepository) : EscandallosRepository by base {
        val puerta = CompletableDeferred<Unit>()

        override suspend fun guardar(formatoId: String, lineas: List<LineaEscandallo>) {
            puerta.await()
            base.guardar(formatoId, lineas)
        }
    }

    @Test
    fun `Guardar se desactiva mientras se guarda el escandallo`() {
        val espera = EscandallosQueEsperan(e.escandallos)
        fichaDeLaEnsalada(espera)
        compose.onNodeWithText("Referencia a inventario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Añadir producto de inventario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cerveza barril").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cantidad").performTextInput("0,2")
        compose.onAllNodesWithText("Guardar").onLast().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Guardar").onLast().assertIsNotEnabled()
        espera.puerta.complete(Unit)
        compose.waitForIdle()
        assertEquals(1, runBlocking { e.escandallos.escandallo(ENSALADA) }.size)
    }

    private companion object {
        const val ENSALADA = "fmt-ensalada"
        const val BARRIL = "stk-barril"
        const val LIMON = "stk-limon"
        const val VIEJO = "stk-viejo"
    }

    @Test
    fun `al cerrar el escandallo el foco no vuelve al nombre del plato`() {
        fichaDeLaEnsalada()
        // Con el nombre recién tocado, el campo tiene el foco (y el teclado) al pulsar «Escandallo».
        compose.onNodeWithText("Nombre").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nombre").assertIsFocused()

        compose.onNodeWithText("Referencia a inventario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Referencia a inventario · Ensalada mixta · Unidad").assertExists()
        compose.onAllNodesWithText("Cancelar").onLast().performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Referencia a inventario · Ensalada mixta · Unidad").assertDoesNotExist()
        compose.onNodeWithText("Nombre").assertIsNotFocused()

        // Después se sigue pudiendo escribir en él.
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("Nombre").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nombre").assertIsFocused()
    }
}
