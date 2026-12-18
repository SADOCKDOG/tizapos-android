package es.laterraza.tpv.ui.core.cuenta

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    private fun vm(clientes: CuentasClienteRepository) = CobroACuentaViewModel(ConsultarClientes(clientes), e.cobrarACuenta, e.altaClienteAlFiar)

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

    @Test
    fun `crear un cliente al fiar lo deja elegido, con el nombre de la barra ya escrito`() {
        val vm = vm(e.clientes)
        vm.preparar("Luis")
        assertEquals("Luis", vm.nombreNuevo.value)
        vm.crearCliente("Luis", pin = null)
        val luis = runBlocking { e.clientes.todos() }.single()
        assertEquals("Luis", luis.nombre)
        assertEquals(luis.id, vm.clienteElegido.value)
        assertNull(vm.errorAlta.value)
        // Una mesa no trae nombre.
        vm.preparar(null)
        assertEquals("", vm.nombreNuevo.value)
    }

    @Test
    fun `un camarero que crea un cliente al fiar ve el campo del PIN, y uno repetido se dice en el diálogo`() {
        val quien = es.laterraza.tpv.application.QuienCambiable(es.laterraza.tpv.domain.Ejemplos.CAMARERO_TABLET)
        val c = Escenario(quien = quien).also { it.almacenPin.pin = "1234" }
        val vm = CobroACuentaViewModel(ConsultarClientes(c.clientes), c.cobrarACuenta, c.altaClienteAlFiar)
        vm.preparar("Luis")
        vm.crearCliente("Luis", pin = null)
        assertTrue(vm.pidePinAlta.value)
        assertNull(vm.clienteElegido.value)
        vm.crearCliente("Luis", pin = "9999")
        assertTrue(vm.errorPinAlta.value != null)
        vm.crearCliente("Luis", pin = "1234")
        assertEquals(runBlocking { c.clientes.todos() }.single().id, vm.clienteElegido.value)
        assertFalse(vm.pidePinAlta.value)
        vm.crearCliente("luis", pin = "1234")
        assertTrue(vm.errorAlta.value!!.contains("Ya existe"))
    }
}
