package es.laterraza.tpv.domain.lan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodigoEmparejamientoTest {

    @Test
    fun `ocho caracteres del alfabeto de Crockford`() {
        var i = 0
        val c = CodigoEmparejamiento.nuevo { tope -> (i++ * 7) % tope }
        assertEquals(8, c.length)
        assertTrue(c.all { it in CodigoEmparejamiento.ALFABETO })
    }

    @Test
    fun `se muestra en dos grupos de cuatro`() {
        assertEquals("K7M4-Q2XP", CodigoEmparejamiento.mostrar("K7M4Q2XP"))
    }

    @Test
    fun `lo tecleado se normaliza (minúsculas, guion, espacios y letras que se confunden)`() {
        assertEquals("K7M4Q2XP", CodigoEmparejamiento.normalizar(" k7m4-q2xp "))
        assertEquals("0011", CodigoEmparejamiento.normalizar("oOiL"))
    }

    @Test
    fun `la huella corta son los ocho primeros hexadecimales en mayúsculas`() {
        assertEquals("3F9A-21C7-0000-0000", huellaCorta("3f9a21c7" + "0".repeat(56)))
    }
}
