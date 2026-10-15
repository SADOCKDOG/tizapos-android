package es.laterraza.tpv.domain.carta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NombresAlergenoTest {
    @Test
    fun `los 14 alérgenos tienen nombre legible y distinto de su código`() {
        assertEquals(14, Alergeno.TODOS.size)
        Alergeno.TODOS.forEach { assertNotEquals(it.codigo, it.nombre) }
        assertEquals(14, Alergeno.TODOS.map { it.nombre }.toSet().size)
        assertEquals("Lácteos", Alergeno.LACTEOS.nombre)
    }

    @Test
    fun `un código desconocido se muestra tal cual`() {
        assertEquals("XYZ", Alergeno("XYZ").nombre)
    }
}
