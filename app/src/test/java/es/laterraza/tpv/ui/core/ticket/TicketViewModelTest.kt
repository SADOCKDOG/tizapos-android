package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TicketViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario()
    private val vm by lazy { TicketViewModel(e.ventas) }

    @Test
    fun `carga la venta cobrada`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta

        vm.abrir(venta.id)
        assertTrue(vm.estado.value.cargada)
        assertEquals(venta, vm.estado.value.venta)
    }

    @Test
    fun `una venta que no existe se queda en nada`() = runTest {
        vm.abrir("no-existe")
        assertTrue(vm.estado.value.cargada)
        assertNull(vm.estado.value.venta)
    }
}
