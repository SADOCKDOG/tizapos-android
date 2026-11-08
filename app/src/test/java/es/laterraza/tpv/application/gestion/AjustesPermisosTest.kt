package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Decision
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AjustesPermisosTest {

    private val e = Escenario()
    private val cambiar = e.cambiarAjustesPermisos
    private val minuto = 60_000L

    private fun cambios() = e.auditoria.eventos.filter { it.tipo == TipoEvento.AJUSTE_CAMBIADO }

    @Test
    fun `sin la sesión del encargado no se cambia nada`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { cambiar.camarerosCobran(false) }
        esperaError<ErrorCuenta.SinPermiso> { cambiar.camarerosAbrenCajon(false) }
        esperaError<ErrorCuenta.SinPermiso> { cambiar.minutosSesionTablet(5) }
        assertNull(e.ajustes.valor(Ajuste.CAMAREROS_COBRAN))
        assertNull(e.ajustes.valor(Ajuste.CAMAREROS_ABREN_CAJON))
        assertNull(e.ajustes.valor(Ajuste.MINUTOS_SESION_TABLET))
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `los camareros pueden cobrar se apaga, se registra y se aplica`() = runTest {
        e.sesion.abrir()
        cambiar.camarerosCobran(false)
        assertEquals("0", e.ajustes.valor(Ajuste.CAMAREROS_COBRAN))
        val ev = cambios().single()
        assertEquals(TipoEntidad.AJUSTE, ev.tipoEntidad)
        assertEquals(Ajuste.CAMAREROS_COBRAN, ev.entidadId)
        assertEquals("1", ev.datos["antes"])
        assertEquals("0", ev.datos["despues"])
        assertEquals(Ejemplos.ACTOR.empleadoId, ev.empleadoId)
        assertEquals(Decision.CON_PIN, e.exigirPermiso.decision(Ejemplos.CAMARERO_TABLET, Permiso.COBRAR))
        // El otro interruptor no se toca.
        assertNull(e.ajustes.valor(Ajuste.CAMAREROS_ABREN_CAJON))
        cambiar.camarerosCobran(true)
        assertEquals("1", e.ajustes.valor(Ajuste.CAMAREROS_COBRAN))
        assertEquals(2, cambios().size)
    }

    @Test
    fun `los camareros pueden abrir el cajón se apaga, se registra y se aplica`() = runTest {
        e.sesion.abrir()
        cambiar.camarerosAbrenCajon(false)
        assertEquals("0", e.ajustes.valor(Ajuste.CAMAREROS_ABREN_CAJON))
        val ev = cambios().single()
        assertEquals(Ajuste.CAMAREROS_ABREN_CAJON, ev.entidadId)
        assertEquals("1", ev.datos["antes"])
        assertEquals("0", ev.datos["despues"])
        assertEquals(Decision.CON_PIN, e.exigirPermiso.decision(Ejemplos.CAMARERO_TABLET, Permiso.CAJON_SIN_COBRO))
        assertNull(e.ajustes.valor(Ajuste.CAMAREROS_COBRAN))
    }

    @Test
    fun `dejar un interruptor como estaba no apunta nada`() = runTest {
        e.sesion.abrir()
        // Sin valor guardado es «sí».
        cambiar.camarerosCobran(true)
        cambiar.camarerosAbrenCajon(true)
        cambiar.minutosSesionTablet(10)
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `los minutos de la tablet se guardan, se registran y valen ya para la sesión`() = runTest {
        e.sesion.abrir()
        cambiar.minutosSesionTablet(2)
        assertEquals("2", e.ajustes.valor(Ajuste.MINUTOS_SESION_TABLET))
        val ev = cambios().single()
        assertEquals(Ajuste.MINUTOS_SESION_TABLET, ev.entidadId)
        assertEquals("10", ev.datos["antes"])
        assertEquals("2", ev.datos["despues"])
        // Un camarero que entra ahora caduca a los 2 minutos.
        val id = e.personal.alta("Paco", "1234", "1234")
        e.sesionTablet.entrar(id, "1234")
        e.reloj.ts += 2 * minuto
        esperaError<ErrorCuenta.SinPermiso> { e.sesionTablet.actor() }
    }

    @Test
    fun `los minutos de la tablet solo admiten los de la lista`() = runTest {
        e.sesion.abrir()
        esperaError<ErrorCuenta.DatosNoValidos> { cambiar.minutosSesionTablet(7) }
        assertNull(e.ajustes.valor(Ajuste.MINUTOS_SESION_TABLET))
        assertTrue(e.auditoria.eventos.isEmpty())
    }
}
