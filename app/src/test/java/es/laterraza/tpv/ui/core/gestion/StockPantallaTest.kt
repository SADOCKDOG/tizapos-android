package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performScrollTo
import es.laterraza.tpv.application.conDosCompras
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import java.time.LocalDate
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gestión › Stock en pantalla: la lista con su total, el alta, la ficha y los diálogos de los movimientos. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class StockPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario()
    private val casos = casosGestion(e)

    private fun producto(nombre: String, inicial: Long = 1_250, minimo: Long? = null): String = runBlocking {
        e.comoEncargado { casos.altaProductoStock(nombre, UnidadStock.KG, Cents(120), Milesimas(inicial), minimo?.let(::Milesimas), "fam-stock-01") }
    }

    private fun pantalla(c: CasosGestion = casos): StockViewModel {
        e.sesion.abrir()
        val vm = StockViewModel(c)
        compose.setContent { StockPantalla(vm, RecuentoViewModel(c), MermasViewModel(c)) }
        compose.waitForIdle()
        return vm
    }

    /** Pulsa una opción del menú «Más» de la lista. */
    private fun abrirDeMas(opcion: String) {
        compose.onNodeWithText("Más ▾").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(opcion).performClick()
    }

    @Test
    fun `la lista enseña existencias, coste, valor, bajo mínimos y el valor del almacén`() {
        producto("Harina", inicial = 1_250, minimo = 2_000)
        pantalla()
        compose.onNodeWithText("Harina").assertExists()
        compose.onNodeWithText("1,25 kg").assertExists()
        compose.onNodeWithText("1,20 €/kg").assertExists()
        compose.onNodeWithText("1,50 €").assertExists()
        compose.onNodeWithText("Bajo mínimos").assertExists()
        compose.onNodeWithText("Valor del almacén: 1,50 €").assertExists()
    }

    @Test
    fun `las existencias negativas van en rojo y los de baja se pueden ocultar`() {
        val id = producto("Harina", inicial = 1_000)
        runBlocking { e.comoEncargado { casos.corregirStock(id, Milesimas(-1_500), MotivoCorreccionStock.ERROR, null) } }
        val sal = producto("Sal")
        runBlocking { e.comoEncargado { casos.bajaProductoStock(sal) } }
        pantalla()
        compose.onNodeWithTag(ETIQUETA_NEGATIVAS, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Sal").assertExists()
        compose.onNodeWithText("Ocultar los de baja").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sal").assertDoesNotExist()
    }

    @Test
    fun `con todos de baja y ocultos no dice que la búsqueda no coincide y ofrece mostrarlos`() {
        val sal = producto("Sal")
        runBlocking { e.comoEncargado { casos.bajaProductoStock(sal) } }
        pantalla()
        compose.onNodeWithText("Ocultar los de baja").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Todos los productos están dados de baja").assertExists()
        compose.onNodeWithText("Ningún producto coincide con la búsqueda").assertDoesNotExist()

        compose.onNodeWithText("Buscar por nombre").performTextInput("zzz")
        compose.waitForIdle()
        compose.onNodeWithText("Ningún producto coincide con la búsqueda").assertExists()
        compose.onNodeWithText("Todos los productos están dados de baja").assertDoesNotExist()

        compose.onNodeWithText("zzz").performTextReplacement("")
        compose.waitForIdle()
        compose.onNodeWithText("Mostrarlos").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sal").assertExists()
    }

    @Test
    fun `el buscador filtra sin distinguir tildes`() {
        producto("Azúcar")
        producto("Harina")
        pantalla()
        compose.onNodeWithText("Buscar por nombre").performTextInput("azucar")
        compose.waitForIdle()
        compose.onNodeWithText("Azúcar").assertExists()
        compose.onNodeWithText("Harina").assertDoesNotExist()
    }

    @Test
    fun `Añadir producto da de alta y una cantidad mal escrita lo dice`() {
        pantalla()
        compose.onNodeWithText("Añadir producto").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nombre").performTextInput("Latas")
        compose.onNodeWithText("ud").performClick()
        compose.onNodeWithText("kg").assertExists()
        compose.onNodeWithText("L").assertExists()
        compose.onNodeWithText("Coste por unidad (€)").performTextInput("0,90")
        compose.onNodeWithText("Existencia inicial").performTextInput("2,5")
        compose.onNodeWithText("Mínimo (opcional)").assertExists()
        elegirOpcion("Familia", "Cervezas")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cantidad no válida").assertExists()
        assertTrue(runBlocking { e.stock.todos() }.isEmpty())

        compose.onNodeWithText("2,5").performTextReplacement("12")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        assertEquals("Latas", runBlocking { e.stock.todos() }.single().nombre)
        compose.onNodeWithText("12 ud").assertExists()
    }

    @Test
    fun `la ficha enseña el libro y los botones de un producto activo`() {
        producto("Harina", inicial = 1_000)
        pantalla()
        compose.onNodeWithText("Harina").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Existencia inicial · +1 kg · 1,20 €/kg").assertExists()
        compose.onNodeWithText("Ver más").assertDoesNotExist()
        compose.onNodeWithText("Se usa en").assertDoesNotExist()
        compose.onNodeWithText("Entrada de mercancía").assertExists()
        compose.onNodeWithText("Corrección").assertExists()
        compose.onNodeWithText("Cambiar datos").assertExists()
        compose.onNodeWithText("Dar de baja").assertExists()
        compose.onNodeWithText("Recuperar").assertDoesNotExist()
    }

    @Test
    fun `Dar de baja pregunta antes y Cancelar no lo da de baja`() {
        val id = producto("Harina")
        pantalla()
        compose.onNodeWithText("Harina").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Dar de baja").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("¿Dar de baja “Harina”?").assertExists()
        compose.onNodeWithText("No admitirá movimientos ni cambios hasta que lo recuperes. Su libro se conserva.").assertExists()
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("¿Dar de baja “Harina”?").assertDoesNotExist()
        assertTrue(runBlocking { e.stock.producto(id)!!.activo })

        compose.onNodeWithText("Dar de baja").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Dar de baja").onLast().performClick()
        compose.waitForIdle()
        assertTrue(!runBlocking { e.stock.producto(id)!!.activo })
    }

    @Test
    fun `la ficha de un producto de baja solo ofrece Recuperar`() {
        val id = producto("Harina")
        runBlocking { e.comoEncargado { casos.bajaProductoStock(id) } }
        pantalla()
        compose.onNodeWithText("Harina").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Recuperar").assertExists()
        compose.onNodeWithText("Entrada de mercancía").assertDoesNotExist()
        compose.onNodeWithText("Corrección").assertDoesNotExist()
        compose.onNodeWithText("Cambiar datos").assertDoesNotExist()
        compose.onNodeWithText("Dar de baja").assertDoesNotExist()
    }

    @Test
    fun `una entrada con coste 0 pregunta antes de guardar`() {
        val id = producto("Harina", inicial = 1_000)
        pantalla()
        compose.onNodeWithText("Harina").performClick()
        compose.onNodeWithText("Entrada de mercancía").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cantidad").performTextInput("1")
        compose.onNodeWithText("1,20").performTextReplacement("0")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("¿Entrada sin coste? El coste medio pasará de 1,20 € a 0,60 €/kg").assertExists()
        assertEquals(1, runBlocking { e.stock.guardadosDe(id) }.size)
        compose.onAllNodesWithText("Guardar").onLast().performClick()
        compose.waitForIdle()
        assertEquals(2, runBlocking { e.stock.guardadosDe(id) }.size)
    }

    @Test
    fun `la lista enseña el coste medio y la ficha, también la última compra`() {
        runBlocking { e.stock.conDosCompras("stk-refresco") }
        pantalla()
        compose.onNodeWithText("1,50 €/ud").assertExists()
        compose.onNodeWithText("Refresco").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Coste medio: 1,50 €/ud · Última compra: 2,00 €/ud", substring = true).assertExists()
    }

    @Test
    fun `un producto a 0 euros sale Sin coste en la lista y en la ficha`() {
        runBlocking { e.comoEncargado { casos.altaProductoStock("Sal", UnidadStock.KG, Cents.ZERO, Milesimas(1_000), null, "fam-stock-01") } }
        pantalla()
        compose.onNodeWithText("Sin coste").assertExists()
        compose.onNodeWithText("Sal").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Unidad: kg · Sin coste · Sin mínimo").assertExists()
    }

    @Test
    fun `al apuntar una entrada el diálogo dice cómo queda el coste medio`() {
        runBlocking {
            e.comoEncargado { casos.altaProductoStock("Refresco", UnidadStock.UD, Cents.of(1), Milesimas(10_000), null, "fam-stock-01") }
        }
        pantalla()
        compose.onNodeWithText("Refresco").performClick()
        compose.onNodeWithText("Entrada de mercancía").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("El coste medio pasará", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Cantidad").performTextInput("10")
        compose.onNodeWithText("Coste por unidad (€)").performTextReplacement("2")
        compose.waitForIdle()
        compose.onNodeWithText("El coste medio pasará de 1,00 € a 1,50 €/ud").assertExists()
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
    fun `Guardar se desactiva mientras se guarda la entrada`() {
        val id = producto("Harina", inicial = 1_000)
        val espera = StockQueEspera(e.stock)
        pantalla(casosGestion(e, stock = espera))
        compose.onNodeWithText("Harina").performClick()
        compose.onNodeWithText("Entrada de mercancía").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cantidad").performTextInput("1")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        espera.puerta.complete(Unit)
        compose.waitForIdle()
        assertEquals(2, runBlocking { e.stock.guardadosDe(id) }.size)
    }

    @Test
    fun `la corrección ofrece Sumar y Restar, y los motivos`() {
        val id = producto("Harina", inicial = 1_000)
        pantalla()
        compose.onNodeWithText("Harina").performClick()
        compose.onNodeWithText("Corrección").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sumar").assertExists()
        compose.onNodeWithText("Restar").performClick()
        compose.onNodeWithText("Error al apuntar").assertExists()
        compose.onNodeWithText("Otro").assertExists()
        compose.onNodeWithText("Cantidad").performTextInput("0,5")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        assertEquals(Milesimas(-500), runBlocking { e.stock.guardadosDe(id) }.first().cantidad)
    }

    @Test
    fun `la lista ofrece Recuento, Recuentos y Mermas junto a Añadir producto`() {
        pantalla()
        compose.onNodeWithText("Añadir producto").assertExists()
        compose.onNodeWithText("Recuento").assertExists()
        compose.onNodeWithText("Recuentos").assertExists()
        compose.onNodeWithText("Mermas").assertExists()
    }

    @Test
    fun `la merma ofrece los cuatro motivos sin ninguno marcado, deja el error dentro y apunta`() {
        val id = producto("Harina", inicial = 1_000)
        pantalla()
        compose.onNodeWithText("Harina").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Merma").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Rotura").assertIsNotSelected()
        compose.onNodeWithText("Caducado o en mal estado").assertIsNotSelected()
        compose.onNodeWithText("Consumo del personal").assertIsNotSelected()
        compose.onNodeWithText("Otro").assertIsNotSelected()
        compose.onNodeWithText("Anulación").assertDoesNotExist()
        compose.onNodeWithText("Nota (opcional)").assertExists()
        compose.onNodeWithText("Cancelar").assertExists()

        compose.onNodeWithText("Cantidad").performTextInput("0,2")
        compose.onNodeWithText("Otro").performClick()
        compose.onNodeWithText("Nota").assertExists()
        compose.onNodeWithText("Apuntar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Escribe una nota que explique el motivo.").assertExists()
        assertEquals(1, runBlocking { e.stock.guardadosDe(id) }.size)

        compose.onNodeWithText("Rotura").performClick()
        compose.onNodeWithText("Apuntar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Apuntar").assertDoesNotExist()
        assertEquals(Milesimas(-200), runBlocking { e.stock.guardadosDe(id) }.first().cantidad)
        compose.onNodeWithText("Merma · Rotura · -0,2 kg · 0,24 €").assertExists()
    }

    @Test
    fun `la ficha dice dónde se usa, lee las ventas con su ticket y carga más con Ver más`() {
        val id = runBlocking {
            e.comoEncargado { casos.altaProductoStock("Cerveza barril", UnidadStock.L, Cents(250), Milesimas(100_000), null, "fam-stock-01") }
        }
        runBlocking {
            e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo(id, Milesimas(200))))
            e.ventas.ventas["venta-1"] = Venta(
                "venta-1", "T", 123, "cuenta-x", e.reloj.ts, "emp-encargado", "disp-1", emptyList(),
                Pago(MetodoPago.EFECTIVO, Cents.ZERO, null, null),
            )
            (1..55).forEach { i ->
                e.stock.insertarMovimiento(
                    MovimientoStock(
                        "m-%03d".format(i), id, e.reloj.ts + i * 60_000L, LocalDate.of(2026, 11, 12), TipoMovimientoStock.VENTA,
                        Milesimas(-400), costeUnitario = null, motivo = null, nota = null, porId = "emp-encargado", ventaId = "venta-1",
                    ),
                )
            }
        }
        pantalla()
        compose.onNodeWithText("Cerveza barril").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Se usa en").assertExists()
        compose.onNodeWithText("Caña · Caña").assertExists()
        compose.onAllNodesWithText("Venta · T-000123 · -0,4 L").assertCountEquals(50)
        compose.onNodeWithText("Existencia inicial · +100 L · 2,50 €/L").assertDoesNotExist()

        compose.onNodeWithText("Ver más").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Venta · T-000123 · -0,4 L").assertCountEquals(55)
        compose.onNodeWithText("Existencia inicial · +100 L · 2,50 €/L").assertExists()
        compose.onNodeWithText("Ver más").assertDoesNotExist()
    }

    @Test
    fun `dar de baja un producto en uso no lo da de baja`() {
        val id = producto("Harina")
        runBlocking { e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo(id, Milesimas(200)))) }
        e.sesion.abrir()
        val vm = StockViewModel(casos)
        compose.setContent { StockPantalla(vm, RecuentoViewModel(casos), MermasViewModel(casos)) }
        compose.waitForIdle()
        compose.onNodeWithText("Harina").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Dar de baja").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Dar de baja").onLast().performClick()
        compose.waitForIdle()
        // Dentro de la ficha, en rojo debajo de los botones, y no en el aviso general, que la ficha taparía.
        compose.onNodeWithTag(ETIQUETA_ERROR_FICHA).assertTextEquals("Quítalo antes de: Caña · Caña")
        assertNull(vm.mensaje.value)
        assertTrue(runBlocking { e.stock.producto(id)!!.activo })
        compose.onNodeWithText("Cerrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(ETIQUETA_ERROR_FICHA).assertDoesNotExist()
    }

    // --- Clasificación: grupos, chips, selectores y maestros ---

    /** Abre el selector con esa etiqueta y toca la opción de su menú. */
    private fun elegirOpcion(etiqueta: String, opcion: String) {
        compose.onNodeWithText(etiqueta).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(hasText(opcion) and hasAnyAncestor(isPopup())).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun clasificado(nombre: String, familiaId: String?): String = runBlocking {
        e.comoEncargado {
            casos.altaProductoStock(nombre, UnidadStock.KG, Cents(120), Milesimas(1_000), null, familiaId, exigirFamilia = false)
        }
    }

    @Test
    fun `cada grupo lleva su cabecera con Sin familia al final y un chip por familia filtra`() {
        clasificado("Rioja", "fam-stock-03")
        clasificado("Barril", "fam-stock-01")
        clasificado("Suelto", null)
        pantalla()
        compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA).assertCountEquals(3)
        compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA)[0].assertTextEquals("Cervezas")
        compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA)[1].assertTextEquals("Vinos")
        compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA)[2].assertTextEquals("Sin familia")

        compose.onNodeWithTag(etiquetaChipFamilia("fam-stock-03")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Rioja").assertExists()
        compose.onNodeWithText("Barril").assertDoesNotExist()
        compose.onNodeWithText("Suelto").assertDoesNotExist()
        compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA).assertCountEquals(1)

        compose.onNodeWithTag(etiquetaChipFamilia(SIN_FAMILIA_ID)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Suelto").assertExists()
        compose.onNodeWithText("Rioja").assertDoesNotExist()

        compose.onNodeWithTag(etiquetaChipFamilia(null)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Rioja").assertExists()
        compose.onNodeWithText("Barril").assertExists()
    }

    @Test
    fun `con un chip y ningún producto que mostrar no habla de la búsqueda salvo que haya texto`() {
        clasificado("Barril", "fam-stock-01")
        runBlocking { e.comoEncargado { casos.bajaProductoStock(clasificado("Rioja", "fam-stock-03")) } }
        clasificado("Suelto", null).let { id -> runBlocking { e.comoEncargado { casos.bajaProductoStock(id) } } }
        pantalla()
        compose.onNodeWithTag(etiquetaChipFamilia(SIN_FAMILIA_ID)).performClick()
        compose.onNodeWithText("Ocultar los de baja").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("No hay productos sin familia").assertExists()
        compose.onNodeWithText("Ningún producto coincide con la búsqueda").assertDoesNotExist()

        compose.onNodeWithText("Ocultar los de baja").performClick()
        compose.onNodeWithTag(etiquetaChipFamilia("fam-stock-03")).performClick()
        compose.onNodeWithText("Ocultar los de baja").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("No hay productos en esta familia").assertExists()

        compose.onNodeWithText("Buscar por nombre").performTextInput("zzz")
        compose.waitForIdle()
        compose.onNodeWithText("Ningún producto coincide con la búsqueda").assertExists()
        compose.onNodeWithText("No hay productos en esta familia").assertDoesNotExist()
    }

    @Test
    fun `sin productos sin familia no hay chip de Sin familia`() {
        clasificado("Barril", "fam-stock-01")
        pantalla()
        compose.onNodeWithTag(etiquetaChipFamilia(null)).assertExists()
        compose.onNodeWithTag(etiquetaChipFamilia("fam-stock-01")).assertExists()
        compose.onNodeWithTag(etiquetaChipFamilia(SIN_FAMILIA_ID)).assertDoesNotExist()
    }

    @Test
    fun `el buscador cola encuentra las dos y azucar sin tilde solo la de azúcar`() {
        clasificado("Refresco de cola", "fam-stock-02")
        clasificado("Refresco de cola sin azúcar", "fam-stock-02")
        clasificado("Harina", "fam-stock-12")
        pantalla()
        compose.onNodeWithText("Buscar por nombre").performTextInput("cola")
        compose.waitForIdle()
        compose.onNodeWithText("Refresco de cola").assertExists()
        compose.onNodeWithText("Refresco de cola sin azúcar").assertExists()
        compose.onNodeWithText("Harina").assertDoesNotExist()
        compose.onNodeWithText("cola").performTextReplacement("azucar")
        compose.waitForIdle()
        compose.onNodeWithText("Refresco de cola").assertDoesNotExist()
        compose.onNodeWithText("Refresco de cola sin azúcar").assertExists()
    }

    @Test
    fun `el alta tiene Familia, Tipo con Materia prima, Proveedor y Ubicación con Ninguno`() {
        pantalla()
        compose.onNodeWithText("Añadir producto").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Familia").assertExists()
        compose.onNodeWithText("Proveedor").assertExists()
        compose.onNodeWithText("Ubicación").assertExists()
        compose.onNodeWithText("Materia prima").assertExists()
        compose.onNodeWithText("Elaboración propia").assertExists()
        compose.onNodeWithText("Mercancía").assertExists()

        compose.onNodeWithText("Proveedor").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Ninguno") and hasAnyAncestor(isPopup())).assertExists()
        compose.onNode(hasText("Ninguno") and hasAnyAncestor(isPopup())).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Ubicación").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Ninguna") and hasAnyAncestor(isPopup())).assertExists()
        compose.onNode(hasText("Barra") and hasAnyAncestor(isPopup())).assertExists()
    }

    @Test
    fun `el alta sin familia lo dice y con la clasificación elegida la guarda`() {
        pantalla()
        compose.onNodeWithText("Añadir producto").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nombre").performTextInput("Rioja")
        compose.onNodeWithText("Coste por unidad (€)").performTextInput("3")
        compose.onNodeWithText("Existencia inicial").performTextInput("6")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Elige la familia").assertExists()
        assertTrue(runBlocking { e.stock.todos() }.isEmpty())

        elegirOpcion("Familia", "Vinos")
        compose.onNodeWithText("Mercancía").performScrollTo().performClick()
        elegirOpcion("Ubicación", "Barra")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        val p = runBlocking { e.stock.todos() }.single()
        assertEquals("fam-stock-03", p.familiaId)
        assertEquals(TipoArticulo.MERCANCIA, p.tipo)
        assertEquals("loc-barra", p.ubicacionId)
        assertEquals(null, p.proveedorId)
    }

    @Test
    fun `cambiar datos trae la clasificación y permite clasificar un producto sin familia`() {
        val id = clasificado("Harina", null)
        pantalla()
        compose.onNodeWithText("Harina").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Familia: Sin familia · Tipo: Materia prima").assertExists()
        compose.onNodeWithText("Proveedor: Sin proveedor · Ubicación: Sin ubicación").assertExists()
        compose.onNodeWithText("Cambiar datos").performClick()
        compose.waitForIdle()
        // Sin elegir familia se puede guardar.
        compose.onNodeWithText("Coste por unidad (€)").performTextReplacement("2")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        assertEquals(null, runBlocking { e.stock.producto(id)!!.familiaId })

        compose.onNodeWithText("Cambiar datos").performClick()
        compose.waitForIdle()
        elegirOpcion("Familia", "Despensa y salsas")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        assertEquals("fam-stock-13", runBlocking { e.stock.producto(id)!!.familiaId })
        compose.onNodeWithText("Familia: Despensa y salsas · Tipo: Materia prima").assertExists()
    }

    @Test
    fun `la ubicación de baja de un producto se enseña marcada y no se ofrece a otros`() {
        val id = clasificado("Harina", "fam-stock-13")
        runBlocking {
            e.comoEncargado {
                casos.cambiarProductoStock(id, "Harina", Cents(120), null, "fam-stock-13", TipoArticulo.MATERIA_PRIMA, null, "loc-camara")
            }
        }
        // Un producto activo con la ubicación bloquea su baja: se da de baja el producto, la ubicación y se recupera.
        runBlocking { e.comoEncargado { casos.bajaProductoStock(id) } }
        runBlocking { e.comoEncargado { casos.bajaMaestroStock(TipoMaestroStock.UBICACION, "loc-camara") } }
        runBlocking { e.comoEncargado { casos.recuperarProductoStock(id) } }
        pantalla()
        compose.onNodeWithText("Harina").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cambiar datos").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cámara (de baja)").assertExists()
        compose.onNodeWithText("Ubicación").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Almacén") and hasAnyAncestor(isPopup())).assertExists()
        compose.onNode(hasText("Cámara (de baja)") and hasAnyAncestor(isPopup())).assertExists()
        compose.onNode(hasText("Cámara") and hasAnyAncestor(isPopup())).assertDoesNotExist()
    }

    @Test
    fun `los botones Familias, Proveedores y Ubicaciones abren su lista con sus acciones`() {
        pantalla()
        abrirDeMas("Familias")
        compose.waitForIdle()
        compose.onNodeWithText("+ Nueva familia").assertExists()
        compose.onAllNodesWithText("Cambiar nombre").assertCountEquals(15)
        compose.onAllNodesWithText("Dar de baja").assertCountEquals(15)
        compose.onAllNodesWithText("↑").assertCountEquals(15)
        compose.onAllNodesWithText("↓").assertCountEquals(15)
        compose.onNodeWithText("Cervezas").assertExists()
        compose.onNodeWithText("Cerrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("+ Nueva familia").assertDoesNotExist()

        abrirDeMas("Proveedores")
        compose.waitForIdle()
        compose.onNodeWithText("+ Nuevo proveedor").assertExists()
        compose.onNodeWithText("Cerrar").performClick()
        compose.waitForIdle()

        abrirDeMas("Ubicaciones")
        compose.waitForIdle()
        compose.onNodeWithText("+ Nueva ubicación").assertExists()
        compose.onNodeWithText("Barra").assertExists()
    }

    @Test
    fun `un maestro nuevo se da de alta y un nombre repetido sale en su diálogo sin cerrarlo`() {
        pantalla()
        abrirDeMas("Proveedores")
        compose.waitForIdle()
        compose.onNodeWithText("+ Nuevo proveedor").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nombre").performTextInput("Makro")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        assertEquals(listOf("Makro"), runBlocking { e.maestrosStock.todos(TipoMaestroStock.PROVEEDOR) }.map { it.nombre })
        compose.onNodeWithText("Makro").assertExists()

        compose.onNodeWithText("+ Nuevo proveedor").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nombre").performTextInput("makro")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Ya existe un proveedor con ese nombre").assertExists()
        compose.onNodeWithText("Nombre").assertExists()
        assertEquals(1, runBlocking { e.maestrosStock.todos(TipoMaestroStock.PROVEEDOR) }.size)
    }

    @Test
    fun `dar de baja una familia en uso lo dice dentro de la lista y no la cierra`() {
        clasificado("Barril", "fam-stock-01")
        pantalla()
        abrirDeMas("Familias")
        compose.waitForIdle()
        compose.onAllNodesWithText("Dar de baja")[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("La usa 1 producto de inventario activo: Barril").assertExists()
        // Sale encima de la lista, fuera de la columna que se desplaza: con muchas familias no queda fuera de la vista.
        compose.onNode(hasText("La usa 1 producto de inventario activo: Barril") and !hasAnyAncestor(hasScrollAction())).assertExists()
        compose.onNodeWithText("+ Nueva familia").assertExists()
        assertTrue(runBlocking { e.maestrosStock.maestro(TipoMaestroStock.FAMILIA, "fam-stock-01")!!.activo })

        compose.onAllNodesWithText("Dar de baja")[1].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Bebidas sin alcohol (de baja)").assertExists()
        compose.onNodeWithText("Recuperar").performClick()
        compose.waitForIdle()
        assertTrue(runBlocking { e.maestrosStock.maestro(TipoMaestroStock.FAMILIA, "fam-stock-02")!!.activo })
    }

    @Test
    fun `una familia llamada Sin familia con productos y otros sin familia salen como dos grupos sin romper la lista`() {
        val propia = runBlocking { e.comoEncargado { casos.altaMaestroStock(TipoMaestroStock.FAMILIA, "Sin familia") } }
        clasificado("Raro", propia)
        clasificado("Suelto", null)
        pantalla()
        compose.onAllNodesWithTag(ETIQUETA_CABECERA_FAMILIA).assertCountEquals(2)
        compose.onNodeWithText("Raro").assertExists()
        compose.onNodeWithText("Suelto").assertExists()
    }

    @Test
    fun `Más guarda importar géneros y los maestros, y se cierra al elegir`() {
        pantalla()
        val opciones = listOf("Importar géneros", "Familias", "Proveedores", "Ubicaciones")
        opciones.forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithText("Más ▾").performClick()
        compose.waitForIdle()
        opciones.forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Familias").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("+ Nueva familia").assertExists()
        compose.onNodeWithText("Importar géneros").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w480dp-h800dp")
    fun `los chips de familia van en una sola fila que se desliza hasta el último`() {
        (1..15).forEach { clasificado("Producto $it", "fam-stock-%02d".format(it)) }
        pantalla()
        val todas = compose.onNodeWithTag(etiquetaChipFamilia(null)).getUnclippedBoundsInRoot().top
        (1..15).forEach {
            assertEquals(todas, compose.onNodeWithTag(etiquetaChipFamilia("fam-stock-%02d".format(it))).getUnclippedBoundsInRoot().top)
        }
        val ultimo = compose.onNodeWithTag(etiquetaChipFamilia("fam-stock-15"))
        ultimo.assertIsNotDisplayed()
        ultimo.performScrollTo()
        ultimo.assertIsDisplayed()
        ultimo.performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Producto 15").assertExists()
        compose.onNodeWithText("Producto 1").assertDoesNotExist()
    }

    @Test
    fun `en la lista de un maestro el nombre va en su línea, encima de sus botones`() {
        pantalla()
        abrirDeMas("Familias")
        compose.waitForIdle()
        val nombre = compose.onNodeWithText("Cervezas").getUnclippedBoundsInRoot()
        val boton = compose.onAllNodesWithText("Cambiar nombre")[0].getUnclippedBoundsInRoot()
        assertTrue("el nombre (${nombre.bottom}) queda al lado de los botones (${boton.top})", nombre.bottom <= boton.top)
    }
}
