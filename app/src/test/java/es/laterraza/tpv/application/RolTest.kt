package es.laterraza.tpv.application

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RolTest {

    @Test
    fun `una instalación con base es el Core sin preguntar`() {
        assertEquals(Rol.CORE, rolInicial(null, hayBase = true))
    }

    @Test
    fun `una instalación nueva pregunta`() {
        assertNull(rolInicial(null, hayBase = false))
    }

    @Test
    fun `lo elegido manda`() {
        assertEquals(Rol.COMANDERA, rolInicial(Rol.COMANDERA, hayBase = false))
        assertEquals(Rol.CORE, rolInicial(Rol.CORE, hayBase = false))
    }

    @Test
    fun `solo el Core arranca servidor, cola de impresión y base`() {
        assertTrue(arrancaElCore(Rol.CORE))
        assertFalse(arrancaElCore(Rol.COMANDERA))
        assertFalse(arrancaElCore(null))
    }
}
