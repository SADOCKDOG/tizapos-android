package es.laterraza.tpv.domain.inventario

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pruebas de las cantidades en milésimas enteras: lectura y texto. */
class CantidadTest {

    @Test
    fun `leerCantidad acepta coma, punto, ceros y coma inicial en kg y L`() {
        for (u in listOf(UnidadStock.KG, UnidadStock.L)) {
            assertEquals(Milesimas(1500), leerCantidad("1,5", u))
            assertEquals(Milesimas(1500), leerCantidad("1.5", u))
            assertEquals(Milesimas(250), leerCantidad("0,250", u))
            assertEquals(Milesimas(500), leerCantidad(",5", u))
            assertEquals(Milesimas(12000), leerCantidad("12", u))
        }
    }

    @Test
    fun `leerCantidad rechaza lo que no es una cantidad`() {
        for (texto in listOf("1,2345", "", "abc", "-1", "1,5,2")) {
            assertNull("«$texto»", leerCantidad(texto, UnidadStock.KG))
        }
    }

    @Test
    fun `leerCantidad rechaza signo, espacios y desbordamientos`() {
        for (texto in listOf("+1", "-0,5", " ", ",", "1,", "99999999999999999999")) {
            assertNull("«$texto»", leerCantidad(texto, UnidadStock.KG))
        }
    }

    @Test
    fun `leerCantidad admite como mucho 7 cifras enteras`() {
        assertEquals(Milesimas(9_999_999_000), leerCantidad("9999999", UnidadStock.UD))
        assertEquals(Milesimas(9_999_999_999), leerCantidad("9999999,999", UnidadStock.KG))
        assertNull(leerCantidad("10000000", UnidadStock.UD))
        assertNull(leerCantidad("10000000,5", UnidadStock.KG))
    }

    @Test
    fun `en ud solo se admiten enteros`() {
        assertEquals(Milesimas(3000), leerCantidad("3", UnidadStock.UD))
        assertNull(leerCantidad("2,5", UnidadStock.UD))
        assertNull(leerCantidad("2.0", UnidadStock.UD))
    }

    @Test
    fun `textoCantidad no deja ceros de mas y usa coma`() {
        assertEquals("1,25 kg", textoCantidad(Milesimas(1250), UnidadStock.KG))
        assertEquals("3 ud", textoCantidad(Milesimas(3000), UnidadStock.UD))
        assertEquals("0,33 L", textoCantidad(Milesimas(330), UnidadStock.L))
        assertEquals("-0,5 L", textoCantidad(Milesimas(-500), UnidadStock.L))
        assertEquals("0 ud", textoCantidad(Milesimas(0), UnidadStock.UD))
        assertEquals("1000 kg", textoCantidad(Milesimas(1_000_000), UnidadStock.KG))
        assertEquals("0,001 kg", textoCantidad(Milesimas(1), UnidadStock.KG))
    }

    @Test
    fun `Milesimas suma, resta y compara`() {
        assertEquals(Milesimas(1250), Milesimas(1000) + Milesimas(250))
        assertEquals(Milesimas(-250), Milesimas(1000) - Milesimas(1250))
        assertEquals(true, Milesimas(1) > Milesimas(0))
        assertEquals(-1, Milesimas(-5).signo)
        assertEquals(0, Milesimas(0).signo)
        assertEquals(1, Milesimas(7).signo)
    }

    @Test
    fun `textos de las unidades`() {
        assertEquals("ud", UnidadStock.UD.texto)
        assertEquals("kg", UnidadStock.KG.texto)
        assertEquals("L", UnidadStock.L.texto)
        assertEquals(false, UnidadStock.UD.admiteDecimales)
        assertEquals(true, UnidadStock.KG.admiteDecimales)
        assertEquals(true, UnidadStock.L.admiteDecimales)
    }
}
