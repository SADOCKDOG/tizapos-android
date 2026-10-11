package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.SATURDAY
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class CalendarioCasosTest {

    private val e = Escenario()
    private val guardar = GuardarFranja(e.tx, e.calendario, e.sesion, e.auditoria, e.reloj, e.ids)
    private val noDisponibles = CambiarNoDisponibles(e.tx, e.calendario, e.sesion, e.auditoria, e.reloj, e.ids)
    private val permiso = CambiarPermisoAgotado(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)
    private val finde = Franja("f-fs", "Cenas fin de semana", setOf(FRIDAY, SATURDAY), 20 * 60 + 30, 0, conCocina = true, orden = 1)

    @Before
    fun partida() {
        e.calendario.flujo.value = Calendario(listOf(finde, Franja.FUERA_DE_SERVICIO))
    }

    @Test
    fun `sin sesión no se cambia el calendario`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { guardar(finde.copy(nombre = "x")) }
        esperaError<ErrorCuenta.SinPermiso> { permiso(false) }
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `dos franjas que se pisan no se guardan y se dice dónde`() = runTest {
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.FranjasSePisan> {
            guardar(Franja("", "Cenas viernes", setOf(FRIDAY), 20 * 60 + 30, 0, conCocina = true))
        }
        assertEquals(listOf("Cenas viernes choca con Cenas fin de semana el viernes de 20:30 a 0:00"), err.choques)
        assertEquals(2, e.calendario.flujo.value.franjas.size)
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `una franja nueva va al final y se audita`() = runTest {
        e.sesion.abrir()
        val f = guardar(Franja("", "Comidas", Franja.TODOS_LOS_DIAS, 13 * 60, 16 * 60 + 30, conCocina = true))
        assertEquals(2, f.orden)
        assertEquals(TipoEvento.FRANJA_GUARDADA, e.auditoria.eventos.single().tipo)
    }

    @Test
    fun `los no disponibles se fijan de una vez con el antes y el después`() = runTest {
        e.sesion.abrir()
        noDisponibles(finde.id, setOf("a", "b"))
        noDisponibles(finde.id, setOf("b", "c"))
        assertEquals(setOf("b", "c"), e.calendario.calendario().franja(finde.id)!!.noDisponibles)
        val ultimo = e.auditoria.eventos.last()
        assertEquals(TipoEvento.NO_DISPONIBLES_CAMBIADOS, ultimo.tipo)
        assertEquals("a,b", ultimo.datos["antes"])
        assertEquals("b,c", ultimo.datos["despues"])
    }

    @Test
    fun `el permiso de los camareros`() = runTest {
        e.sesion.abrir()
        permiso(false)
        assertEquals("0", e.ajustes.valor(Ajuste.CAMAREROS_MARCAN_AGOTADO))
        assertEquals(TipoEvento.AJUSTE_CAMBIADO, e.auditoria.eventos.single().tipo)
    }
}
