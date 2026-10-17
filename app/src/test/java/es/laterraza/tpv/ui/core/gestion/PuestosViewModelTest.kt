package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.BorradorImpresora
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * El diálogo Puestos con un dispatcher que no corre solo: lo que lanza el ViewModel
 * espera a `advanceUntilIdle`, como un dedo rápido que elige antes de que llegue el estado nuevo.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PuestosViewModelTest {

    @get:Rule val main = ReglaMain(StandardTestDispatcher())
    private val e = Escenario()

    @Before
    fun dentro() = e.sesion.abrir()

    private fun cocina(vm: SalaGestionViewModel) = vm.estado.value.puestos.single { it.id == Ejemplos.COCINA.id }

    @Test
    fun `dos elecciones seguidas no se deshacen`() = runTest {
        val casos = casosGestion(e)
        val vm = SalaGestionViewModel(casos)
        val idBarra = casos.guardarImpresora(null, BorradorImpresora("Barra", "192.168.1.50", "9100", 48, tieneCajon = true))
        val idCocina = casos.guardarImpresora(null, BorradorImpresora("Cocina", "192.168.1.51", "9100", 40))
        vm.abrirPuestos()
        advanceUntilIdle()
        vm.elegirPrincipal(Ejemplos.COCINA.id, idCocina)
        vm.elegirRespaldo(Ejemplos.COCINA.id, idBarra)
        advanceUntilIdle()
        assertEquals(idCocina, cocina(vm).impresoraId)
        assertEquals(idBarra, cocina(vm).respaldoId)
        vm.elegirPrincipal(Ejemplos.COCINA.id, null)
        advanceUntilIdle()
        assertNull(cocina(vm).impresoraId)
        assertEquals(idBarra, cocina(vm).respaldoId)
    }

    @Test
    fun `el error sale dentro del diálogo y se va al acertar`() = runTest {
        val casos = casosGestion(e)
        val vm = SalaGestionViewModel(casos)
        val idBarra = casos.guardarImpresora(null, BorradorImpresora("Barra", "192.168.1.50", "9100", 48, tieneCajon = true))
        val idCocina = casos.guardarImpresora(null, BorradorImpresora("Cocina", "192.168.1.51", "9100", 40))
        vm.abrirPuestos()
        advanceUntilIdle()
        vm.elegirPrincipal(Ejemplos.COCINA.id, idCocina)
        advanceUntilIdle()
        vm.descartarMensaje()
        vm.elegirRespaldo(Ejemplos.COCINA.id, idCocina)
        advanceUntilIdle()
        assertEquals("La principal y el respaldo no pueden ser la misma impresora", vm.estado.value.errorPuestos)
        assertNull("no va al snackbar, que queda detrás del diálogo", vm.mensaje.value)
        assertNull(cocina(vm).respaldoId)
        vm.elegirRespaldo(Ejemplos.COCINA.id, idBarra)
        advanceUntilIdle()
        assertNull(vm.estado.value.errorPuestos)
        assertEquals(idBarra, cocina(vm).respaldoId)
        vm.elegirRespaldo(Ejemplos.COCINA.id, idCocina)
        advanceUntilIdle()
        vm.cerrarPuestos()
        vm.abrirPuestos()
        advanceUntilIdle()
        assertNull("al volver a abrir, el error viejo no está", vm.estado.value.errorPuestos)
    }
}
