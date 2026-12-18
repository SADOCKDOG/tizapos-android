package es.laterraza.tpv.ui.core.gestion

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gestión › Stock › Mermas (el informe) y › Recuentos (los confirmados y su detalle). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h800dp")
class MermasPantallaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val e = Escenario()
    private val casos = casosGestion(e)

    private fun producto(nombre: String, unidad: UnidadStock, coste: Long, inicial: Long = 10_000): String =
        runBlocking { e.comoEncargado { casos.altaProductoStock(nombre, unidad, Cents(coste), Milesimas(inicial), null, "fam-stock-01") } }

    private fun merma(id: String, cantidad: Long, motivo: MotivoMermaStock, nota: String? = null) =
        runBlocking { e.comoEncargado { casos.mermaDeStock(id, Milesimas(cantidad), motivo, nota) } }

    private fun pantalla(): MermasViewModel {
        e.sesion.abrir()
        val stock = StockViewModel(casos)
        val mermas = MermasViewModel(casos)
        compose.setContent { StockPantalla(stock, RecuentoViewModel(casos), mermas) }
        compose.waitForIdle()
        return mermas
    }

    @Test
    fun `crear el ViewModel no consulta nada`() {
        e.sesion.abrir()
        val vm = MermasViewModel(casos)
        assertNull(vm.estado.value.desde)
        assertTrue(vm.estado.value.recuentos.isEmpty())
    }

    @Test
    fun `el informe enseña el mes en curso, el total, por motivo, por producto y sin coste`() {
        val cerveza = producto("Cerveza barril", UnidadStock.L, 300)
        val pan = producto("Pan", UnidadStock.UD, 0)
        merma(cerveza, 200, MotivoMermaStock.ROTURA)
        merma(cerveza, 1_000, MotivoMermaStock.PERSONAL)
        merma(pan, 2_000, MotivoMermaStock.CADUCADO)
        // Un ajuste de recuento no es una merma.
        runBlocking {
            e.stock.insertarMovimiento(
                MovimientoStock(
                    "rec", cerveza, e.reloj.ts, e.jornada.hoy(), TipoMovimientoStock.RECUENTO, Milesimas(-5_000), Cents(300),
                    motivo = null, nota = null, porId = "emp-encargado", recuentoId = "rec-1",
                ),
            )
        }
        val vm = pantalla()
        compose.onNodeWithText("Mermas").performClick()
        compose.waitForIdle()

        val hoy = runBlocking { e.jornada.hoy() }
        val fecha = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        assertEquals(hoy.withDayOfMonth(1), vm.estado.value.desde)
        assertEquals(hoy.withDayOfMonth(hoy.lengthOfMonth()), vm.estado.value.hasta)
        compose.onNodeWithText("Desde: ${fecha.format(hoy.withDayOfMonth(1))}").assertExists()
        compose.onNodeWithText("Hasta: ${fecha.format(hoy.withDayOfMonth(hoy.lengthOfMonth()))}").assertExists()
        compose.onNodeWithText("Total: 3,60 €").assertExists()
        compose.onNodeWithText("Por motivo").assertExists()
        compose.onNodeWithText("Consumo del personal").assertExists()
        compose.onNodeWithText("Rotura").assertExists()
        compose.onNodeWithText("Caducado o en mal estado").assertExists()
        compose.onNodeWithText("Por producto").performScrollTo().assertExists()
        compose.onNodeWithText("Cerveza barril").performScrollTo().assertExists()
        compose.onNodeWithText("1,2 L").performScrollTo().assertExists()
        compose.onNodeWithText("Pan").performScrollTo().assertExists()
        compose.onNodeWithText("2 ud").performScrollTo().assertExists()
        compose.onNodeWithText("sin coste").performScrollTo().assertExists()
        compose.onNodeWithText("-5 L").assertDoesNotExist()
    }

    @Test
    fun `sin mermas lo dice y Volver deja la lista de stock`() {
        pantalla()
        compose.onNodeWithText("Mermas").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("No hay mermas en esas fechas").assertExists()
        compose.onNodeWithText("Volver").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Añadir producto").assertExists()
    }

    @Test
    fun `Recuentos lista los confirmados con fecha, quién, ajustados y valor, y al tocar enseña el detalle`() {
        val harina = producto("Harina", UnidadStock.KG, 300, inicial = 1_000)
        producto("Sal", UnidadStock.UD, 50, inicial = 5_000)
        val recuento = runBlocking {
            e.comoEncargado {
                val r = casos.abrirRecuento()
                casos.anotarRecuento(r.id, harina, Milesimas(800))
                casos.confirmarRecuento(r.id)
                r
            }
        }
        pantalla()
        compose.onNodeWithText("Recuentos").performClick()
        compose.waitForIdle()
        val fecha = java.time.Instant.ofEpochMilli(e.reloj.ts).atZone(e.zona).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
        compose.onNodeWithText(fecha).assertExists()
        compose.onNodeWithText("Encargado").assertExists()
        compose.onNodeWithText("1").assertExists()
        compose.onNodeWithText("-0,60 €").assertExists()

        compose.onNodeWithText(fecha).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Harina").assertExists()
        compose.onNodeWithText("0,8 kg").assertExists()
        compose.onNodeWithText("1 kg").assertExists()
        compose.onNodeWithText("-0,2 kg").assertExists()
        compose.onNodeWithText("Sal").assertDoesNotExist()
        assertEquals(recuento.id, runBlocking { e.recuentos.confirmados() }.single().id)
    }
}
