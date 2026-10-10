package es.laterraza.tpv.domain.sala

import org.junit.Assert.assertEquals
import org.junit.Test

class SalaTest {

    private val interior = Zona("interior", "Interior", tieneMesas = true, orden = 1)
    private val barra = Zona("barra", "Barra", tieneMesas = false, orden = 3)
    private val plano = PlanoSala(
        zonas = listOf(interior, barra),
        mesas = listOf(
            Mesa("i2", "interior", "I2", plazas = 4, orden = 2),
            Mesa("t1", "terraza", "T1", plazas = 4, orden = 1),
            Mesa("i1", "interior", "I1", plazas = 2, orden = 1),
        ),
    )

    @Test
    fun `la zona de barra es la que no tiene mesas`() {
        assertEquals(barra, plano.zonaBarra)
    }

    @Test
    fun `las mesas de una zona salen en su orden`() {
        assertEquals(listOf("I1", "I2"), plano.mesasDe("interior").map { it.nombre })
    }
}
