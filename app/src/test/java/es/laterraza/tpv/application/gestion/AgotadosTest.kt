package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AgotadosTest {

    private val e = Escenario()
    private val plato = Ejemplos.SECRETO

    @Test
    fun `un camarero con permiso lo marca hasta las 6 y queda auditado`() = runTest {
        e.marcarAgotado(plato.id, plato.nombre)
        val a = e.agotados.vigente(plato.id, e.reloj.ts)
        assertNotNull(a)
        assertEquals("emp-camarero", a!!.marcadoPor)
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.AGOTADO_MARCADO, ev.tipo)
        assertEquals(plato.id, ev.entidadId)
    }

    @Test
    fun `sin permiso ni sesión no se marca y no se audita`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        esperaError<ErrorCuenta.SinPermiso> { e.marcarAgotado(plato.id, plato.nombre) }
        assertNull(e.agotados.vigente(plato.id, e.reloj.ts))
        assertEquals(0, e.auditoria.eventos.size)
    }

    @Test
    fun `el encargado puede aunque los camareros no puedan`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        e.sesion.abrir()
        e.marcarAgotado(plato.id, plato.nombre)
        assertEquals("emp-encargado", e.agotados.vigente(plato.id, e.reloj.ts)!!.marcadoPor)
    }

    @Test
    fun `marcar dos veces no duplica y quitar lo cierra con hora y autor`() = runTest {
        e.marcarAgotado(plato.id, plato.nombre)
        e.marcarAgotado(plato.id, plato.nombre)
        assertEquals(1, e.agotados.todos.value.size)
        e.reloj.ts += 60_000
        e.quitarAgotado(plato.id, plato.nombre)
        val cerrado = e.agotados.todos.value.single()
        assertEquals(e.reloj.ts, cerrado.quitadoTs)
        assertEquals("emp-camarero", cerrado.quitadoPor)
        assertEquals(listOf(TipoEvento.AGOTADO_MARCADO, TipoEvento.AGOTADO_QUITADO), e.auditoria.eventos.map { it.tipo })
        e.quitarAgotado(plato.id, plato.nombre) // sin agotado vigente no hace nada
        assertEquals(2, e.auditoria.eventos.size)
    }
}
