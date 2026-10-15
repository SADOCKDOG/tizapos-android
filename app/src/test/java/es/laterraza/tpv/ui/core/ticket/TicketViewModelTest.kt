package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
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
    private val vm by lazy { TicketViewModel(e.ventas, e.emisores) }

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
    fun `si leer la venta falla la pantalla deja de cargar y avisa`() = runTest {
        val roto = TicketViewModel(object : SaleRepository by e.ventas {
            override suspend fun venta(id: String): Venta? = throw IllegalStateException("base rota")
        }, e.emisores)
        roto.abrir("v1")
        assertTrue(roto.estado.value.cargada)
        assertNull(roto.estado.value.venta)
        assertEquals(MENSAJE_FALLO_INESPERADO, roto.mensaje.value)
    }

    @Test
    fun `una venta que no existe se queda en nada`() = runTest {
        vm.abrir("no-existe")
        assertTrue(vm.estado.value.cargada)
        assertNull(vm.estado.value.venta)
    }

    @Test
    fun `el ticket trae el emisor de su venta aunque luego cambien los datos del bar`() = runTest {
        e.emisores.insertar(Ejemplos.EMISOR)
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta
        e.emisores.insertar(Ejemplos.EMISOR.copy(id = "emisor-2", titular = "Otro Titular", ts = Ejemplos.T0 + 1))

        vm.abrir(venta.id)
        assertEquals(Ejemplos.EMISOR, vm.estado.value.emisor)
    }

    @Test
    fun `una venta sin emisor se abre sin emisor`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta

        vm.abrir(venta.id)
        assertTrue(vm.estado.value.cargada)
        assertNull(vm.estado.value.emisor)
    }
}
