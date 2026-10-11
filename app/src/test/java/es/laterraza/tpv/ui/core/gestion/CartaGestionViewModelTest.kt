package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CartaGestionViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()
    private val vm by lazy { CartaGestionViewModel(casosGestion(e)) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `editar un precio`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "11") else f }))
        vm.guardar()
        assertNull(vm.estado.value.borrador)
        val guardado = e.gestionCarta.carta().platos.first { it.producto.id == Ejemplos.SECRETO.id }.producto
        assertEquals(Cents(1100), guardado.formatos.first().precio)
    }

    @Test
    fun `los errores salen junto a cada campo y la ficha sigue abierta`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = ""))
        vm.guardar()
        assertEquals(listOf("nombre"), vm.estado.value.errores.map { it.campo })
        assertEquals("", vm.estado.value.borrador!!.nombre)
    }

    @Test
    fun `un formato con el id de otro plato no enseña el UUID, sino un texto genérico`() = runTest {
        val ajeno = e.gestionCarta.carta().platos
            .first { it.producto.id != Ejemplos.SECRETO.id }.producto.formatos.first().id
        vm.editar(Ejemplos.SECRETO.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(id = ajeno) else f }))
        vm.guardar()
        val error = vm.estado.value.errores.single()
        assertEquals("formato.0", error.campo)
        assertEquals(TEXTO_FORMATO_RECHAZADO, error.texto)
        assertFalse(ajeno in error.texto)
        assertTrue(vm.estado.value.borrador != null)
    }

    @Test
    fun `un plato con todos los formatos de baja avisa de que al guardar se activarán`() = runTest {
        val c = e.gestionCarta.carta()
        e.gestionCarta.flujo.value = c.copy(
            platos = c.platos.map { if (it.producto.id == Ejemplos.SECRETO.id) it.copy(formatosDeBaja = true) else it },
        )
        vm.editar(Ejemplos.SECRETO.id)
        assertTrue(vm.estado.value.reactivaFormatos)
        vm.cerrarFicha()
        assertFalse(vm.estado.value.reactivaFormatos)
        vm.editar(Ejemplos.CANA.id)
        assertFalse(vm.estado.value.reactivaFormatos)
    }

    @Test
    fun `editar un plato que ya no está no abre la ficha`() = runTest {
        vm.editar("no-existe")
        assertNull(vm.estado.value.borrador)
    }

    @Test
    fun `el encargado marca y quita un agotado desde Gestión aunque los camareros no puedan`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        val plato = Ejemplos.SECRETO

        vm.marcarAgotado(plato.id, plato.nombre)
        assertTrue(plato.id in vm.estado.value.agotados)
        assertEquals("emp-encargado", e.agotados.vigente(plato.id, e.reloj.ts)!!.marcadoPor)

        vm.quitarAgotado(plato.id, plato.nombre)
        assertTrue(plato.id !in vm.estado.value.agotados)
        assertNull(e.agotados.vigente(plato.id, e.reloj.ts))
    }
}
