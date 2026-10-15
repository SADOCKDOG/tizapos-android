package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.domain.emisor.SIN_DATOS_FISCALES
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class EmisorGestionViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario()
    private val vm by lazy { EmisorGestionViewModel(casosGestion(e)) }
    private val ana = BorradorEmisor(titular = "Ana Pérez Gómez", nif = "12 345 678-z")

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `sin datos la ficha está vacía y la vista previa avisa`() = runTest {
        assertTrue(vm.estado.value.cargada)
        assertEquals(BorradorEmisor(), vm.estado.value.borrador)
        assertEquals(listOf(SIN_DATOS_FISCALES), vm.estado.value.vistaPrevia.map { it.trim() })
    }

    @Test
    fun `con datos la ficha muestra los vigentes`() = runTest {
        e.emisores.insertar(Ejemplos.EMISOR)
        assertEquals(Ejemplos.EMISOR.borrador(), vm.estado.value.borrador)
    }

    @Test
    fun `la vista previa sigue lo que se escribe`() = runTest {
        vm.cambiar(ana)
        assertEquals(listOf("Ana Pérez Gómez", "NIF: 12345678Z"), vm.estado.value.vistaPrevia.map { it.trim() })
    }

    @Test
    fun `guardar avisa y la ficha enseña el NIF normalizado`() = runTest {
        vm.cambiar(ana)
        vm.guardar()
        assertEquals("Datos del bar guardados", vm.mensaje.value)
        assertEquals(1, e.emisores.flujo.value.size)
        assertEquals("12345678Z", vm.estado.value.borrador.nif)
    }

    @Test
    fun `guardar sin cambios lo dice`() = runTest {
        vm.cambiar(ana)
        vm.guardar()
        vm.descartarMensaje()
        vm.cambiar(ana)
        vm.guardar()
        assertEquals("No hay cambios que guardar", vm.mensaje.value)
        assertEquals(1, e.emisores.flujo.value.size)
        assertEquals("12345678Z", vm.estado.value.borrador.nif)
    }

    @Test
    fun `los errores salen bajo cada campo y no se guarda nada`() = runTest {
        vm.cambiar(BorradorEmisor(nif = "12345678A"))
        vm.guardar()
        assertEquals(listOf("titular", "nif"), vm.estado.value.errores.map { it.campo })
        assertTrue(e.emisores.flujo.value.isEmpty())
    }

    @Test
    fun `sin la sesión del encargado avisa de que no hay permiso`() = runTest {
        e.sesion.cerrar()
        vm.cambiar(ana)
        vm.guardar()
        assertEquals("No tienes permiso para cambiar los datos del bar", vm.mensaje.value)
    }
}
