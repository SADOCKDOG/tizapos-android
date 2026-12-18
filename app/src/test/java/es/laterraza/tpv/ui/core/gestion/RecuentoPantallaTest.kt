package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.inventario.EstadoRecuento
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gestión › Stock › Recuento en pantalla: a ciegas, guardado al salir del campo, diferencias, confirmar y descartar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class RecuentoPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario()
    private val casos = casosGestion(e)

    private fun producto(nombre: String, unidad: UnidadStock = UnidadStock.KG, coste: Long = 300, inicial: Long = 1_000): String =
        runBlocking { e.comoEncargado { casos.altaProductoStock(nombre, unidad, Cents(coste), Milesimas(inicial), null, "fam-stock-01") } }

    private fun recuento() = pantalla().also {
        compose.onNodeWithText("Recuento").performClick()
        compose.waitForIdle()
    }

    private fun pantalla(): StockViewModel {
        e.sesion.abrir()
        val stock = StockViewModel(casos)
        compose.setContent { StockPantalla(stock, RecuentoViewModel(casos), MermasViewModel(casos)) }
        compose.waitForIdle()
        return stock
    }

    private fun abierto() = runBlocking { e.recuentos.abierto() }

    @Test
    fun `la lista de stock no empieza ningún recuento hasta tocar Recuento`() {
        producto("Harina")
        pantalla()
        assertNull(abierto())
        compose.onNodeWithText("Recuento").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Recuento del almacén").assertExists()
        assertEquals(EstadoRecuento.ABIERTO, abierto()!!.estado)
    }

    @Test
    fun `el recuento enseña nombre y unidad, pero no las existencias`() {
        producto("Harina", inicial = 1_250)
        producto("Sal", UnidadStock.UD, inicial = 7_000)
        recuento()
        compose.onNodeWithText("Harina").assertExists()
        compose.onNodeWithText("Sal").assertExists()
        compose.onNodeWithText("1,25 kg").assertDoesNotExist()
        compose.onNodeWithText("1,25").assertDoesNotExist()
        compose.onNodeWithText("7 ud").assertDoesNotExist()
        compose.onNodeWithText("Valor del almacén", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Buscar por nombre").assertExists()
    }

    @Test
    fun `escribir y salir del campo apunta lo contado`() {
        val harina = producto("Harina")
        val sal = producto("Sal", UnidadStock.UD)
        recuento()
        compose.onNodeWithTag(etiquetaCampoRecuento(harina)).performClick()
        compose.onNodeWithTag(etiquetaCampoRecuento(harina)).performTextInput("0,75")
        compose.waitForIdle()
        assertTrue(runBlocking { e.recuentos.lineas(abierto()!!.id) }.isEmpty())

        // Al pasar al campo siguiente, el primero pierde el foco y se guarda.
        compose.onNodeWithTag(etiquetaCampoRecuento(sal)).performClick()
        compose.waitForIdle()
        assertEquals(Milesimas(750), runBlocking { e.recuentos.lineas(abierto()!!.id) }.single { it.productoId == harina }.contado)
    }

    @Test
    fun `las diferencias avisan si cambió mientras se contaba y dicen los no contados, y Confirmar pregunta y vuelve a Stock`() {
        val harina = producto("Harina", coste = 300, inicial = 1_000)
        producto("Sal", UnidadStock.UD)
        recuento()
        compose.onNodeWithTag(etiquetaCampoRecuento(harina)).performClick()
        compose.onNodeWithTag(etiquetaCampoRecuento(harina)).performTextInput("1,4")
        compose.onNodeWithText("Ver diferencias").performClick()
        compose.waitForIdle()
        // Una venta después de escribir la cantidad.
        e.reloj.ts += 60_000
        runBlocking {
            e.stock.insertarMovimiento(
                MovimientoStock(
                    "venta-1", harina, e.reloj.ts, LocalDate.of(2026, 11, 12), TipoMovimientoStock.VENTA, Milesimas(-100), null,
                    motivo = null, nota = null, porId = "emp-encargado", ventaId = "v-1",
                ),
            )
        }
        compose.onNodeWithText("Volver a contar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Ver diferencias").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Ha cambiado mientras contabas: cuéntalo otra vez o confirma").assertExists()
        compose.onNodeWithText("No contados: 1").assertExists()
        compose.onNodeWithText("1,4 kg").assertExists()
        compose.onNodeWithText("0,9 kg").assertExists()
        compose.onNodeWithText("+0,5 kg").assertExists()
        compose.onNodeWithText("1,50 €").assertExists()
        compose.onNodeWithText("Total: 1,50 €").assertExists()

        compose.onNodeWithText("Confirmar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Se apuntarán 1 ajustes por 1,50 €.").assertExists()
        compose.onAllNodesWithText("Confirmar").onLast().performClick()
        compose.waitForIdle()

        assertEquals(Milesimas(500), runBlocking { e.stock.guardadosDe(harina) }.single { it.tipo == TipoMovimientoStock.RECUENTO }.cantidad)
        assertEquals(EstadoRecuento.CONFIRMADO, runBlocking { e.recuentos.confirmados() }.single().estado)
        compose.onNodeWithText("Añadir producto").assertExists()
        compose.onNodeWithText("Recuento del almacén").assertDoesNotExist()
    }

    @Test
    fun `una diferencia negativa sale en rojo`() {
        val harina = producto("Harina", coste = 300, inicial = 1_000)
        recuento()
        compose.onNodeWithTag(etiquetaCampoRecuento(harina)).performClick()
        compose.onNodeWithTag(etiquetaCampoRecuento(harina)).performTextInput("0,5")
        compose.onNodeWithText("Ver diferencias").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(ETIQUETA_DIFERENCIA_NEGATIVA, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("-0,5 kg", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `con una cuenta abierta con algo enviado, las diferencias y la confirmación avisan`() {
        val harina = producto("Harina", coste = 300, inicial = 1_000)
        runBlocking {
            var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
            c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
            e.enviar(c.id, c.version)
        }
        recuento()
        compose.onNodeWithTag(etiquetaCampoRecuento(harina)).performClick()
        compose.onNodeWithTag(etiquetaCampoRecuento(harina)).performTextInput("0,5")
        compose.onNodeWithText("Ver diferencias").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(AVISO_UNA).assertExists()

        compose.onNodeWithText("Confirmar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Se apuntarán 1 ajustes por -1,50 €.").assertExists()
        compose.onAllNodesWithText(AVISO_UNA).assertCountEquals(2)
    }

    @Test
    fun `sin cuentas abiertas con algo enviado no hay aviso`() {
        val harina = producto("Harina", coste = 300, inicial = 1_000)
        // Una cuenta abierta con lo pedido aún sin enviar no avisa.
        runBlocking {
            val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
            e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        }
        recuento()
        compose.onNodeWithTag(etiquetaCampoRecuento(harina)).performClick()
        compose.onNodeWithTag(etiquetaCampoRecuento(harina)).performTextInput("0,5")
        compose.onNodeWithText("Ver diferencias").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Total: -1,50 €").assertExists()
        compose.onNodeWithText("cuenta abierta", substring = true).assertDoesNotExist()
        compose.onNodeWithText("cuentas abiertas", substring = true).assertDoesNotExist()

        compose.onNodeWithText("Confirmar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Se apuntarán 1 ajustes por -1,50 €.").assertExists()
        compose.onNodeWithText("cuenta abierta", substring = true).assertDoesNotExist()
    }

    @Test
    fun `Descartar recuento pregunta y deja el recuento descartado`() {
        producto("Harina")
        recuento()
        val id = abierto()!!.id
        compose.onNodeWithText("Descartar recuento").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("¿Descartar el recuento? Lo escrito se pierde.").assertExists()
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitForIdle()
        assertEquals(EstadoRecuento.ABIERTO, runBlocking { e.recuentos.recuento(id) }!!.estado)

        compose.onNodeWithText("Descartar recuento").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Descartar").onLast().performClick()
        compose.waitForIdle()
        assertEquals(EstadoRecuento.DESCARTADO, runBlocking { e.recuentos.recuento(id) }!!.estado)
        compose.onNodeWithText("Añadir producto").assertExists()
    }

    private companion object {
        const val AVISO_UNA = "Hay 1 cuenta abierta con lo servido sin cobrar. Cóbrala o anúlala antes de confirmar: " +
            "si no, el recuento restará dos veces lo servido."
    }
}
