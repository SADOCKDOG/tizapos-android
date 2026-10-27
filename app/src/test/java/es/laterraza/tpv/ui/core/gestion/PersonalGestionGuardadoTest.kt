package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PersonalGestionGuardadoTest {

    @get:Rule
    val main = ReglaMain(StandardTestDispatcher())

    private val e = Escenario().also { it.sesion.abrir() }
    private val vm by lazy { PersonalGestionViewModel(e.personal) }

    @Test
    fun `un segundo guardar mientras se guarda se ignora`() = runTest {
        vm.nuevo()
        advanceUntilIdle()
        vm.cambiar(vm.estado.value.ficha!!.copy(nombre = "Paco", pin = "1234", repetido = "1234"))
        vm.guardar()
        vm.guardar()
        advanceUntilIdle()
        assertEquals(listOf("Encargado", "Paco"), vm.estado.value.empleados.map { it.nombre })
        assertEquals("Empleado añadido", vm.mensaje.value)
    }
}
