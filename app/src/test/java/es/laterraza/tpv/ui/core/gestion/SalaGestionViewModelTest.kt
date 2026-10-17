package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.impresion.BorradorImpresora
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class SalaGestionViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()
    private val vm by lazy { SalaGestionViewModel(casosGestion(e)) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `empieza con la primera zona y sus mesas`() = runTest {
        val v = vm.estado.value
        assertEquals(Ejemplos.INTERIOR.id, v.zonaId)
        assertEquals(listOf("I1"), v.mesas.map { it.nombre })
        assertEquals(listOf(Ejemplos.INTERIOR), v.zonasConMesas)
    }

    @Test
    fun `crear una zona cierra la ficha y avisa`() = runTest {
        vm.nuevaZona()
        vm.cambiarNombreZona("Terraza")
        vm.guardarZona()
        assertNull(vm.estado.value.fichaZona)
        assertEquals("Zona «Terraza» guardada", vm.mensaje.value)
        assertTrue(vm.estado.value.zonas.any { it.nombre == "Terraza" })
    }

    @Test
    fun `los errores de la mesa salen en la ficha`() = runTest {
        vm.nuevaMesa()
        vm.cambiarMesa(vm.estado.value.fichaMesa!!.borrador.copy(nombre = "I1", plazas = "x"))
        vm.guardarMesa()
        assertEquals(
            listOf(ErrorCampo("nombre", "ya hay una mesa con ese nombre"), ErrorCampo("plazas", "de 1 a 99")),
            vm.estado.value.fichaMesa!!.errores,
        )
    }

    @Test
    fun `la serie crea las mesas y avisa cuántas`() = runTest {
        vm.nuevaSerie()
        vm.cambiarSerie(vm.estado.value.fichaSerie!!.copy(prefijo = "I", desde = "2", hasta = "4"))
        vm.crearSerie()
        assertNull(vm.estado.value.fichaSerie)
        assertEquals("3 mesas creadas: I2 a I4", vm.mensaje.value)
        assertEquals(listOf("I1", "I2", "I3", "I4"), vm.estado.value.mesas.map { it.nombre })
    }

    @Test
    fun `la baja bloqueada avisa antes de preguntar`() = runTest {
        e.abrirMesa(Ejemplos.I1.id, 2)
        vm.pedirBaja(TipoSala.MESA, Ejemplos.I1.id)
        val d = vm.estado.value.dialogo as DialogoSala.NoSePuede
        assertEquals("No se puede dar de baja «I1»", d.titulo)
        assertEquals(listOf("tiene una cuenta abierta"), d.vinculos)
    }

    @Test
    fun `la baja confirmada pasa la mesa a dadas de baja`() = runTest {
        vm.pedirBaja(TipoSala.MESA, Ejemplos.I1.id)
        assertEquals(DialogoSala.ConfirmarBaja(TipoSala.MESA, Ejemplos.I1.id, "I1"), vm.estado.value.dialogo)
        vm.confirmarBaja()
        assertNull(vm.estado.value.dialogo)
        assertEquals("Mesa «I1» dada de baja", vm.mensaje.value)
        assertEquals(listOf("I1"), vm.estado.value.mesasDeBaja.map { it.nombre })
        vm.recuperar(TipoSala.MESA, Ejemplos.I1.id)
        assertEquals("Mesa «I1» recuperada", vm.mensaje.value)
    }

    @Test
    fun `cerrar la ficha con cambios pregunta antes de descartar`() = runTest {
        vm.editarMesa(Ejemplos.I1.id)
        vm.pedirCerrarFicha()
        assertNull("sin cambios se cierra", vm.estado.value.fichaMesa)
        vm.editarMesa(Ejemplos.I1.id)
        vm.cambiarMesa(vm.estado.value.fichaMesa!!.borrador.copy(plazas = "6"))
        vm.pedirCerrarFicha()
        assertEquals(DialogoSala.Descartar("I1"), vm.estado.value.dialogo)
        vm.descartar()
        assertNull(vm.estado.value.fichaMesa)
        assertNull(vm.estado.value.dialogo)
    }

    @Test
    fun `con Barra elegida no hay mesas y una mesa nueva va a una zona con mesas`() = runTest {
        vm.elegirZona(Ejemplos.BARRA.id)
        assertFalse(vm.estado.value.zonaElegida!!.tieneMesas)
        assertTrue(vm.estado.value.mesas.isEmpty())
        vm.nuevaMesa()
        assertEquals(Ejemplos.INTERIOR.id, vm.estado.value.fichaMesa!!.borrador.zonaId)
    }

    @Test
    fun `el diálogo de puestos elige las impresoras y avisa`() = runTest {
        val casos = casosGestion(e)
        val vm = SalaGestionViewModel(casos)
        val idBarra = casos.guardarImpresora(null, BorradorImpresora("Barra", "192.168.1.50", "9100", 48, tieneCajon = true))
        val idCocina = casos.guardarImpresora(null, BorradorImpresora("Cocina", "192.168.1.51", "9100", 40))
        vm.abrirPuestos()
        advanceUntilIdle()
        var v = vm.estado.value
        assertTrue(v.verPuestos)
        assertEquals(setOf("Cocina", "Barra"), v.puestos.map { it.nombre }.toSet())
        assertEquals(setOf(idBarra, idCocina), v.impresoras.map { it.id }.toSet())
        assertEquals(idBarra, v.caja?.id)

        vm.elegirPrincipal(Ejemplos.COCINA.id, idCocina)
        vm.elegirRespaldo(Ejemplos.COCINA.id, idBarra)
        advanceUntilIdle()
        v = vm.estado.value
        assertEquals(idCocina, v.puestos.single { it.id == Ejemplos.COCINA.id }.impresoraId)
        assertEquals(idBarra, v.puestos.single { it.id == Ejemplos.COCINA.id }.respaldoId)
        assertEquals("Puesto «Cocina» guardado", vm.mensaje.value)

        vm.elegirRespaldo(Ejemplos.COCINA.id, idCocina)
        advanceUntilIdle()
        assertEquals("La principal y el respaldo no pueden ser la misma impresora", vm.estado.value.errorPuestos)
        val intacto = vm.estado.value.puestos.single { it.id == Ejemplos.COCINA.id }
        assertEquals(idCocina, intacto.impresoraId)
        assertEquals(idBarra, intacto.respaldoId)

        vm.cerrarPuestos()
        assertFalse(vm.estado.value.verPuestos)
    }
}
