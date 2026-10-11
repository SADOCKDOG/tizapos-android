package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.domain.Ejemplos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SesionEncargadoTest {

    private val reloj = FakeReloj()
    private val sesion = SesionEncargado(reloj, Ejemplos.ACTOR)

    @Test
    fun `sin abrir firma el camarero`() {
        assertFalse(sesion.activa())
        assertEquals("emp-camarero", sesion.actor().empleadoId)
    }

    @Test
    fun `abierta firma el encargado y caduca a los 5 minutos sin tocar`() {
        sesion.abrir()
        assertEquals("emp-encargado", sesion.actor().empleadoId)
        reloj.ts += 4 * 60_000
        sesion.tocar()
        reloj.ts += 4 * 60_000
        assertTrue(sesion.activa())
        reloj.ts += 60_000
        assertFalse(sesion.activa())
        sesion.tocar() // tocar no reabre una sesión caducada
        assertFalse(sesion.activa())
    }

    @Test
    fun `al salir de Gestión se cierra`() {
        sesion.abrir()
        sesion.cerrar()
        assertFalse(sesion.activa())
    }
}
