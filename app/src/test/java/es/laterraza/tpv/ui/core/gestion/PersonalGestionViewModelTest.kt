package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class PersonalGestionViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario().also { it.sesion.abrir() }
    private val vm by lazy { PersonalGestionViewModel(e.personal) }

    @Test
    fun `alta desde la ficha`() = runTest {
        vm.nuevo()
        vm.cambiar(vm.estado.value.ficha!!.copy(nombre = "Paco", pin = "1234", repetido = "1234"))
        vm.guardar()
        assertNull(vm.estado.value.ficha)
        assertEquals("Empleado añadido", vm.mensaje.value)
        assertEquals(listOf("Encargado", "Paco"), vm.estado.value.empleados.map { it.nombre })
    }

    @Test
    fun `los errores se quedan en la ficha`() = runTest {
        vm.nuevo()
        vm.cambiar(vm.estado.value.ficha!!.copy(nombre = "", pin = "1234", repetido = "1234"))
        vm.guardar()
        assertEquals("Escribe el nombre", vm.estado.value.ficha!!.errores.single().texto)
    }

    @Test
    fun `cambiar el PIN y dar de baja`() = runTest {
        val id = e.personal.alta("Paco", "1234", "1234")
        val paco = vm.estado.value.empleados.single { it.id == id }
        vm.cambiarPin(paco)
        assertEquals("Paco", vm.estado.value.ficha!!.nombre)
        vm.cambiar(vm.estado.value.ficha!!.copy(pin = "5678", repetido = "5678"))
        vm.guardar()
        assertEquals("PIN de Paco cambiado", vm.mensaje.value)
        assertEquals("cod:5678", e.empleados.hashes[id])
        vm.darDeBaja(paco)
        assertFalse(vm.estado.value.empleados.single { it.id == id }.activo)
    }

    @Test
    fun `cerrar la ficha descarta los PIN escritos`() = runTest {
        vm.nuevo()
        vm.cambiar(vm.estado.value.ficha!!.copy(nombre = "Paco", pin = "1234", repetido = "1234"))
        vm.cerrarFicha()
        assertNull(vm.estado.value.ficha)
        vm.nuevo()
        assertEquals("", vm.estado.value.ficha!!.pin)
    }
}
