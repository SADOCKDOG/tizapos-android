package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
    fun `con referencia, el coste es calculado, el manual se oculta y no se puede vaciar`() {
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
        compose.onNodeWithText("Aceptar").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("No se puede dejar sin referencia a inventario").assertExists()
        compose.onNodeWithText("Referencia a inventario · Ensalada mixta · Unidad").assertExists()
        assertEquals(listOf(LineaEscandallo(BARRIL, Milesimas(200))), runBlocking { e.escandallos.escandallo(ENSALADA) })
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
        compose.onNodeWithText("Aceptar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cantidad no válida").assertExists()
        assertTrue(runBlocking { e.escandallos.todos() }.isEmpty())

        compose.onNodeWithText("0,2,5").performTextReplacement("0,2")
        compose.waitForIdle()
        compose.onAllNodesWithText("Coste: 0,50 € (calculado)").onLast().assertExists()
        compose.onNodeWithText("Aceptar").performClick()
        compose.waitForIdle()
        // Todavía en la ficha: el resumen está bajo el formato y la base, sin tocar.
        compose.onNodeWithText("Cerveza barril 0,2 L").assertExists()
        assertTrue(runBlocking { e.escandallos.todos() }.isEmpty())
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        assertEquals(listOf(LineaEscandallo(BARRIL, Milesimas(200))), runBlocking { e.escandallos.escandallo(ENSALADA) })
    }

    /** Un producto de stock activo con su familia, para el selector de referencia. */
    private fun conFamilia(id: String, nombre: String, familiaId: String?) = runBlocking {
        e.stock.insertar(ProductoStock(id, nombre, UnidadStock.L, Cents(100), null, activo = true, creadoTs = Ejemplos.T0, familiaId = familiaId))
    }

    private fun abrirSelector() {
        compose.onNodeWithText("Referencia a inventario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Añadir producto de inventario").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `el selector agrupa por familia con Sin familia al final y solo ofrece activos`() {
        conFamilia("stk-rioja", "Rioja", "fam-stock-03")
        conFamilia("stk-lager", "Lager", "fam-stock-01")
        fichaDeLaEnsalada()
        abrirSelector()
        compose.onNodeWithText("Elegir producto de inventario").assertExists()
        compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA).assertCountEquals(3)
        compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA)[0].assertTextEquals("Cervezas")
        compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA)[1].assertTextEquals("Vinos")
        compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA)[2].assertTextEquals("Sin familia")
        compose.onNodeWithText("Lager").assertExists()
        compose.onNodeWithText("Barril viejo").assertDoesNotExist()
    }

    @Test
    fun `el buscador deja los que contienen el texto sin mirar tildes y avisa si no hay ninguno`() {
        conFamilia("stk-rioja", "Rioja", "fam-stock-03")
        conFamilia("stk-lager", "Cerveza lager", "fam-stock-01")
        fichaDeLaEnsalada()
        abrirSelector()
        compose.onNodeWithText("Buscar").performTextInput("cerveza")
        compose.waitForIdle()
        compose.onNodeWithText("Cerveza lager").assertExists()
        compose.onNodeWithText("Cerveza barril").assertExists()
        compose.onNodeWithText("Rioja").assertDoesNotExist()
        compose.onNodeWithText("Limón").assertDoesNotExist()
        compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA).assertCountEquals(2)

        compose.onNodeWithText("cerveza").performTextReplacement("limon")
        compose.waitForIdle()
        compose.onNodeWithText("Limón").assertExists()
        compose.onNodeWithText("Cerveza lager").assertDoesNotExist()

        compose.onNodeWithText("limon").performTextReplacement("zzz")
        compose.waitForIdle()
        compose.onNodeWithText("Ningún producto coincide con la búsqueda").assertExists()
    }

    @Test
    fun `elegir uno lo añade a la referencia y cierra el selector, y ya no se ofrece`() {
        fichaDeLaEnsalada()
        abrirSelector()
        compose.onNodeWithText("Limón").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Elegir producto de inventario").assertDoesNotExist()
        compose.onNodeWithText("Cantidad").assertExists()
        compose.onNodeWithText("Limón").assertExists()

        compose.onNodeWithText("Añadir producto de inventario").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Limón").assertCountEquals(1)
        compose.onNodeWithText("Cerveza barril").assertExists()
    }

    @Test
    fun `cancelar el selector vuelve a la referencia sin perder lo escrito y se abre con la búsqueda vacía`() {
        fichaDeLaEnsalada()
        abrirSelector()
        compose.onNodeWithText("Cerveza barril").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cantidad").performTextInput("0,7")
        compose.onNodeWithText("Añadir producto de inventario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Buscar").performTextInput("lim")
        compose.onAllNodesWithText("Cancelar").onLast().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Elegir producto de inventario").assertDoesNotExist()
        compose.onNodeWithText("Referencia a inventario · Ensalada mixta · Unidad").assertExists()
        compose.onNodeWithText("0,7").assertExists()

        compose.onNodeWithText("Añadir producto de inventario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Elegir producto de inventario").assertExists()
        compose.onNodeWithText("lim").assertDoesNotExist()
    }

    @Test
    fun `sin nada que añadir el botón sigue desactivado`() {
        conFamilia("stk-rioja", "Rioja", null)
        runBlocking { e.stock.todos().forEach { e.stock.actualizar(it.copy(activo = false)) } }
        fichaDeLaEnsalada()
        compose.onNodeWithText("Referencia a inventario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Añadir producto de inventario").assertIsNotEnabled()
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
    fun `Guardar se desactiva mientras se guarda la ficha`() {
        val espera = EscandallosQueEsperan(e.escandallos)
        fichaDeLaEnsalada(espera)
        abrirSelector()
        compose.onNodeWithText("Cerveza barril").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cantidad").performTextInput("0,2")
        compose.onNodeWithText("Aceptar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        espera.puerta.complete(Unit)
        compose.waitForIdle()
        assertEquals(1, runBlocking { e.escandallos.escandallo(ENSALADA) }.size)
    }

    @Test
    fun `un producto nuevo ofrece la referencia en cada formato, sin coste manual, y dice en cuál falta`() {
        e.sesion.abrir()
        val vm = CartaGestionViewModel(casosGestion(e))
        compose.setContent { CartaGestionPantalla(vm) }
        compose.waitForIdle()
        compose.onNodeWithText("+ Nuevo producto").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Referencia a inventario").assertCountEquals(1)
        compose.onNodeWithText("Añadir formato").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Referencia a inventario").assertCountEquals(2)
        compose.onAllNodesWithText("Sin referencia a inventario").assertCountEquals(2)
        compose.onNodeWithText("Coste").assertDoesNotExist()

        val b = vm.estado.value.borrador!!
        val conPrimera = b.formatos[0].copy(precio = "2", referencia = listOf(LineaEscandallo(LIMON, Milesimas(1_000))))
        vm.cambiarBorrador(b.copy(nombre = "Clara", formatos = listOf(conPrimera, b.formatos[1].copy(precio = "3"))))
        compose.waitForIdle()
        compose.onNodeWithText("Limón 1 ud").assertExists()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Falta la referencia a inventario").assertExists()
        compose.onNodeWithText("Nuevo producto").assertExists()
    }

    private fun altura(texto: String) = compose.onNodeWithText(texto).getUnclippedBoundsInRoot().top

    @Test
    fun `subir y quitar un formato lleva su referencia y quita los errores, que iban por posición`() {
        e.sesion.abrir()
        runBlocking {
            e.escandallos.guardar("fmt-secreto-plato", listOf(LineaEscandallo(BARRIL, Milesimas(200))))
            e.escandallos.guardar("fmt-secreto-racion", listOf(LineaEscandallo(LIMON, Milesimas(1_000))))
        }
        val vm = CartaGestionViewModel(casosGestion(e))
        compose.setContent { CartaGestionPantalla(vm) }
        compose.waitForIdle()
        compose.onNodeWithText("fam-carnes").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(Ejemplos.SECRETO.nombre).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("18,00").performTextReplacement("abc")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("precio no válido «abc»", substring = true).assertExists()
        assertTrue(altura("Cerveza barril 0,2 L") < altura("Limón 1 ud"))

        compose.onAllNodesWithText("↑")[1].performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(altura("Limón 1 ud") < altura("Cerveza barril 0,2 L"))
        compose.onNodeWithText("precio no válido «abc»", substring = true).assertDoesNotExist()

        compose.onAllNodesWithText("Quitar")[0].performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Limón 1 ud").assertDoesNotExist()
        compose.onNodeWithText("Cerveza barril 0,2 L").assertExists()
    }

    @Test
    fun `con un componente a 0 euros dice cuál falta en la ficha y en la ventana, en lugar del coste y el margen`() {
        runBlocking {
            e.stock.insertar(ProductoStock("stk-pan", "Pan", UnidadStock.KG, Cents.ZERO, null, activo = true, creadoTs = Ejemplos.T0))
            e.escandallos.guardar(ENSALADA, listOf(LineaEscandallo("stk-pan", Milesimas(100)), LineaEscandallo(BARRIL, Milesimas(200))))
        }
        fichaDeLaEnsalada()
        val falta = "Coste sin completar: falta el de Pan"
        compose.onNodeWithText("Pan 0,1 kg · Cerveza barril 0,2 L").assertExists()
        compose.onNodeWithText(falta).assertExists()
        compose.onNodeWithText("2,40").assertDoesNotExist()
        compose.onAllNodesWithText("(calculado)", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Margen:", substring = true).assertCountEquals(0)

        compose.onNodeWithText("Referencia a inventario").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(falta).assertCountEquals(2)
        compose.onAllNodesWithText("(calculado)", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Margen:", substring = true).assertCountEquals(0)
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
