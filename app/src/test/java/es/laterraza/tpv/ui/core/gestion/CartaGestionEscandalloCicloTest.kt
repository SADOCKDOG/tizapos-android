package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Gestión › Carta, referencia a inventario, con un dispatcher estándar: `estado` (un `combine`) va un paso por detrás de `local`
 * hasta que el planificador avanza. Guardar tiene que leer de `local`, no de `estado`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CartaGestionEscandalloCicloTest {

    private val despachador = StandardTestDispatcher()

    @get:Rule val main = ReglaMain(despachador)

    private val e = Escenario().apply {
        runBlocking {
            stock.insertar(ProductoStock(BARRIL, "Cerveza barril", UnidadStock.L, Cents(250), null, activo = true, creadoTs = Ejemplos.T0))
        }
    }

    @Before
    fun dentro() = e.sesion.abrir()

    private class Contador(private val base: EscandallosRepository) : EscandallosRepository by base {
        val guardados = mutableListOf<List<LineaEscandallo>>()

        override suspend fun guardar(formatoId: String, lineas: List<LineaEscandallo>) {
            guardados += lineas
            base.guardar(formatoId, lineas)
        }
    }

    /** Un producto nuevo con la ventana de su referencia abierta y una fila sin cantidad. */
    private fun CartaGestionViewModel.preparar() {
        despachador.scheduler.advanceUntilIdle()
        editar(null)
        despachador.scheduler.advanceUntilIdle()
        val b = estado.value.borrador!!
        cambiarBorrador(b.copy(nombre = "Clara", formatos = listOf(b.formatos.single().copy(precio = "2"))))
        abrirEscandallo(0)
        despachador.scheduler.advanceUntilIdle()
        anadirIngrediente(BARRIL)
        despachador.scheduler.advanceUntilIdle()
    }

    @Test
    fun `la última tecla seguida de Aceptar y Guardar en el mismo ciclo guarda el valor nuevo`() {
        val contador = Contador(e.escandallos)
        val vm = CartaGestionViewModel(casosGestion(e, escandallos = contador))
        vm.preparar()

        vm.cambiarCantidadIngrediente(BARRIL, "0,2")
        vm.aceptarEscandallo()
        vm.guardar()
        despachador.scheduler.advanceUntilIdle()

        assertEquals(listOf(listOf(LineaEscandallo(BARRIL, Milesimas(200)))), contador.guardados)
        assertNull(vm.estado.value.edicionEscandallo)
        assertNull(vm.estado.value.borrador)
    }

    @Test
    fun `un doble toque en Guardar en el mismo ciclo da de alta un solo producto`() {
        val contador = Contador(e.escandallos)
        val vm = CartaGestionViewModel(casosGestion(e, escandallos = contador))
        vm.preparar()
        vm.cambiarCantidadIngrediente(BARRIL, "0,2")
        vm.aceptarEscandallo()

        vm.guardar()
        vm.guardar()
        despachador.scheduler.advanceUntilIdle()

        assertEquals(1, contador.guardados.size)
        assertEquals(1, e.gestionCarta.flujo.value.platos.count { it.producto.nombre == "Clara" })
    }

    @Test
    fun `un doble toque en Guardar del alta de inventario en el mismo ciclo crea uno solo y lo añade`() {
        val vm = CartaGestionViewModel(casosGestion(e))
        vm.preparar()
        vm.abrirAltaInventario("Pan")
        despachador.scheduler.advanceUntilIdle()
        vm.cambiarAltaInventario(vm.estado.value.altaInventario!!.copy(familiaId = "fam-stock-12"))

        vm.guardarAltaInventario()
        vm.guardarAltaInventario()
        despachador.scheduler.advanceUntilIdle()

        val pan = runBlocking { e.stock.todos() }.single { it.id != BARRIL }
        assertEquals("Pan", pan.nombre)
        assertEquals(listOf(BARRIL, pan.id), vm.estado.value.edicionEscandallo!!.filas.map { it.productoStockId })
        assertEquals("un segundo intento lo taparía con «nombre repetido»", "Producto de inventario «Pan» creado", vm.mensaje.value)
        assertNull(vm.estado.value.altaInventario)
    }

    private companion object {
        const val BARRIL = "stk-barril"
    }
}
