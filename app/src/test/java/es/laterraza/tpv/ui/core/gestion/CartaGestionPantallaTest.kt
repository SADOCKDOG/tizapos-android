package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.nombre
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.LocalDateTime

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

    private val tic = MutableStateFlow(e.reloj.ts)

    /** Abre la ficha de la ensalada (8 €, 10 % de IVA, 2,40 € de coste manual). */
    private fun fichaDeLaEnsalada(
        escandallos: EscandallosRepository = e.escandallos,
        stock: StockRepository = e.stock,
    ): CartaGestionViewModel {
        e.sesion.abrir()
        val vm = cartaGestion(casosGestion(e, escandallos = escandallos, stock = stock), tic)
        compose.setContent { CartaGestionPantalla(vm) }
        compose.waitForIdle()
        // La ensalada está en la familia «fam-varios»; al abrir se ve la primera.
        compose.onNodeWithText("fam-varios").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(Ejemplos.ENSALADA.nombre).performClick()
        compose.waitForIdle()
        return vm
    }

    private fun ensalada() = e.gestionCarta.flujo.value.platos.first { it.producto.id == Ejemplos.ENSALADA.id }.producto

    private fun tocar(texto: String) {
        compose.onNodeWithText(texto).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun boton(texto: String) {
        compose.onNodeWithText(texto).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `la ficha guarda la descripción, fuera de carta y alérgenos revisados`() {
        fichaDeLaEnsalada()
        compose.onNodeWithText("Descripción").performScrollTo().performTextInput("Con atún")
        tocar("Fuera de carta")
        tocar("Alérgenos revisados")
        assertEquals(Ejemplos.ENSALADA, ensalada())
        boton("Guardar")
        assertEquals(Ejemplos.ENSALADA.copy(descripcion = "Con atún", fueraDeCarta = true, alergenosRevisados = true), ensalada())
    }

    private fun casilla(texto: String) = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox) and hasText(texto))

    @Test
    fun `al cambiar el nombre la ficha quita Alérgenos revisados y lo dice, y se puede volver a marcar`() {
        runBlocking { e.gestionCarta.guardarPlato(Ejemplos.ENSALADA.copy(alergenos = setOf(Alergeno.SOJA), alergenosRevisados = true)) }
        val vm = fichaDeLaEnsalada()
        fun nombre(texto: String) {
            vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = texto))
            compose.waitForIdle()
        }
        casilla("Alérgenos revisados").assertIsOn()
        nombre("ensalada  mixta")
        casilla("Alérgenos revisados").assertIsOn()
        compose.onNodeWithText(REVISA_LOS_ALERGENOS).assertDoesNotExist()
        nombre("Ensalada de almendras")
        casilla("Alérgenos revisados").assertIsOff()
        compose.onNodeWithText(REVISA_LOS_ALERGENOS).assertExists()
        // Si se deja como estaba, no ha cambiado nada.
        nombre(Ejemplos.ENSALADA.nombre)
        casilla("Alérgenos revisados").assertIsOn()
        nombre("Ensalada de almendras")
        tocar("Alérgenos revisados")
        casilla("Alérgenos revisados").assertIsOn()
        compose.onNodeWithText(REVISA_LOS_ALERGENOS).assertDoesNotExist()
        boton("Guardar")
        assertTrue(ensalada().alergenosRevisados)
    }

    @Test
    fun `quitar y volver a poner Alérgenos revisados no deja cambios que descartar`() {
        runBlocking { e.gestionCarta.guardarPlato(Ejemplos.ENSALADA.copy(alergenosRevisados = true)) }
        val vm = fichaDeLaEnsalada()
        tocar("Alérgenos revisados")
        tocar("Alérgenos revisados")
        assertTrue(vm.estado.value.borrador!!.revisadosAhora)
        boton("Cancelar")
        assertNull(vm.estado.value.dialogo)
        assertNull(vm.estado.value.borrador)
    }

    @Test
    fun `revisado y sin ningún alérgeno, la ficha dice lo que dirá la web`() {
        fichaDeLaEnsalada()
        compose.onNodeWithText(SIN_NINGUN_ALERGENO).assertDoesNotExist()
        tocar("Alérgenos revisados")
        compose.onNodeWithText(SIN_NINGUN_ALERGENO).assertExists()
        tocar(Alergeno.SOJA.nombre)
        compose.onNodeWithText(SIN_NINGUN_ALERGENO).assertDoesNotExist()
    }

    @Test
    fun `una familia nueva avisa de que se publicará solo con la carta en la web activada`() {
        e.sesion.abrir()
        val activa = MutableStateFlow(false)
        val vm = cartaGestion(casosGestion(e), webActiva = activa)
        compose.setContent { CartaGestionPantalla(vm) }
        boton("+ Nueva familia")
        casilla("Se ve en la web").assertIsOn()
        compose.onNodeWithText(SE_PUBLICARA).assertDoesNotExist()
        activa.value = true
        compose.waitForIdle()
        compose.onNodeWithText(SE_PUBLICARA).assertExists()
        boton("Se ve en la web")
        compose.onNodeWithText(SE_PUBLICARA).assertDoesNotExist()
        boton("Se ve en la web")
        boton("Cancelar")
        // Una que ya existe ya está publicada.
        boton("Editar familia")
        compose.onNodeWithText(SE_PUBLICARA).assertDoesNotExist()
    }

    @Test
    fun `tocar el nombre de un alérgeno lo marca, y cada fila es un solo control`() {
        fichaDeLaEnsalada()
        val a = Alergeno.TODOS.first { it !in Ejemplos.ENSALADA.alergenos }
        val fila = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        // Los alérgenos, «Fuera de carta» y «Alérgenos revisados»: ninguna casilla suelta, sin su texto.
        compose.onAllNodes(fila).assertCountEquals(Alergeno.TODOS.size + 2)
        compose.onNode(fila and hasText(a.nombre)).assertIsOff()
        tocar(a.nombre)
        compose.onNode(fila and hasText(a.nombre)).assertIsOn()
        boton("Guardar")
        assertEquals(Ejemplos.ENSALADA.alergenos + a, ensalada().alergenos)
    }

    @Test
    fun `cancelar la ficha con las marcas cambiadas no guarda`() {
        fichaDeLaEnsalada()
        tocar("Fuera de carta")
        tocar("Alérgenos revisados")
        boton("Cancelar")
        boton("Descartar")
        assertEquals(Ejemplos.ENSALADA, ensalada())
    }

    @Test
    fun `una descripción demasiado larga lo dice en su campo`() {
        fichaDeLaEnsalada()
        compose.onNodeWithText("Descripción").performScrollTo().performTextInput("a".repeat(201))
        boton("Guardar")
        compose.onNodeWithText("la descripción no puede pasar de 200 caracteres").assertExists()
    }

    @Test
    fun `Ofrecer hoy solo sale en los fuera de carta ya guardados`() {
        fichaDeLaEnsalada()
        compose.onNodeWithText("Ofrecer hoy").assertDoesNotExist()
        tocar("Fuera de carta")
        compose.onNodeWithText("Ofrecer hoy").assertDoesNotExist()
        compose.onNodeWithText("Guarda el producto para poder ofrecerlo hoy").assertExists()
    }

    @Test
    fun `desde la ficha se ofrece hoy y se deja de ofrecer al momento`() {
        runBlocking { e.gestionCarta.guardarPlato(Ejemplos.ENSALADA.copy(fueraDeCarta = true)) }
        fichaDeLaEnsalada()
        enLaFicha("Ofrecer hoy").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(Ejemplos.ENSALADA.id, e.ofertas.todas.value.single().productoId)
        compose.onNodeWithText("Se ofrece hasta las 6:00").assertExists()
        enLaFicha("Ofrecer hoy").assertDoesNotExist()
        enLaFicha("Dejar de ofrecer").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(e.reloj.ts, e.ofertas.todas.value.single().quitadoTs)
        enLaFicha("Ofrecer hoy").assertExists()
        // Sin la marca en la ficha, tampoco.
        tocar("Fuera de carta")
        enLaFicha("Ofrecer hoy").assertDoesNotExist()
    }

    /** Con la ficha abierta, la lista de debajo tiene los mismos botones. */
    private fun enLaFicha(texto: String) = compose.onNode(hasText(texto) and hasAnyAncestor(isDialog()))

    @Test
    fun `a las 6 la lista y la ficha dejan de decir que se ofrece, sin tocar nada`() {
        runBlocking { e.gestionCarta.guardarPlato(Ejemplos.ENSALADA.copy(fueraDeCarta = true)) }
        val vm = fichaDeLaEnsalada()
        vm.ofrecerHoy(Ejemplos.ENSALADA.id, Ejemplos.ENSALADA.nombre)
        compose.waitForIdle()
        compose.onNodeWithText("Se ofrece hasta las 6:00").assertExists()
        compose.onNodeWithText("Fuera de carta · hoy sí", useUnmergedTree = true).assertExists()

        e.reloj.ts = e.ofertas.todas.value.single().hasta
        tic.value = e.reloj.ts
        compose.waitForIdle()
        compose.onNodeWithText("Se ofrece hasta las 6:00").assertDoesNotExist()
        enLaFicha("Ofrecer hoy").assertExists()
        compose.onNodeWithText("Fuera de carta · hoy no", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `la lista dice cuáles son fuera de carta y los ofrece sin abrir la ficha ni mover las columnas`() {
        val vm = cartaAbierta()
        compose.onNodeWithText("fam-varios").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Fuera de carta", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Ofrecer hoy").assertDoesNotExist()
        val columnas = listOf("Cocina", "Primeros", "Marcar agotado", "Dar de baja")
        val antes = columnas.map(::izquierda)

        runBlocking { e.gestionCarta.guardarPlato(Ejemplos.ENSALADA.copy(fueraDeCarta = true)) }
        compose.waitForIdle()
        compose.onNode(hasText("Ensalada mixta") and hasText("Fuera de carta · hoy no")).assertExists()
        assertEquals(antes, columnas.map(::izquierda))
        boton("Ofrecer hoy")
        assertEquals(Ejemplos.ENSALADA.id, e.ofertas.todas.value.single().productoId)
        compose.onNode(hasText("Ensalada mixta") and hasText("Fuera de carta · hoy sí")).assertExists()
        assertEquals(antes, columnas.map(::izquierda))
        boton("Dejar de ofrecer")
        assertEquals(e.reloj.ts, e.ofertas.todas.value.single().quitadoTs)
        compose.onNodeWithText("Ofrecer hoy").assertIsDisplayed()
        assertNull(vm.estado.value.borrador)

        // De baja se distingue, pero no se puede ofrecer.
        runBlocking { e.gestionCarta.activarPlato(Ejemplos.ENSALADA.id, false) }
        compose.waitForIdle()
        compose.onNodeWithText("Fuera de carta · hoy no", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Ofrecer hoy").assertDoesNotExist()
    }

    @Test
    fun `Se ve en la web se cambia al editar la familia, y no sale en un formato`() {
        e.sesion.abrir()
        val vm = cartaGestion(casosGestion(e))
        compose.setContent { CartaGestionPantalla(vm) }
        fun enWeb() = e.gestionCarta.flujo.value.familias.first { it.familia.id == "fam-bebidas" }.familia.enWeb
        boton("Editar familia")
        boton("Se ve en la web")
        boton("Cancelar")
        boton("Descartar")
        assertTrue(enWeb())
        boton("Editar familia")
        boton("Se ve en la web")
        boton("Guardar")
        assertFalse(enWeb())
        vm.editarNombre(TipoBaja.FORMATO, "fn-tapa")
        compose.waitForIdle()
        compose.onNodeWithText("Cambiar nombre del formato").assertExists()
        compose.onNodeWithText("Se ve en la web").assertDoesNotExist()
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
    fun `el coste calculado y el margen van en una línea bajo el resumen de la referencia`() {
        runBlocking { e.escandallos.guardar(ENSALADA, listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        fichaDeLaEnsalada()
        assertTrue(altura("Coste: 0,50 € (calculado)") >= abajo("Cerveza barril 0,2 L"))
        assertEquals(altura("Coste: 0,50 € (calculado)"), altura("Margen: 6,77 € · 93 %"))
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
    fun `sin nada que añadir el selector se abre igual y ofrece crear uno`() {
        runBlocking { e.stock.todos().forEach { e.stock.actualizar(it.copy(activo = false)) } }
        fichaDeLaEnsalada()
        abrirSelector()
        compose.onNodeWithText("No hay más productos de inventario para añadir").assertExists()
        compose.onNodeWithText("+ Crear producto de inventario").assertIsEnabled()
        compose.onNodeWithText("Buscar").performTextInput("cola")
        compose.waitForIdle()
        compose.onNodeWithText("Ningún producto coincide con la búsqueda").assertExists()
    }

    private fun crearDesdeLaBusqueda(texto: String) {
        abrirSelector()
        compose.onNodeWithText("+ Crear producto de inventario").assertExists()
        compose.onNodeWithText("Buscar").performTextInput(texto)
        compose.waitForIdle()
        compose.onNodeWithText("Ningún producto coincide con la búsqueda").assertExists()
        compose.onNodeWithText("+ Crear producto de inventario").performClick()
        compose.waitForIdle()
    }

    private fun guardarAlta() {
        compose.onAllNodesWithText("Guardar").onLast().performClick()
        compose.waitForIdle()
    }

    @Test
    fun `crear uno sin resultados lleva lo buscado al nombre y vuelve a la referencia con él añadido`() {
        fichaDeLaEnsalada()
        crearDesdeLaBusqueda("Pan de molde")
        compose.onNodeWithText("Nuevo producto de inventario").assertExists()
        compose.onNodeWithText("Pan de molde").assertExists()
        compose.onNodeWithText("Unidad (no se puede cambiar después)").assertExists()
        compose.onNodeWithText("Existencia inicial").assertDoesNotExist()

        compose.onNodeWithText("kg").performClick()
        compose.onNodeWithText("Mercancía").performClick()
        guardarAlta()
        compose.onNodeWithText("Elige la familia").assertExists()
        compose.onNodeWithText("Pan de molde").assertExists()

        compose.onAllNodesWithText("Familia").onLast().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Panadería").performScrollTo().performClick()
        compose.waitForIdle()
        guardarAlta()

        compose.onNodeWithText("Nuevo producto de inventario").assertDoesNotExist()
        compose.onNodeWithText("Elegir producto de inventario").assertDoesNotExist()
        compose.onNodeWithText("Referencia a inventario · Ensalada mixta · Unidad").assertExists()
        compose.onNodeWithText("Pan de molde").assertExists()
        compose.onNodeWithText("Coste sin completar: falta el de Pan de molde").assertExists()
        val p = runBlocking { e.stock.todos() }.single { it.nombre == "Pan de molde" }
        assertEquals(
            listOf(UnidadStock.KG, TipoArticulo.MERCANCIA, "fam-stock-12", Cents.ZERO),
            listOf(p.unidad, p.tipo, p.familiaId, p.coste),
        )

        compose.onNodeWithText("Cantidad").performTextInput("0,1")
        compose.onNodeWithText("Aceptar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pan de molde 0,1 kg").assertExists()
    }

    @Test
    fun `los errores del alta salen en sus campos y cancelarla vuelve a la referencia`() {
        fichaDeLaEnsalada()
        crearDesdeLaBusqueda("Pan")
        compose.onNodeWithText("Coste por unidad (€)").performTextInput("abc")
        guardarAlta()
        compose.onNodeWithText(MENSAJE_COSTE).assertExists()
        compose.onNodeWithText("abc").assertExists()

        compose.onAllNodesWithText("Cancelar").onLast().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nuevo producto de inventario").assertDoesNotExist()
        compose.onNodeWithText("Referencia a inventario · Ensalada mixta · Unidad").assertExists()
        assertEquals(3, runBlocking { e.stock.todos() }.size)
    }

    /** Un toque lejos del contenido de la ventana que está encima. */
    private fun tocarFuera() {
        compose.runOnUiThread {
            val dialogo = ShadowDialog.getLatestDialog()
            for (accion in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val toque = MotionEvent.obtain(0L, 0L, accion, -500f, -500f, 0)
                dialogo.onTouchEvent(toque)
                toque.recycle()
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `un toque fuera de la ventana de la referencia no pierde sus filas`() {
        fichaDeLaEnsalada()
        compose.onNodeWithText("Referencia a inventario").performClick()
        compose.waitForIdle()
        tocarFuera()
        compose.onNodeWithText("Referencia a inventario · Ensalada mixta · Unidad").assertExists()
    }

    @Test
    fun `mientras se guarda el alta lo dice el botón, y ni los campos ni Cancelar se pueden tocar`() {
        val puerta = CompletableDeferred<Unit>()
        val lento = object : StockRepository by e.stock {
            override suspend fun insertar(p: ProductoStock) {
                puerta.await()
                e.stock.insertar(p)
            }
        }
        val vm = fichaDeLaEnsalada(stock = lento)
        vm.abrirEscandallo(0)
        vm.abrirAltaInventario("Pan")
        vm.cambiarAltaInventario(AltaInventario("Pan", "fam-stock-12"))
        compose.waitForIdle()
        val delAlta = listOf("Pan", "Panadería", "Materia prima", "ud", "Coste por unidad (€)")
        delAlta.forEach { compose.onNodeWithText(it).assertIsEnabled() }
        compose.onNodeWithText("Guardando…").assertDoesNotExist()
        guardarAlta()
        compose.onNodeWithText("Guardando…").assertIsNotEnabled()
        compose.onAllNodesWithText("Cancelar").onLast().assertIsNotEnabled()
        delAlta.forEach { compose.onNodeWithText(it).assertIsNotEnabled() }
        puerta.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText("Nuevo producto de inventario").assertDoesNotExist()
        compose.onNodeWithText("Cantidad").assertExists()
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
        val vm = cartaGestion(casosGestion(e))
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
        // El error ya lo dice: el resumen no lo repite.
        compose.onNodeWithText("Sin referencia a inventario").assertDoesNotExist()
        compose.onNodeWithText("Nuevo producto").assertExists()
    }

    @Test
    fun `al marcar Fuera de carta la ficha dice que la referencia puede esperar, y se guarda sin ella`() {
        e.sesion.abrir()
        val vm = cartaGestion(casosGestion(e))
        compose.setContent { CartaGestionPantalla(vm) }
        compose.waitForIdle()
        boton("+ Nuevo producto")
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(nombre = "Rabo de toro", formatos = listOf(b.formatos[0].copy(precio = "12"))))
        compose.waitForIdle()
        compose.onNodeWithText(REFERENCIA_MAS_TARDE).assertDoesNotExist()
        boton("Guardar")
        compose.onNodeWithText("Falta la referencia a inventario").assertExists()

        tocar("Fuera de carta")
        // Ya no falta: ni el error de antes ni el aviso de que no se ha guardado.
        compose.onNodeWithText("Falta la referencia a inventario").assertDoesNotExist()
        compose.onNodeWithText("Sin referencia a inventario").assertExists()
        compose.onNodeWithText(REFERENCIA_MAS_TARDE).assertExists()
        tocar("Fuera de carta")
        compose.onNodeWithText(REFERENCIA_MAS_TARDE).assertDoesNotExist()
        tocar("Fuera de carta")
        boton("Guardar")
        assertNull(vm.estado.value.borrador)
        assertEquals(listOf("Rabo de toro"), vm.estado.value.sinReferencia.map { it.producto.nombre }.filter { it == "Rabo de toro" })
    }

    @Test
    fun `tras guardar con errores un aviso fijo lo dice sobre los botones hasta que no quede ninguno`() {
        val aviso = "No se ha guardado: revisa lo marcado en rojo"
        val vm = fichaDeLaEnsalada()
        compose.onNodeWithText(aviso).assertDoesNotExist()
        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = ""))
        compose.waitForIdle()
        compose.onNodeWithText(aviso).assertDoesNotExist()

        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("falta el nombre").assertExists()
        // Se ve desplazada la ficha hasta el principio y hasta el final, siempre justo encima de los botones.
        for (extremo in listOf("Nombre", Alergeno.TODOS.last().nombre)) {
            compose.onNodeWithText(extremo).performScrollTo()
            compose.waitForIdle()
            compose.onNodeWithText(extremo).assertIsDisplayed()
            compose.onNodeWithText(aviso).assertIsDisplayed()
            assertTrue(abajo(extremo) <= altura(aviso))
            assertTrue(abajo(aviso) <= altura("Guardar"))
        }

        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = "Ensalada"))
        compose.waitForIdle()
        compose.onNodeWithText(aviso).assertIsDisplayed()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(aviso).assertDoesNotExist()
        assertNull(vm.estado.value.borrador)
    }

    private fun mercancia(id: String, nombre: String) = runBlocking {
        e.stock.insertar(
            ProductoStock(id, nombre, UnidadStock.UD, Cents(40), null, activo = true, creadoTs = Ejemplos.T0, tipo = TipoArticulo.MERCANCIA),
        )
    }

    private fun cartaAbierta(): CartaGestionViewModel {
        e.sesion.abrir()
        val vm = cartaGestion(casosGestion(e))
        compose.setContent { CartaGestionPantalla(vm) }
        compose.waitForIdle()
        return vm
    }

    private fun desdeInventario() {
        compose.onNodeWithText("+ Desde inventario").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `una familia de baja no enseña ni Nuevo producto ni Desde inventario`() {
        val vm = cartaAbierta()
        compose.onNodeWithText("+ Nuevo producto").assertExists()
        compose.onNodeWithText("+ Desde inventario").assertExists()

        runBlocking { e.gestionCarta.activarFamilia(vm.estado.value.familiaId!!, false) }
        compose.waitForIdle()
        compose.onNodeWithText("+ Nuevo producto").assertDoesNotExist()
        compose.onNodeWithText("+ Desde inventario").assertDoesNotExist()
    }

    @Test
    fun `sin mercancía en unidades lo dice, y no ofrece crear`() {
        cartaAbierta()
        desdeInventario()
        compose.onNodeWithText("Elegir producto de inventario").assertExists()
        compose.onNodeWithText("No hay mercancía en unidades en el inventario. Se marca en Gestión › Stock, en el tipo del producto").assertExists()
        compose.onNodeWithText("+ Crear producto de inventario").assertDoesNotExist()
        // El limón va en unidades, pero es materia prima.
        compose.onNodeWithText("Limón").assertDoesNotExist()
    }

    @Test
    fun `sin mercancía en unidades lo dice también al buscar, y con ella dice que nada coincide`() {
        cartaAbierta()
        desdeInventario()
        compose.onNodeWithText("Buscar").performTextInput("cola")
        compose.waitForIdle()
        compose.onNodeWithText("No hay mercancía en unidades en el inventario. Se marca en Gestión › Stock, en el tipo del producto").assertExists()
        compose.onNodeWithText("Ningún producto coincide con la búsqueda").assertDoesNotExist()

        mercancia("stk-agua", "Agua")
        compose.waitForIdle()
        compose.onNodeWithText("Ningún producto coincide con la búsqueda").assertExists()
        compose.onNodeWithText("No hay mercancía", substring = true).assertDoesNotExist()
    }

    @Test
    fun `elegir mercancía abre la ficha con su nombre y 1 ud, y al poner el precio se guarda`() {
        mercancia("stk-refresco", "Refresco de cola")
        mercancia("stk-agua", "Agua")
        cartaAbierta()
        desdeInventario()
        compose.onNodeWithText("Buscar").performTextInput("cola")
        compose.waitForIdle()
        compose.onNodeWithText("Agua").assertDoesNotExist()
        compose.onNodeWithText("Refresco de cola").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Elegir producto de inventario").assertDoesNotExist()
        compose.onNodeWithText("Nuevo producto").assertExists()
        compose.onNodeWithText("Refresco de cola").assertExists()
        compose.onNodeWithText("Refresco de cola 1 ud").assertExists()
        compose.onNodeWithText("Precio").performScrollTo().performTextInput("2,20")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nuevo producto").assertDoesNotExist()
        compose.onNodeWithText("Refresco de cola").assertExists()
        assertEquals(1, runBlocking { e.escandallos.todos() }.size)
    }

    @Test
    fun `la mercancía que ya está en la carta lo dice con los nombres y se puede elegir igualmente`() {
        mercancia("stk-refresco", "Refresco de cola")
        mercancia("stk-agua", "Agua")
        runBlocking {
            listOf(ENSALADA, "fmt-cana").forEach { e.escandallos.guardar(it, listOf(LineaEscandallo("stk-refresco", Milesimas(1_000)))) }
        }
        val vm = cartaAbierta()
        desdeInventario()
        compose.onAllNodesWithText("Ya en la carta", substring = true).assertCountEquals(1)
        compose.onNodeWithText("Ya en la carta: Caña, Ensalada mixta").assertExists()
        compose.onNodeWithText("Refresco de cola").performClick()
        compose.waitForIdle()
        assertEquals("Refresco de cola", vm.estado.value.borrador!!.nombre)
    }

    private fun conReferencia(vararg formatos: String) = runBlocking {
        formatos.forEach { e.escandallos.guardar(it, listOf(LineaEscandallo(LIMON, Milesimas(1_000)))) }
    }

    private fun abrirPendientes(cuantos: Int) {
        compose.onNodeWithText("Sin referencia ($cuantos)").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(TITULO_PENDIENTES).assertExists()
    }

    /** La fila de un producto en la lista de pendientes: lleva debajo lo que le falta. */
    private fun pendiente(nombre: String) = compose.onNode(hasText(nombre) and hasText("Falta en", substring = true))

    private fun izquierda(texto: String) = compose.onNodeWithText(texto, useUnmergedTree = true).getUnclippedBoundsInRoot().left

    @Test
    fun `la fila de un pendiente lo dice debajo del nombre sin mover las columnas, y uno completo no lo lleva`() {
        cartaAbierta()
        compose.onNodeWithText("fam-varios").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Ensalada mixta") and hasText("Sin referencia")).assertExists()
        assertEquals(izquierda("Ensalada mixta"), izquierda("Sin referencia"))
        val debajo = compose.onNodeWithText("Sin referencia", useUnmergedTree = true).getUnclippedBoundsInRoot().top
        assertTrue(debajo > compose.onNodeWithText("Ensalada mixta", useUnmergedTree = true).getUnclippedBoundsInRoot().top)
        val columnas = listOf("Cocina", "Primeros", "Marcar agotado", "Dar de baja")
        val antes = columnas.map(::izquierda)

        conReferencia(ENSALADA)
        compose.waitForIdle()
        compose.onNodeWithText("Ensalada mixta").assertExists()
        compose.onNodeWithText("Sin referencia").assertDoesNotExist()
        assertEquals(antes, columnas.map(::izquierda))
    }

    @Test
    fun `Sin referencia cuenta productos y abre la lista por familia con los formatos que faltan, y sin ninguno no sale`() {
        cartaAbierta()
        // El secreto tiene dos formatos y cuenta una vez.
        abrirPendientes(3)
        val familias = compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA)
        familias.assertCountEquals(3)
        pendiente("Secreto ibérico").assertTextEquals("Secreto ibérico", "Falta en: Plato, Ración")
        pendiente("Ensalada mixta").assertTextEquals("Ensalada mixta", "Falta en: Unidad")

        conReferencia("fmt-secreto-plato", ENSALADA)
        runBlocking { e.gestionCarta.activarFamilia("fam-bebidas", false) }
        compose.waitForIdle()
        familias.assertCountEquals(2)
        pendiente("Secreto ibérico").assertTextEquals("Secreto ibérico", "Falta en: Ración")
        assertTrue(listOf(0, 1).any { i -> familias[i].fetchSemanticsNode().config[SemanticsProperties.Text].single().text == "fam-bebidas (de baja)" })
        compose.onNodeWithText("Cerrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(TITULO_PENDIENTES).assertDoesNotExist()
        compose.onNodeWithText("Sin referencia (2)").assertExists()

        conReferencia("fmt-secreto-racion", "fmt-cana")
        compose.waitForIdle()
        compose.onNodeWithText("Sin referencia (", substring = true).assertDoesNotExist()
    }

    @Test
    fun `la fila entera del pendiente abre su ficha encima, y cancelar o descartar vuelve a la lista`() {
        val vm = cartaAbierta()
        val familia = vm.estado.value.familiaId
        abrirPendientes(3)
        val fila = pendiente("Secreto ibérico")
        val alto = fila.getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue("$alto", alto >= 48.dp)
        fila.performTouchInput { click(Offset(right - 2f, centerY)) }
        compose.waitForIdle()
        assertEquals(Ejemplos.SECRETO.id, vm.estado.value.borrador?.id)
        compose.onAllNodesWithText("Referencia a inventario").assertCountEquals(2)
        compose.onNodeWithText(TITULO_PENDIENTES).assertExists()
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Referencia a inventario").assertDoesNotExist()
        pendiente("Secreto ibérico").performClick()
        compose.waitForIdle()

        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = "Otro"))
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Descartar").performClick()
        compose.waitForIdle()
        assertNull(vm.estado.value.borrador)
        pendiente("Secreto ibérico").assertExists()
        assertEquals(familia, vm.estado.value.familiaId)
    }

    /** Pone 1 ud de limón a cada formato de la ficha abierta y la guarda. */
    private fun completarYGuardar(vm: CartaGestionViewModel) {
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.map { it.copy(referencia = listOf(LineaEscandallo(LIMON, Milesimas(1_000)))) }))
        compose.waitForIdle()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `al guardar se vuelve a la lista, sin él si quedó completo, y al completar el último se cierra`() {
        conReferencia("fmt-cana")
        val vm = cartaAbierta()
        abrirPendientes(2)
        // Guardar sin completar: sigue en la lista.
        pendiente("Ensalada mixta").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        assertNull(vm.estado.value.borrador)
        pendiente("Ensalada mixta").performClick()
        compose.waitForIdle()
        completarYGuardar(vm)
        compose.onNodeWithText(TITULO_PENDIENTES).assertExists()
        pendiente("Ensalada mixta").assertDoesNotExist()

        pendiente("Secreto ibérico").performClick()
        compose.waitForIdle()
        completarYGuardar(vm)
        assertNull(vm.estado.value.borrador)
        compose.onNodeWithText(TITULO_PENDIENTES).assertDoesNotExist()
        compose.onNodeWithText("Sin referencia (", substring = true).assertDoesNotExist()
    }

    @Test
    fun `con muchos pendientes la lista se desplaza hasta el último`() {
        runBlocking {
            repeat(40) { i ->
                val id = "prod-varios-$i"
                e.gestionCarta.guardarPlato(
                    Ejemplos.CANA.copy(id = id, nombre = "Refresco $i", orden = 10 + i, formatos = Ejemplos.CANA.formatos.map { it.copy(id = "fmt-$i", productoId = id) }),
                )
            }
        }
        val vm = cartaAbierta()
        abrirPendientes(43)
        val ultimo = vm.estado.value.sinReferenciaPorFamilia.last().second.last().producto
        val lista = compose.onNode(hasScrollToNodeAction() and hasAnyAncestor(isDialog()))
        lista.performScrollToNode(hasText(ultimo.nombre))
        pendiente(ultimo.nombre).performClick()
        compose.waitForIdle()
        assertEquals(ultimo.id, vm.estado.value.borrador?.id)
    }

    private fun abrirMas() {
        compose.onNodeWithText("Más ▾").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `Más lleva a Formatos y a Pases, que ya no están sueltos`() {
        val vm = cartaAbierta()
        listOf("Formatos", "Pases", "Exportar carta").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        abrirMas()
        compose.onNodeWithText("Exportar carta").assertIsEnabled()
        compose.onNodeWithText("Formatos").performClick()
        compose.waitForIdle()
        assertTrue(vm.estado.value.verFormatos)
        // Elegir una cierra el menú.
        compose.onNodeWithText("Exportar carta").assertDoesNotExist()
        vm.cerrarFormatos()
        compose.waitForIdle()

        abrirMas()
        compose.onNodeWithText("Pases").performClick()
        compose.waitForIdle()
        assertTrue(vm.estado.value.verPases)
    }

    @Test
    fun `Exportar carta guarda el CSV en Descargas y lo avisa, y mientras tanto se desactiva`() {
        e.reloj.ts = LocalDateTime.parse("2026-12-18T20:00").atZone(e.zona).toInstant().toEpochMilli()
        val suelta = CompletableDeferred<Unit>()
        e.descargas.alGuardar = { suelta.await() }
        val vm = cartaAbierta()
        abrirMas()
        compose.onNodeWithText("Exportar carta").assertIsEnabled().performClick()
        compose.waitForIdle()
        abrirMas()
        compose.onNodeWithText("Exportar carta").assertIsNotEnabled()
        compose.onNodeWithText("Formatos").assertIsEnabled()
        suelta.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText("Exportar carta").assertIsEnabled()
        assertEquals("Guardado en Descargas: carta_2026-12-18.csv", vm.mensaje.value)
    }

    @Test
    @Config(qualifiers = "w1280dp-h752dp")
    fun `con todos los botones a la izquierda la lista de familias tiene sitio y se desplaza`() {
        runBlocking { repeat(20) { i -> e.gestionCarta.guardarFamilia(Familia("fam-$i", "Familia $i", 100 + i)) } }
        e.sesion.abrir()
        val vm = cartaGestion(casosGestion(e))
        // Encima de la pantalla van la barra de Gestión (64 dp) y las pestañas (48 dp).
        compose.setContent { Box(Modifier.padding(top = 112.dp)) { CartaGestionPantalla(vm) } }
        compose.waitForIdle()

        // La primera que se desplaza es la de familias; la otra, la de productos.
        val lista = compose.onAllNodes(hasScrollToNodeAction())[0]
        val alto = lista.getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue("$alto", alto >= 380.dp)
        val botones = listOf("Sin referencia (3)", "+ Nueva familia", "Más ▾")
        botones.forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        assertTrue(compose.onNodeWithText("Más ▾").getUnclippedBoundsInRoot().bottom <= 752.dp)
        lista.performScrollToNode(hasText("Familia 19"))
        compose.onNodeWithText("Familia 19").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals("fam-19", vm.estado.value.familiaId)
    }

    // --- Márgenes ---

    /** «Más › Márgenes» con la caña perdiendo, el plato de secreto en positivo, la ración sin coste y la ensalada a mano. */
    private fun margenesAbiertos(): CartaGestionViewModel {
        runBlocking {
            e.stock.insertar(ProductoStock("stk-pan", "Pan", UnidadStock.KG, Cents.ZERO, null, activo = true, creadoTs = Ejemplos.T0))
            e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo(BARRIL, Milesimas(1_000))))
            e.escandallos.guardar("fmt-secreto-plato", listOf(LineaEscandallo(BARRIL, Milesimas(1_000))))
            e.escandallos.guardar("fmt-secreto-racion", listOf(LineaEscandallo("stk-pan", Milesimas(100))))
        }
        return abrirMargenes()
    }

    private fun abrirMargenes(): CartaGestionViewModel {
        val vm = cartaAbierta()
        abrirMas()
        compose.onNodeWithText("Márgenes").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(TITULO_MARGENES).assertExists()
        return vm
    }

    private val enDialogo = hasAnyAncestor(isDialog())

    /** La fila de un formato en la lista de márgenes: es lo único que se toca entero. */
    private fun filaMargen(producto: String, detalle: String) =
        compose.onNode(enDialogo and hasClickAction() and hasText(producto) and hasText(detalle))

    private fun enLista(texto: String) = compose.onNode(enDialogo and hasText(texto), useUnmergedTree = true)

    private fun colorDe(texto: String): Color {
        val textos = mutableListOf<TextLayoutResult>()
        enLista(texto).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(textos)
        return textos.single().layoutInput.style.color
    }

    @Test
    fun `Márgenes enseña precio, coste y margen de menor a mayor, y detrás lo que no tiene margen con lo que falta`() {
        margenesAbiertos()
        listOf("Producto y formato", "Precio", "Coste", "Margen", "Margen sobre el precio sin IVA").forEach { enLista(it).assertIsDisplayed() }
        filaMargen("Caña", "1,50 €").assertTextEquals("Caña", "Caña", "1,50 €", "2,50 €", "-1,14 € · -84 %")
        filaMargen("Ensalada mixta", "8,00 €").assertTextEquals("Ensalada mixta", "Unidad · coste a mano", "8,00 €", "2,40 €", "4,87 € · 67 %")
        filaMargen("Secreto ibérico", "Plato").assertTextEquals("Secreto ibérico", "Plato", "9,00 €", "2,50 €", "5,68 € · 69 %")
        filaMargen("Secreto ibérico", "Ración").assertTextEquals("Secreto ibérico", "Ración", "Falta el coste de Pan", "18,00 €", "—", "—")
        val alturas = listOf("-1,14 € · -84 %", "4,87 € · 67 %", "5,68 € · 69 %", "Sin margen todavía", "Falta el coste de Pan")
            .map { enLista(it).getUnclippedBoundsInRoot().top }
        assertEquals(alturas.sorted(), alturas)
        assertEquals(alturas.size, alturas.toSet().size)
    }

    @Test
    fun `solo el margen negativo va en rojo, y lo que no tiene referencia ni coste a mano lo dice`() {
        // 1,36 € sin IVA y 1,36 € de coste: 0, que no es perder.
        runBlocking {
            e.stock.insertar(ProductoStock("stk-justo", "Justo", UnidadStock.UD, Cents(136), null, activo = true, creadoTs = Ejemplos.T0))
            e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo("stk-justo", Milesimas(1_000))))
            e.escandallos.guardar("fmt-secreto-plato", listOf(LineaEscandallo("stk-justo", Milesimas(10_000))))
        }
        abrirMargenes()
        val rojo = colorDe("-5,42 € · -66 %")
        val cero = colorDe("0,00 € · 0 %")
        assertEquals(cero, colorDe("4,87 € · 67 %"))
        assertNotEquals(cero, rojo)
        assertTrue("$rojo", rojo.red > rojo.green && rojo.red > rojo.blue)
        filaMargen("Secreto ibérico", "Ración").assertTextEquals("Secreto ibérico", "Ración", "Sin referencia", "18,00 €", "—", "—")
    }

    @Test
    fun `el buscador filtra por producto sin mirar tildes ni mayúsculas, sin perder el orden, y avisa si no hay ninguno`() {
        margenesAbiertos()
        compose.onNodeWithText("Buscar").performTextInput("IBERICO")
        compose.waitForIdle()
        filaMargen("Secreto ibérico", "Plato").assertExists()
        filaMargen("Secreto ibérico", "Ración").assertExists()
        enLista("Sin margen todavía").assertExists()
        enLista("Ensalada mixta").assertDoesNotExist()

        compose.onNodeWithText("IBERICO").performTextReplacement("ensalada")
        compose.waitForIdle()
        filaMargen("Ensalada mixta", "8,00 €").assertExists()
        enLista("Sin margen todavía").assertDoesNotExist()

        // Se busca el producto, no el formato.
        compose.onNodeWithText("ensalada").performTextReplacement("racion")
        compose.waitForIdle()
        enLista("Ningún producto coincide con la búsqueda").assertExists()
        enLista("No hay productos en la carta").assertDoesNotExist()
    }

    @Test
    fun `tocar una fila abre su ficha encima, y al cancelar o guardar se vuelve a la lista con las cifras nuevas`() {
        val vm = margenesAbiertos()
        val familia = vm.estado.value.familiaId
        compose.onNodeWithText("Buscar").performTextInput("ensalada")
        compose.waitForIdle()
        val fila = filaMargen("Ensalada mixta", "8,00 €")
        assertTrue(fila.getUnclippedBoundsInRoot().let { it.bottom - it.top } >= 48.dp)
        fila.performTouchInput { click(Offset(right - 2f, centerY)) }
        compose.waitForIdle()
        assertEquals(Ejemplos.ENSALADA.id, vm.estado.value.borrador?.id)
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()
        assertNull(vm.estado.value.borrador)
        compose.onNodeWithText(TITULO_MARGENES).assertExists()

        fila.performClick()
        compose.waitForIdle()
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.map { it.copy(precio = "2,20") }))
        compose.waitForIdle()
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        // Con lo buscado, que no se ha perdido.
        compose.onNodeWithText("ensalada").assertExists()
        filaMargen("Ensalada mixta", "2,20 €").assertTextEquals("Ensalada mixta", "Unidad · coste a mano", "2,20 €", "2,40 €", "-0,40 € · -20 %")
        assertEquals(familia, vm.estado.value.familiaId)

        compose.onNodeWithText("Cerrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(TITULO_MARGENES).assertDoesNotExist()
    }

    @Test
    fun `si la carta se queda sin productos, la lista de márgenes sigue abierta y lo dice`() {
        margenesAbiertos()
        val c = e.gestionCarta.flujo.value
        e.gestionCarta.flujo.value = c.copy(platos = c.platos.map { it.copy(activo = false) })
        compose.waitForIdle()
        compose.onNodeWithText(TITULO_MARGENES).assertExists()
        enLista("No hay productos en la carta").assertIsDisplayed()
        enLista("Sin margen todavía").assertDoesNotExist()
    }

    @Test
    fun `con muchos productos la cabecera y el pie no se mueven, y al buscar se vuelve arriba`() {
        runBlocking {
            repeat(60) { i ->
                val id = "prod-varios-$i"
                e.gestionCarta.guardarPlato(
                    Ejemplos.CANA.copy(
                        id = id, nombre = "Refresco ${i + 10}",
                        formatos = Ejemplos.CANA.formatos.map { it.copy(id = "fmt-$i", productoId = id, precio = Cents(200L + i), coste = Cents(50)) },
                    ),
                )
            }
        }
        abrirMargenes()
        val fijos = listOf("Producto y formato", "Precio", "Margen sobre el precio sin IVA")
        val antes = fijos.map { enLista(it).getUnclippedBoundsInRoot().top }
        val lista = compose.onNode(hasScrollToNodeAction() and enDialogo)
        lista.performScrollToNode(hasText("Refresco 69"))
        compose.waitForIdle()
        fijos.forEach { enLista(it).assertIsDisplayed() }
        assertEquals(antes, fijos.map { enLista(it).getUnclippedBoundsInRoot().top })

        compose.onNodeWithText("Buscar").performTextInput("refresco")
        compose.waitForIdle()
        enLista("Refresco 10").assertIsDisplayed()
    }

    /** Los importes de la ensalada, en una línea cada uno, sin pisarse, bajo su cabecera y al lado del nombre o [debajo]. */
    private fun comprobarImportesEnteros(debajo: Boolean) {
        margenesAbiertos()
        val nombre = enLista("Ensalada mixta").getUnclippedBoundsInRoot()
        val importes = listOf("8,00 €", "2,40 €", "4,87 € · 67 %")
        val cajas = importes.map { enLista(it).getUnclippedBoundsInRoot() }
        for ((texto, caja) in importes.zip(cajas)) {
            val textos = mutableListOf<TextLayoutResult>()
            enLista(texto).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(textos)
            assertEquals(texto, 1, textos.single().lineCount)
            assertFalse(texto, textos.single().hasVisualOverflow)
            assertTrue("$texto $caja", caja.right <= 1280.dp && caja.left >= 0.dp)
        }
        // Uno al lado de otro, sin pisarse.
        assertTrue(cajas.zipWithNext().all { (a, b) -> a.right <= b.left })
        if (debajo) assertTrue(cajas.all { it.top >= nombre.bottom }) else assertTrue(cajas.all { it.top < nombre.bottom && it.left >= nombre.right })
        // Cada cabecera acaba donde sus importes.
        assertEquals(cajas.map { it.right }, listOf("Precio", "Coste", "Margen").map { enLista(it).getUnclippedBoundsInRoot().right })
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `la ventana de márgenes es más ancha que un diálogo normal y cabe en la pantalla`() {
        comprobarImportesEnteros(debajo = false)
        val izquierda = enLista("Producto y formato").getUnclippedBoundsInRoot().left
        val derecha = enLista("Margen").getUnclippedBoundsInRoot().right
        assertTrue("${derecha - izquierda}", derecha - izquierda > 560.dp)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `con letra grande los importes siguen enteros al lado del nombre`() {
        RuntimeEnvironment.setFontScale(1.5f)
        comprobarImportesEnteros(debajo = false)
    }

    @Test
    @Config(qualifiers = "w600dp-h800dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `con letra grande y poco ancho los importes van debajo del nombre, enteros`() {
        RuntimeEnvironment.setFontScale(1.5f)
        comprobarImportesEnteros(debajo = true)
    }

    private fun altura(texto: String) = compose.onNodeWithText(texto).getUnclippedBoundsInRoot().top

    private fun abajo(texto: String) = compose.onNodeWithText(texto).getUnclippedBoundsInRoot().bottom

    @Test
    fun `subir y quitar un formato lleva su referencia y quita los errores, que iban por posición`() {
        e.sesion.abrir()
        runBlocking {
            e.escandallos.guardar("fmt-secreto-plato", listOf(LineaEscandallo(BARRIL, Milesimas(200))))
            e.escandallos.guardar("fmt-secreto-racion", listOf(LineaEscandallo(LIMON, Milesimas(1_000))))
        }
        val vm = cartaGestion(casosGestion(e))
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

    private fun abrirReferenciaConPatata() {
        runBlocking {
            e.stock.insertar(ProductoStock("stk-patata", "Patata", UnidadStock.KG, Cents(200), null, activo = true, creadoTs = Ejemplos.T0))
            e.escandallos.guardar(ENSALADA, listOf(LineaEscandallo("stk-patata", Milesimas(250))))
        }
        fichaDeLaEnsalada()
        compose.onNodeWithText("Referencia a inventario").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `en kg sale Rendimiento con 100 bajo la cantidad, dice lo que gasta y la ficha lo resume`() {
        abrirReferenciaConPatata()
        compose.onNodeWithText("Rendimiento %").assertExists()
        assertTrue(altura("Rendimiento %") >= abajo("Cantidad"))
        compose.onAllNodesWithText("Gasta", substring = true).assertCountEquals(0)

        compose.onNodeWithText("100").performTextReplacement("80")
        compose.waitForIdle()
        compose.onNodeWithText("Gasta 0,313 kg", substring = true).assertExists()
        compose.onAllNodesWithText("Coste: 0,63 € (calculado)").onLast().assertExists()
        compose.onNodeWithText("Aceptar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Patata 0,25 kg (80 %)").assertExists()
    }

    @Test
    fun `un rendimiento de más de 100 dice el error en su fila y no cierra`() {
        abrirReferenciaConPatata()
        compose.onNodeWithText("100").performTextReplacement("120")
        compose.onNodeWithText("Aceptar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("El rendimiento de «Patata» tiene que ser un número entero entre 1 y 100 %.", substring = true).assertExists()
        compose.onNodeWithText("Referencia a inventario · Ensalada mixta · Unidad").assertExists()
    }

    @Test
    fun `en unidades no se pide el rendimiento`() {
        runBlocking { e.escandallos.guardar(ENSALADA, listOf(LineaEscandallo(LIMON, Milesimas(1_000)))) }
        fichaDeLaEnsalada()
        compose.onNodeWithText("Referencia a inventario").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cantidad").assertExists()
        compose.onNodeWithText("Rendimiento %").assertDoesNotExist()
    }

    private companion object {
        const val ENSALADA = "fmt-ensalada"
        const val BARRIL = "stk-barril"
        const val LIMON = "stk-limon"
        const val VIEJO = "stk-viejo"
        const val TITULO_PENDIENTES = "Productos sin referencia a inventario"
        const val TITULO_MARGENES = "Márgenes de la carta"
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
