package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.impresion.BorradorImpresora
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ImpresorasGestionViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()
    private val vm by lazy { ImpresorasGestionViewModel(casosGestion(e)) }

    @Before
    fun dentro() = e.sesion.abrir()

    private fun alta(nombre: String, host: String) {
        vm.nueva()
        vm.cambiar(BorradorImpresora(nombre, host, "9100", 48, tieneCajon = true))
        vm.guardar()
    }

    @Test
    fun `dar de alta cierra la ficha y la enseña como de caja`() = runTest {
        alta("Barra", "192.168.1.50")
        val v = vm.estado.value
        assertTrue(v.cargada)
        assertNull(v.ficha)
        assertEquals(listOf("Barra"), v.impresoras.map { it.nombre })
        assertEquals(v.impresoras.single().id, v.cajaId)
        assertEquals("Impresora añadida", vm.mensaje.value)
    }

    @Test
    fun `un error deja la ficha abierta con el campo marcado`() = runTest {
        alta("Barra", "192.168.1")
        val ficha = vm.estado.value.ficha!!
        assertEquals(listOf("host"), ficha.errores.map { it.campo })
        assertTrue(vm.estado.value.impresoras.isEmpty())
        vm.cerrarFicha()
        assertNull(vm.estado.value.ficha)
    }

    @Test
    fun `editar abre la ficha con sus datos y guarda`() = runTest {
        alta("Barra", "192.168.1.50")
        val i = vm.estado.value.impresoras.single()
        vm.editar(i)
        assertEquals(BorradorImpresora("Barra", "192.168.1.50", "9100", 48, true), vm.estado.value.ficha!!.borrador)
        vm.cambiar(vm.estado.value.ficha!!.borrador.copy(nombre = "Barra 2"))
        vm.guardar()
        assertEquals("Barra 2", vm.estado.value.impresoras.single().nombre)
        assertEquals("Impresora guardada", vm.mensaje.value)
    }

    @Test
    fun `la prueba guarda su resultado y avisa`() = runTest {
        alta("Barra", "192.168.1.50")
        val i = vm.estado.value.impresoras.single()
        vm.probar(i)
        assertEquals(ResultadoEnvio.OK, vm.estado.value.pruebas[i.id]?.envio)
        assertEquals("Prueba enviada a Barra", vm.mensaje.value)
        assertTrue(vm.estado.value.probando.isEmpty())

        e.impresion.estado = EstadoImpresora.SIN_PAPEL
        vm.probar(i)
        assertEquals(ResultadoEnvio.SIN_PAPEL, vm.estado.value.pruebas[i.id]?.envio)
        assertEquals("Barra: Sin papel", vm.mensaje.value)
    }

    @Test
    fun `caja, baja y recuperar avisan, y la regla de caja llega como mensaje`() = runTest {
        alta("Barra", "192.168.1.50")
        alta("Cocina", "192.168.1.51")
        val barra = vm.estado.value.impresoras.first { it.nombre == "Barra" }
        val cocina = vm.estado.value.impresoras.first { it.nombre == "Cocina" }
        vm.darDeBaja(barra)
        assertEquals("Elige antes otra impresora de caja", vm.mensaje.value)
        vm.hacerCaja(cocina)
        assertEquals("Cocina es ahora la impresora de caja", vm.mensaje.value)
        vm.darDeBaja(barra)
        assertEquals("Barra dada de baja", vm.mensaje.value)
        assertEquals(listOf("Cocina", "Barra"), vm.estado.value.impresoras.map { it.nombre })
        vm.recuperar(vm.estado.value.impresoras.first { it.nombre == "Barra" })
        assertEquals("Barra recuperada", vm.mensaje.value)
    }
}
