package es.laterraza.tpv.ui.core.cuenta

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.cuenta.ConsultarClientes
import es.laterraza.tpv.application.cuenta.CuentasClienteRepository
import es.laterraza.tpv.application.nuevoCliente
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** La lista de clientes del diálogo «A cuenta»: un fallo al leerla no cierra la app. */
class CobroACuentaViewModelTest {

    @get:Rule val main = ReglaMain()

    private val e = Escenario()

    private fun vm(clientes: CuentasClienteRepository) = CobroACuentaViewModel(ConsultarClientes(clientes), e.cobrarACuenta)

    @Test
    fun `con la lista leída no hay aviso`() {
        runBlocking { e.nuevoCliente("Paco") }
        val vm = vm(e.clientes)
        assertEquals(listOf("Paco"), vm.clientes.value!!.map { it.nombre })
        assertNull(vm.errorClientes.value)
    }

    @Test
    fun `un fallo al leer los clientes deja la lista vacía y el aviso en el diálogo`() {
        val roto = object : CuentasClienteRepository by e.clientes {
            override fun observar(): Flow<List<es.laterraza.tpv.domain.cuenta.CuentaCliente>> = flow { throw IllegalStateException("base rota") }
            override fun observarTodosLosMovimientos(): Flow<List<MovimientoFiado>> = flow { throw IllegalStateException("base rota") }
        }
        val vm = vm(roto)
        assertEquals(emptyList<ClienteParaFiar>(), vm.clientes.value)
        assertEquals(NO_SE_LEEN_LOS_CLIENTES, vm.errorClientes.value)
        // Abrir el diálogo otra vez no borra el aviso: la lista sigue sin leerse.
        vm.preparar()
        assertEquals(NO_SE_LEEN_LOS_CLIENTES, vm.errorClientes.value)
    }

    @Test
    fun `una cuenta de barra con el nombre de un cliente lo trae elegido, y una mesa no`() {
        val pepe = runBlocking { e.nuevoCliente("Ana"); e.nuevoCliente("Pepe") }
        val vm = vm(e.clientes)
        vm.preparar("PEPE")
        assertEquals(pepe.id, vm.clienteElegido.value)
        vm.preparar("Otro")
        assertNull(vm.clienteElegido.value)
        vm.preparar("Pepe")
        vm.preparar(null)
        assertNull(vm.clienteElegido.value)
    }
}
