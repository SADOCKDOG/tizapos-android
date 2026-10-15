package es.laterraza.tpv.domain.carta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NombreFormatoTest {

    @Test
    fun `normalizar quita mayúsculas, tildes y espacios sobrantes`() {
        assertEquals("media racion", normalizar("  Media   Ración "))
        assertEquals("tapa", normalizar("TAPA"))
    }

    @Test
    fun `normalizar conserva la ñ`() {
        assertEquals("caña", normalizar("Caña"))
        assertNotEquals(normalizar("Caña"), normalizar("Cana"))
    }

    @Test
    fun `el nombre no puede estar en blanco ni pasar de 30 letras`() {
        assertEquals(listOf("falta el nombre"), erroresNombreFormato(" ", emptyList()).map { it.texto })
        assertEquals(listOf("como mucho 30 letras"), erroresNombreFormato("x".repeat(31), emptyList()).map { it.texto })
        assertTrue(erroresNombreFormato("x".repeat(30), emptyList()).isEmpty())
    }

    @Test
    fun `no se repite entre los activos aunque cambien tildes o mayúsculas`() {
        val e = erroresNombreFormato("media racion", listOf("Tapa", "Media Ración"))
        assertEquals(listOf("nombre"), e.map { it.campo })
        assertEquals("ya hay un formato con ese nombre", e.single().texto)
    }

    @Test
    fun `la familia tampoco se repite entre las activas`() {
        assertEquals("ya hay una familia con ese nombre", erroresFamilia(" carnes ", listOf("Carnes")).single().texto)
        assertTrue(erroresFamilia("Pescados", listOf("Carnes")).isEmpty())
        assertEquals("falta el nombre", erroresFamilia("  ").single().texto)
    }
}
