package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TODO_EL_DIA
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CalendarioViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()
    private val vm by lazy { CalendarioViewModel(casosGestion(e)) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `un interruptor por plato y uno por familia`() = runTest {
        vm.elegir(TODO_EL_DIA.id)
        vm.cambiarNoDisponible(Ejemplos.SECRETO.id, true)
        assertEquals(setOf(Ejemplos.SECRETO.id), e.calendario.calendario().franja(TODO_EL_DIA.id)!!.noDisponibles)
        vm.cambiarFamilia(Ejemplos.SECRETO.familiaId, false)
        assertTrue(e.calendario.calendario().franja(TODO_EL_DIA.id)!!.noDisponibles.isEmpty())
    }

    @Test
    fun `copiar de otra franja`() = runTest {
        vm.elegir(TODO_EL_DIA.id)
        vm.cambiarNoDisponible(Ejemplos.SECRETO.id, true)
        vm.elegir("franja-fuera")
        vm.copiarDe(TODO_EL_DIA.id)
        assertEquals(setOf(Ejemplos.SECRETO.id), e.calendario.calendario().franja("franja-fuera")!!.noDisponibles)
    }

    @Test
    fun `una franja que choca enseña el aviso y no cierra la ficha`() = runTest {
        vm.nueva()
        vm.cambiarFicha(vm.estado.value.ficha!!.copy(nombre = "Desayunos", inicioMin = 8 * 60, finMin = 11 * 60))
        vm.guardarFicha()
        assertTrue(vm.mensaje.value!!.startsWith("Desayunos choca con Todo el día"))
        assertTrue(vm.estado.value.ficha != null)
    }

    @Test
    fun `una familia solo afecta a sus platos activos`() = runTest {
        e.gestionCarta.activarPlato(Ejemplos.SECRETO.id, false)
        vm.elegir(TODO_EL_DIA.id)
        vm.cambiarFamilia(Ejemplos.SECRETO.familiaId, true)
        assertTrue(e.calendario.calendario().franja(TODO_EL_DIA.id)!!.noDisponibles.none { it == Ejemplos.SECRETO.id })
    }

    @Test
    fun `la ficha de franja pide descartar solo si hay cambios`() = runTest {
        vm.nueva()
        vm.pedirCerrarFicha()
        assertNull(vm.estado.value.ficha)
        vm.nueva()
        vm.cambiarFicha(vm.estado.value.ficha!!.copy(nombre = "Tardes"))
        vm.pedirCerrarFicha()
        assertTrue(vm.estado.value.descartar)
        vm.descartarFicha()
        assertNull(vm.estado.value.ficha)
    }
}
