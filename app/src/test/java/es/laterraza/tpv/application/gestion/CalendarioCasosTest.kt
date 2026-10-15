package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos.CANA
import es.laterraza.tpv.domain.Ejemplos.ENSALADA
import es.laterraza.tpv.domain.Ejemplos.SECRETO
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
    private val noDisponibles = CambiarNoDisponibles(e.tx, e.calendario, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val permiso = CambiarPermisoAgotado(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)
    private val cierre = CambiarCierreGestion(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)
    private val finde = Franja("f-fs", "Cenas fin de semana", setOf(FRIDAY, SATURDAY), 20 * 60 + 30, 0, conCocina = true, orden = 1)

    @Before
    fun partida() {
        e.calendario.flujo.value = Calendario(listOf(finde, Franja.FUERA_DE_SERVICIO))
    }

    @Test
    fun `sin sesión no se cambia el calendario`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { guardar(finde.copy(nombre = "x")) }
        esperaError<ErrorCuenta.SinPermiso> { permiso(false) }
        esperaError<ErrorCuenta.SinPermiso> { cierre(10) }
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
    fun `los no disponibles se cambian por diferencias con el antes y el después`() = runTest {
        e.sesion.abrir()
        noDisponibles(finde.id, setOf(CANA.id, ENSALADA.id), emptySet())
        noDisponibles(finde.id, setOf(SECRETO.id), setOf(CANA.id))
        assertEquals(setOf(ENSALADA.id, SECRETO.id), e.calendario.calendario().franja(finde.id)!!.noDisponibles)
        val ultimo = e.auditoria.eventos.last()
        assertEquals(TipoEvento.NO_DISPONIBLES_CAMBIADOS, ultimo.tipo)
        assertEquals("${CANA.id},${ENSALADA.id}", ultimo.datos["antes"])
        assertEquals("${ENSALADA.id},${SECRETO.id}", ultimo.datos["despues"])
    }

    @Test
    fun `dos cambios seguidos sobre platos distintos conservan los dos`() = runTest {
        e.sesion.abrir()
        noDisponibles(finde.id, setOf(CANA.id), emptySet())
        noDisponibles(finde.id, setOf(SECRETO.id), emptySet())
        assertEquals(setOf(CANA.id, SECRETO.id), e.calendario.calendario().franja(finde.id)!!.noDisponibles)
    }

    @Test
    fun `un plato que no existe o está de baja no se añade ni se audita`() = runTest {
        e.sesion.abrir()
        esperaError<ErrorCuenta.DatosNoValidos> { noDisponibles(finde.id, setOf("no-existe"), emptySet()) }
        e.gestionCarta.activarPlato(CANA.id, false)
        esperaError<ErrorCuenta.DatosNoValidos> { noDisponibles(finde.id, setOf(CANA.id), emptySet()) }
        assertEquals(emptySet<String>(), e.calendario.calendario().franja(finde.id)!!.noDisponibles)
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `una franja con un id que no existe no se guarda`() = runTest {
        e.sesion.abrir()
        esperaError<ErrorCuenta.NoEncontrado> { guardar(finde.copy(id = "fantasma")) }
        assertEquals(2, e.calendario.flujo.value.franjas.size)
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `el permiso de los camareros`() = runTest {
        e.sesion.abrir()
        permiso(false)
        assertEquals("0", e.ajustes.valor(Ajuste.CAMAREROS_MARCAN_AGOTADO))
        assertEquals(TipoEvento.AJUSTE_CAMBIADO, e.auditoria.eventos.single().tipo)
    }

    @Test
    fun `el cierre de Gestión se guarda, se audita y vale ya para la sesión abierta`() = runTest {
        e.sesion.abrir()
        cierre(10)
        assertEquals("10", e.ajustes.valor(Ajuste.CIERRE_GESTION_MIN))
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.AJUSTE_CAMBIADO, ev.tipo)
        assertEquals(Ajuste.CIERRE_GESTION_MIN, ev.entidadId)
        assertEquals(mapOf("antes" to "5", "despues" to "10"), ev.datos)
        assertEquals(10, e.sesion.minutos())
        e.reloj.ts += 9 * 60_000
        assertEquals(true, e.sesion.activa())
    }

    @Test
    fun `un cierre fuera de la lista no se guarda y el mismo valor no se audita`() = runTest {
        e.sesion.abrir()
        esperaError<ErrorCuenta.DatosNoValidos> { cierre(7) }
        cierre(5)
        assertEquals(null, e.ajustes.valor(Ajuste.CIERRE_GESTION_MIN))
        assertEquals(0, e.auditoria.eventos.size)
        cierre(15)
        cierre(15)
        assertEquals(1, e.auditoria.eventos.size)
    }
}
