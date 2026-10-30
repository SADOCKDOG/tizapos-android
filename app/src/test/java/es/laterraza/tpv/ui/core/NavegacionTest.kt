package es.laterraza.tpv.ui.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavegacionTest {

    private val nav = Navegacion()

    @Test
    fun `empieza en la sala y desde la sala no hay atrás`() {
        assertEquals(Destino.Sala, nav.actual.value)
        nav.volver()
        assertEquals(Destino.Sala, nav.actual.value)
    }

    @Test
    fun `ir y volver recorren la pila`() {
        nav.ir(Destino.Cuenta("c-1"))
        nav.ir(Destino.Cobro("c-1"))
        assertEquals(Destino.Cobro("c-1"), nav.actual.value)
        nav.volver()
        assertEquals(Destino.Cuenta("c-1"), nav.actual.value)
        nav.aLaSala()
        assertEquals(Destino.Sala, nav.actual.value)
    }

    @Test
    fun `tras cobrar, atrás lleva a la sala y no a la cuenta cerrada`() {
        nav.ir(Destino.Cuenta("c-1"))
        nav.ir(Destino.Cobro("c-1"))
        nav.desdeLaSala(Destino.Ticket("v-1"))
        assertEquals(Destino.Ticket("v-1"), nav.actual.value)
        nav.volver()
        assertEquals(Destino.Sala, nav.actual.value)
    }

    @Test
    fun `un ticket abierto desde la lista vuelve a la lista`() {
        nav.ir(Destino.Tickets)
        nav.ir(Destino.Ticket("v-1", deLaLista = true))
        nav.volver()
        assertEquals(Destino.Tickets, nav.actual.value)
        nav.volver()
        assertEquals(Destino.Sala, nav.actual.value)
    }

    @Test
    fun `sabe si se está dentro de una cuenta`() {
        assertFalse(nav.enCuenta)
        nav.ir(Destino.Cuenta("c-1"))
        assertTrue(nav.enCuenta)
        nav.ir(Destino.Cobro("c-1"))
        assertFalse(nav.enCuenta)
    }
}
