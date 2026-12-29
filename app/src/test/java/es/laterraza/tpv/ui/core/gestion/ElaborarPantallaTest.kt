package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.domain.inventario.Gasto
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.acceso.LocalUsoDeSesion
import es.laterraza.tpv.ui.core.acceso.UsoDeSesion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** «Elaborar» en la ficha de una elaboración propia: la ventana del lote, deshacerlo y cómo se lee en el libro. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class ElaborarPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario()
    private val casos = casosGestion(e)

    private val aceite = alta("Aceite", UnidadStock.L, coste = 400, inicial = 5_000)
    private val ajo = alta("Ajo", UnidadStock.KG, coste = 500, inicial = 1_000)
    private val huevo = alta("Huevo", UnidadStock.UD, coste = 20, inicial = 30_000)
    private val alioli = alta("Alioli", UnidadStock.KG, tipo = TipoArticulo.ELABORACION_PROPIA)

    private val receta = listOf(Gasto(aceite, Milesimas(1_000)), Gasto(ajo, Milesimas(100)), Gasto(huevo, Milesimas(6_000)))

    private fun alta(
        nombre: String, unidad: UnidadStock, coste: Long = 0, inicial: Long = 0, tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA,
    ): String = runBlocking {
        e.comoEncargado { casos.altaProductoStock(nombre, unidad, Cents(coste), Milesimas(inicial), null, "fam-stock-10", tipo) }
    }

    private fun lote(gastos: List<Gasto> = receta) = runBlocking {
        e.reloj.ts += 60_000
        e.comoEncargado { casos.elaborar(alioli, Milesimas(1_200), gastos, null) }
    }

    private fun ficha(nombre: String = "Alioli", c: CasosGestion = casos, uso: UsoDeSesion? = null): StockViewModel {
        e.sesion.abrir()
        val vm = StockViewModel(c)
        compose.setContent {
            CompositionLocalProvider(LocalUsoDeSesion provides (uso ?: LocalUsoDeSesion.current)) {
                StockPantalla(vm, RecuentoViewModel(c), MermasViewModel(c))
            }
        }
        compose.waitForIdle()
        toca(nombre)
        return vm
    }

    private fun toca(texto: String) {
        compose.onAllNodesWithText(texto).onLast().performClick()
        compose.waitForIdle()
    }

    /** Toca algo que puede haber quedado bajo el borde de la ventana. */
    private fun bajaYToca(texto: String) {
        compose.onNodeWithText(texto).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun escribe(etiqueta: String, texto: String) {
        compose.onNodeWithTag(etiqueta).performScrollTo().performTextReplacement(texto)
        compose.waitForIdle()
    }

    private fun anade(nombre: String) {
        bajaYToca("Añadir producto de inventario")
        toca(nombre)
    }

    @Test
    fun `Elaborar es el primer botón de una elaboración propia y no sale en los demás`() {
        ficha()
        val elaborar = compose.onNodeWithText("Elaborar").assertIsDisplayed().getUnclippedBoundsInRoot()
        val entrada = compose.onNodeWithText("Entrada de mercancía").getUnclippedBoundsInRoot()
        assertTrue(elaborar.left < entrada.left && elaborar.top == entrada.top)
        toca("Cerrar")
        toca("Aceite")
        compose.onNodeWithText("Entrada de mercancía").assertExists()
        compose.onNodeWithText("Elaborar").assertDoesNotExist()
    }

    @Test
    fun `de baja no se elabora ni se deshace`() {
        lote()
        runBlocking { e.comoEncargado { casos.bajaProductoStock(alioli) } }
        ficha()
        compose.onNodeWithText("Recuperar").assertExists()
        compose.onNodeWithText("Elaborar").assertDoesNotExist()
        compose.onNodeWithText("Deshacer el último lote").assertDoesNotExist()
    }

    @Test
    fun `el primer lote empieza vacío, se escribe lo que lleva y se guarda`() {
        ficha()
        toca("Elaborar")
        compose.onNodeWithText("Elaborar Alioli").assertExists()
        compose.onNodeWithText("Añade lo que lleva").assertExists()
        compose.onNodeWithText("Ajustar cantidades").assertDoesNotExist()
        escribe(ETIQUETA_SALEN, "1,2")
        anade("Aceite")
        escribe(etiquetaGasto(aceite), "1")
        anade("Ajo")
        compose.onNodeWithText("Coste del lote", substring = true).assertDoesNotExist()
        escribe(etiquetaGasto(ajo), "0,1")
        anade("Huevo")
        escribe(etiquetaGasto(huevo), "6")
        compose.onNodeWithText("Coste del lote: 5,70 € · 4,75 €/kg").assertExists()
        toca("Guardar")
        compose.onNodeWithText("Elaborar Alioli").assertDoesNotExist()
        assertEquals(Milesimas(1_200), runBlocking { e.stock.existencias(alioli) })
        compose.onNodeWithText("Elaboración · +1,2 kg · 4,75 €/kg").assertExists()
        compose.onNodeWithText("Con: Aceite 1 L, Ajo 0,1 kg, Huevo 6 ud").assertExists()
    }

    @Test
    fun `con un lote anterior trae sus cantidades y Ajustar cantidades las cambia en proporción`() {
        lote()
        ficha()
        toca("Elaborar")
        compose.onNodeWithTag(ETIQUETA_SALEN).assertTextContains("1,2")
        compose.onNodeWithTag(etiquetaGasto(aceite)).assertTextContains("1")
        compose.onNodeWithTag(etiquetaGasto(ajo)).assertTextContains("0,1")
        compose.onNodeWithText("Ajustar cantidades").assertDoesNotExist()
        escribe(ETIQUETA_SALEN, "2,4")
        bajaYToca("Ajustar cantidades")
        compose.onNodeWithTag(etiquetaGasto(aceite)).assertTextContains("2")
        compose.onNodeWithTag(etiquetaGasto(ajo)).assertTextContains("0,2")
        compose.onNodeWithTag(etiquetaGasto(huevo)).assertTextContains("12")
    }

    @Test
    fun `dice lo que queda en negativo y lo que ya no está, y deja guardar`() {
        val mostaza = alta("Mostaza", UnidadStock.KG, coste = 300, inicial = 1_000)
        lote(receta + Gasto(mostaza, Milesimas(50)))
        runBlocking { e.comoEncargado { casos.bajaProductoStock(mostaza) } }
        ficha()
        toca("Elaborar")
        compose.onNodeWithText("Ya no está en el inventario: Mostaza").assertExists()
        compose.onNodeWithText("Quedará en negativo", substring = true).assertDoesNotExist()
        escribe(etiquetaGasto(aceite), "4,4")
        compose.onNodeWithText("Quedará en negativo: Aceite (-0,4 L)").assertExists()
        toca("Guardar")
        assertEquals(Milesimas(-400), runBlocking { e.stock.existencias(aceite) })
    }

    @Test
    fun `si falta algún coste los nombra todos`() {
        val sal = alta("Sal", UnidadStock.KG, inicial = 1_000)
        val agua = alta("Agua", UnidadStock.L, inicial = 1_000)
        lote(receta + Gasto(sal, Milesimas(10)) + Gasto(agua, Milesimas(10)))
        ficha()
        toca("Elaborar")
        compose.onNodeWithText("Coste sin completar: falta el de Sal y Agua").assertExists()
    }

    @Test
    fun `los errores salen en su campo, con un aviso fuera de lo que se desplaza`() {
        lote()
        ficha()
        toca("Elaborar")
        escribe(etiquetaGasto(huevo), "6,5")
        toca("Guardar")
        compose.onNodeWithTag(etiquetaGasto(huevo)).assertTextContains("Cantidad no válida")
        compose.onNodeWithText("No se ha guardado: revisa lo marcado en rojo").assertIsDisplayed()
        compose.onNodeWithText("Elaborar Alioli").assertExists()
    }

    @Test
    fun `el selector va por familias con su buscador, sin el propio producto, los puestos ni los de baja`() {
        val sal = alta("Sal", UnidadStock.KG, inicial = 1_000)
        runBlocking { e.comoEncargado { casos.bajaProductoStock(sal) } }
        lote(listOf(Gasto(aceite, Milesimas(1_000))))
        ficha()
        toca("Elaborar")
        bajaYToca("Añadir producto de inventario")
        val enSelector = hasAnyAncestor(isDialog()) and hasAnyAncestor(androidx.compose.ui.test.hasScrollToNodeAction())
        fun veces(texto: String, cuantas: Int) = compose.onAllNodes(hasText(texto) and enSelector, useUnmergedTree = true).assertCountEquals(cuantas)
        veces("Ajo", 1)
        veces("Huevo", 1)
        veces("Aceite", 0)
        veces("Alioli", 0)
        veces("Sal", 0)
        compose.onNodeWithText("+ Crear producto de inventario").assertDoesNotExist()
        compose.onNodeWithText("Buscar").performTextInput("hue")
        compose.waitForIdle()
        veces("Ajo", 0)
        veces("Huevo", 1)
    }

    /** Un puerto que espera en cada movimiento hasta que se abre [puerta]. */
    private class StockQueEspera(private val base: StockRepository) : StockRepository by base {
        val puerta = CompletableDeferred<Unit>()

        override suspend fun insertarMovimiento(m: MovimientoStock) {
            puerta.await()
            base.insertarMovimiento(m)
        }
    }

    @Test
    fun `Guardar se desactiva mientras se guarda el lote`() {
        lote()
        val antes = e.stock.guardados.size
        val espera = StockQueEspera(e.stock)
        ficha(c = casosGestion(e, stock = espera))
        toca("Elaborar")
        toca("Guardar")
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        compose.onNodeWithText("Cancelar").assertIsNotEnabled()
        compose.runOnUiThread { ShadowDialog.getLatestDialog().onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Elaborar Alioli").assertExists()
        espera.puerta.complete(Unit)
        compose.waitForIdle()
        assertEquals(antes + 4, e.stock.guardados.size)
    }

    @Test
    fun `Deshacer el último lote pregunta antes y solo sale cuando se puede`() {
        lote()
        ficha()
        bajaYToca("Deshacer el último lote")
        compose.onNodeWithText("¿Deshacer el último lote?").assertExists()
        compose.onNodeWithText("Se quitan 1,2 kg de Alioli y vuelve al inventario lo que se gastó.").assertExists()
        compose.onNodeWithText("Si has contado después alguno de esos productos, revisa sus existencias.").assertExists()
        toca("Cancelar")
        assertEquals(Milesimas(1_200), runBlocking { e.stock.existencias(alioli) })

        bajaYToca("Deshacer el último lote")
        toca("Deshacer")
        assertEquals(Milesimas.CERO, runBlocking { e.stock.existencias(alioli) })
        assertEquals(Milesimas(5_000), runBlocking { e.stock.existencias(aceite) })
        compose.onNodeWithText("Deshacer el último lote").assertDoesNotExist()
        compose.onNodeWithText("Elaboración deshecha · -1,2 kg").assertExists()
        compose.onNodeWithText("Vuelve al inventario: Aceite 1 L, Ajo 0,1 kg, Huevo 6 ud").assertExists()
    }

    /** Cuenta los diálogos que retienen la sesión y los toques que le llegan. */
    private class UsoContado : UsoDeSesion {
        var retenida = 0
        var toques = 0

        override fun retener() { retenida++ }
        override fun soltar() { retenida-- }
        override fun tocar(): Boolean { toques++; return true }
    }

    @Test
    fun `la ventana, el selector y la pregunta retienen la sesión de la tablet y cuentan sus toques`() {
        lote()
        val uso = UsoContado()
        ficha(uso = uso)
        assertEquals("la ficha", 1, uso.retenida)
        fun toqueContado(texto: String) {
            val antes = uso.toques
            toca(texto)
            assertTrue(texto, uso.toques > antes)
        }
        bajaYToca("Deshacer el último lote")
        assertEquals("la pregunta", 2, uso.retenida)
        toqueContado("Cancelar")
        assertEquals(1, uso.retenida)
        toca("Elaborar")
        assertEquals("la ventana", 2, uso.retenida)
        toqueContado("Añadir producto de inventario")
        assertEquals("el selector", 3, uso.retenida)
        toqueContado("Cancelar")
        assertEquals(2, uso.retenida)
        toca("Cancelar")
        assertEquals(1, uso.retenida)
    }

    @Test
    @Config(qualifiers = "w1280dp-h690dp-hdpi")
    fun `con cinco líneas y letra grande el coste, los avisos y el error están siempre a la vista y queda sitio para una línea`() {
        RuntimeEnvironment.setFontScale(1.5f)
        val mas = listOf("Vinagre de Jerez reserva", "Perejil fresco picado").map { Gasto(alta(it, UnidadStock.KG, coste = 300), Milesimas(1_000)) }
        lote(receta + mas)
        ficha()
        toca("Elaborar")
        fun fijos() {
            compose.onNodeWithText("Coste del lote", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Quedará en negativo", substring = true).assertIsDisplayed()
        }
        fijos()
        escribe(etiquetaGasto(ajo), "0")
        toca("Guardar")
        compose.onNodeWithText("No se ha guardado: revisa lo marcado en rojo").assertIsDisplayed()
        compose.onNodeWithText("Quedará en negativo", substring = true).assertIsDisplayed()
        escribe(etiquetaGasto(ajo), "0,1")
        fijos()
        // Se ve entera: el nodo recortado mide lo mismo que sin recortar.
        val linea = compose.onNodeWithTag(etiquetaGasto(ajo)).performScrollTo()
        assertEquals(linea.getUnclippedBoundsInRoot().run { bottom - top }.value, linea.getBoundsInRoot().run { bottom - top }.value, 1f)
    }

    @Test
    @Config(qualifiers = "w1280dp-h690dp-hdpi")
    fun `con la letra grande un nombre largo no aplasta la cantidad ni Quitar`() {
        RuntimeEnvironment.setFontScale(1.5f)
        val largo = alta("Aceite de oliva virgen extra garrafa 5 L", UnidadStock.L, coste = 400, inicial = 5_000)
        lote(listOf(Gasto(largo, Milesimas(1_000))))
        ficha()
        toca("Elaborar")
        val campo = compose.onNodeWithTag(etiquetaGasto(largo)).performScrollTo().getUnclippedBoundsInRoot()
        val quitar = compose.onNodeWithText("Quitar").getUnclippedBoundsInRoot()
        assertTrue("campo de ${campo.right - campo.left}", campo.right - campo.left >= 200.dp)
        assertTrue("botón de ${quitar.bottom - quitar.top}", quitar.bottom - quitar.top < 60.dp)
    }
}
