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

    @Test
    fun `si guardar el rol falla, se avisa y no se tumba el arranque`() {
        var error: Throwable? = null
        val guardado = guardarRolSiFalta(null, Rol.CORE, { throw IllegalStateException("disco") }, { error = it })
        assertFalse(guardado)
        assertEquals("disco", error?.message)
    }

    @Test
    fun `guarda el rol deducido solo si no había uno guardado`() {
        val vistos = mutableListOf<Rol>()
        assertTrue(guardarRolSiFalta(null, Rol.CORE, { vistos += it }, { }))
        assertFalse(guardarRolSiFalta(Rol.CORE, Rol.CORE, { vistos += it }, { }))
        assertFalse(guardarRolSiFalta(null, null, { vistos += it }, { }))
        assertEquals(listOf(Rol.CORE), vistos)
    }
}
