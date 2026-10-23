package es.laterraza.tpv.data.personal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodificadorPinPbkdf2Test {

    private val c = CodificadorPinPbkdf2(iteraciones = 1_000)

    @Test
    fun `comprueba el PIN bueno y rechaza el malo`() {
        val guardado = c.codificar("1234")
        assertTrue(c.comprueba("1234", guardado))
        assertFalse(c.comprueba("1235", guardado))
        assertFalse(guardado.contains("1234"))
    }

    @Test
    fun `cada vez lleva otra sal`() {
        assertNotEquals(c.codificar("1234"), c.codificar("1234"))
    }

    @Test
    fun `lo guardado roto cuenta como incorrecto`() {
        assertFalse(c.comprueba("1234", "basura"))
        assertFalse(c.comprueba("1234", "pbkdf2\$x\$y\$z"))
    }
}
