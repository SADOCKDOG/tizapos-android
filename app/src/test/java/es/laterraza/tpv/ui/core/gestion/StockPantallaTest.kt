package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performScrollTo
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import java.time.LocalDate
import androidx.compose.ui.test.junit4.createComposeRule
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
        val vm = pantalla()
        compose.onNodeWithText("Añadir producto").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nombre").performTextInput("Latas")
        compose.onNodeWithText("ud").performClick()
        compose.onNodeWithText("kg").assertExists()
        compose.onNodeWithText("L").assertExists()
        compose.onNodeWithText("Coste por unidad (€)").performTextInput("0,90")
        compose.onNodeWithText("Existencia inicial").performTextInput("2,5")
        compose.onNodeWithText("Mínimo (opcional)").assertExists()
        // El selector de la familia llega con la pantalla de clasificación: mientras, se elige por el modelo.
        vm.cambiarAlta(vm.estado.value.alta!!.copy(familiaId = "fam-stock-01"))
        compose.waitForIdle()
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
        compose.onNodeWithText("¿Entrada sin coste? El coste del producto pasará a 0,00 €").assertExists()
        assertEquals(1, runBlocking { e.stock.guardadosDe(id) }.size)
        compose.onAllNodesWithText("Guardar").onLast().performClick()
        compose.waitForIdle()
        assertEquals(2, runBlocking { e.stock.guardadosDe(id) }.size)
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
}

