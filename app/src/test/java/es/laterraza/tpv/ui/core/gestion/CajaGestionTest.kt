package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CajaGestionTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario()
    private val vm by lazy { CajaGestionViewModel(casosGestion(e)) }

    @Before
    fun dentro() = e.sesion.abrir()

    private suspend fun ajustesEnElRegistro() = e.auditoria.recientes(50).filter { it.tipo == TipoEvento.AJUSTE_CAMBIADO }

    @Test
    fun `sin nada guardado la hora es 06 00 y el fondo está vacío`() = runTest {
        assertEquals("", vm.estado.value.fondo)
        assertEquals("06:00", vm.estado.value.inicio)
    }

    @Test
    fun `guardar el fondo lo deja en céntimos y en el Registro con antes y después`() = runTest {
        e.ajustes.guardar(Ajuste.FONDO_FIJO_CENTS, "10000")
        assertEquals("100", vm.estado.value.fondo)
        vm.cambiarFondo("150,50")
        vm.guardarFondo()
        assertEquals("15050", e.ajustes.valor(Ajuste.FONDO_FIJO_CENTS))
        assertEquals("Fondo fijo guardado", vm.mensaje.value)
        val ev = ajustesEnElRegistro().single()
        assertEquals(Ajuste.FONDO_FIJO_CENTS, ev.entidadId)
        assertEquals("10000", ev.datos["antes"])
        assertEquals("15050", ev.datos["despues"])
        assertEquals("150,50", vm.estado.value.fondo)
    }

    @Test
    fun `un fondo que no es un importe da error en el campo y no guarda`() = runTest {
        for (malo in listOf("", "abc", "1,234", "-5", "12e")) {
            vm.cambiarFondo(malo)
            vm.guardarFondo()
            assertEquals("fondo", vm.estado.value.errores.single().campo)
            assertNull(e.ajustes.valor(Ajuste.FONDO_FIJO_CENTS))
        }
        assertTrue(ajustesEnElRegistro().isEmpty())
        vm.cambiarFondo("20")
        assertTrue(vm.estado.value.errores.isEmpty())
    }

    @Test
    fun `guardar la hora la deja en el Registro con antes y después`() = runTest {
        vm.cambiarInicio("05:30")
        vm.guardarInicio()
        assertEquals("05:30", e.ajustes.valor(Ajuste.INICIO_JORNADA))
        assertEquals("Hora de inicio guardada", vm.mensaje.value)
        val ev = ajustesEnElRegistro().single()
        assertEquals(Ajuste.INICIO_JORNADA, ev.entidadId)
        assertEquals("06:00", ev.datos["antes"])
        assertEquals("05:30", ev.datos["despues"])
    }

    @Test
    fun `una hora no válida da error en el campo y no se cambia a 06 00 en silencio`() = runTest {
        for (mala in listOf("", "25:00", "6:00", "0600", "12:60", "mañana", "07:00:30")) {
            vm.cambiarInicio(mala)
            vm.guardarInicio()
            assertEquals("inicio", vm.estado.value.errores.single().campo)
            assertNull(e.ajustes.valor(Ajuste.INICIO_JORNADA))
        }
        assertTrue(ajustesEnElRegistro().isEmpty())
    }

    @Test
    fun `guardar lo que ya estaba guardado lo dice y no deja nada en el Registro`() = runTest {
        vm.cambiarInicio("06:00")
        vm.guardarInicio()
        assertEquals("No hay cambios que guardar", vm.mensaje.value)
        assertTrue(ajustesEnElRegistro().isEmpty())
    }

    @Test
    fun `sin la sesión del encargado avisa de que no hay permiso`() = runTest {
        e.sesion.cerrar()
        vm.cambiarFondo("100")
        vm.guardarFondo()
        assertEquals("No tienes permiso para cambiar el fondo de la caja", vm.mensaje.value)
        assertNull(e.ajustes.valor(Ajuste.FONDO_FIJO_CENTS))
    }
}
