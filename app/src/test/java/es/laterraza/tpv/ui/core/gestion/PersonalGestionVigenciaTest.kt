package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** Gestión › Personal: vigencia (Desde y Hasta), alta rápida de temporales y orden de los vencidos. */
class PersonalGestionVigenciaTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario().also { it.sesion.abrir() }
    private val vm by lazy { PersonalGestionViewModel(e.personal) }

    // Ejemplos.T0 es el jueves 9 de octubre de 2025 a las 10:53 en Madrid.
    private val hoy = LocalDate.of(2025, 10, 9)
    private val dia = 86_400_000L

    private fun rellenar(nombre: String = "Temporal") =
        vm.cambiar(vm.estado.value.ficha!!.copy(nombre = nombre, pin = "1234", repetido = "1234"))

    private fun empleado(nombre: String) = vm.estado.value.empleados.single { it.nombre == nombre }

    @Test
    fun `el alta empieza hoy y sin fecha de fin`() = runTest {
        vm.nuevo()
        assertEquals(hoy, vm.estado.value.ficha!!.desde)
        assertNull(vm.estado.value.ficha!!.hasta)
        rellenar("Paco")
        vm.guardar()
        assertEquals(hoy, empleado("Paco").validoDesde)
        assertNull(empleado("Paco").validoHasta)
    }

    @Test
    fun `solo hoy pone Hasta en la jornada en curso`() = runTest {
        vm.nuevo()
        vm.hastaSoloHoy()
        assertEquals(hoy, vm.estado.value.ficha!!.hasta)
        rellenar()
        vm.guardar()
        assertEquals(hoy, empleado("Temporal").validoHasta)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.EMPLEADO_VIGENCIA })
    }

    @Test
    fun `fin de semana pone Hasta en el próximo domingo`() = runTest {
        vm.nuevo()
        vm.hastaFinDeSemana()
        assertEquals(LocalDate.of(2025, 10, 12), vm.estado.value.ficha!!.hasta)
    }

    @Test
    fun `fin de semana en domingo es hoy`() = runTest {
        e.reloj.ts += 3 * dia // domingo 12 a las 10:53
        vm.nuevo()
        vm.hastaFinDeSemana()
        assertEquals(LocalDate.of(2025, 10, 12), vm.estado.value.ficha!!.hasta)
    }

    @Test
    fun `fin de semana cuenta por la jornada en curso y no por el reloj`() = runTest {
        e.reloj.ts += 4 * dia - 7 * 3_600_000L // lunes 13 a las 03:53, aún jornada del domingo 12
        vm.nuevo()
        assertEquals(LocalDate.of(2025, 10, 12), vm.estado.value.ficha!!.desde)
        vm.hastaFinDeSemana()
        assertEquals(LocalDate.of(2025, 10, 12), vm.estado.value.ficha!!.hasta)
    }

    @Test
    fun `indefinido y elegir fecha cambian Hasta`() = runTest {
        vm.nuevo()
        vm.elegirHasta(LocalDate.of(2025, 11, 1))
        assertEquals(LocalDate.of(2025, 11, 1), vm.estado.value.ficha!!.hasta)
        vm.hastaIndefinido()
        assertNull(vm.estado.value.ficha!!.hasta)
    }

    @Test
    fun `con Hasta anterior a Desde no se guarda y se avisa en la ficha`() = runTest {
        vm.nuevo()
        vm.elegirDesde(LocalDate.of(2025, 10, 20))
        vm.elegirHasta(LocalDate.of(2025, 10, 15))
        rellenar()
        vm.guardar()
        assertEquals("«Hasta» no puede ser anterior a «Desde»", vm.estado.value.ficha!!.errores.single().texto)
        assertEquals(listOf("Encargado"), vm.estado.value.empleados.map { it.nombre })
    }

    @Test
    fun `cambiar las fechas de un empleado queda en el Registro con el antes y el después`() = runTest {
        e.personal.alta("Paco", "1234", "1234")
        vm.cambiarFechas(empleado("Paco"))
        assertEquals(hoy, vm.estado.value.ficha!!.desde)
        vm.elegirDesde(LocalDate.of(2025, 10, 10))
        vm.elegirHasta(LocalDate.of(2025, 10, 20))
        vm.guardar()
        assertNull(vm.estado.value.ficha)
        assertEquals("Fechas de Paco cambiadas", vm.mensaje.value)
        assertEquals(LocalDate.of(2025, 10, 10), empleado("Paco").validoDesde)
        assertEquals(LocalDate.of(2025, 10, 20), empleado("Paco").validoHasta)
        val ev = e.auditoria.eventos.last { it.tipo == TipoEvento.EMPLEADO_VIGENCIA }
        assertNotNull(ev.datos["antes"])
        assertNotNull(ev.datos["despues"])
    }

    @Test
    fun `cambiar las fechas con Hasta anterior a Desde no guarda y avisa`() = runTest {
        e.personal.alta("Paco", "1234", "1234")
        vm.cambiarFechas(empleado("Paco"))
        vm.elegirHasta(hoy.minusDays(1))
        vm.guardar()
        assertEquals("hasta", vm.estado.value.ficha!!.errores.single().campo)
        assertNull(empleado("Paco").validoHasta)
    }

    @Test
    fun `el encargado no tiene fechas que cambiar`() = runTest {
        vm.cambiarFechas(empleado("Encargado"))
        assertNull(vm.estado.value.ficha)
    }

    @Test
    fun `los vencidos van al final y se pueden ocultar`() = runTest {
        e.personal.alta("Ana", "1234", "1234", desde = hoy.minusDays(30), hasta = hoy.minusDays(8))
        e.personal.alta("Berta", "1234", "1234", desde = hoy.minusDays(30))
        e.personal.alta("Carla", "1234", "1234", hasta = hoy)
        // Ana venció el 01/10: sale la última aunque por nombre fuera la primera.
        assertEquals(listOf("Berta", "Carla", "Encargado", "Ana"), vm.estado.value.empleados.map { it.nombre })
        vm.ocultarVencidos(true)
        assertTrue(vm.estado.value.ocultarVencidos)
        assertEquals(listOf("Berta", "Carla", "Encargado"), vm.estado.value.empleados.map { it.nombre })
        vm.ocultarVencidos(false)
        assertEquals(4, vm.estado.value.empleados.size)
    }
}
