package es.laterraza.tpv.ui.core.cuenta

import org.junit.Assert.assertEquals
import org.junit.Test

class AccionCantidadTest {

    @Test
    fun `sin nada pendiente se añade`() {
        assertEquals(AccionCantidad.ANADIR, accionCantidad(pendiente = null, elegida = 1))
        assertEquals(AccionCantidad.ANADIR, accionCantidad(pendiente = null, elegida = 5))
        assertEquals(1, cantidadMinima(null))
    }

    @Test
    fun `con algo pendiente la misma cantidad no cambia nada`() {
        assertEquals(AccionCantidad.SIN_CAMBIOS, accionCantidad(pendiente = 5, elegida = 5))
    }

    @Test
    fun `con algo pendiente otra cantidad modifica y 0 lo quita`() {
        assertEquals(AccionCantidad.MODIFICAR, accionCantidad(pendiente = 5, elegida = 3))
        assertEquals(AccionCantidad.MODIFICAR, accionCantidad(pendiente = 5, elegida = 7))
        assertEquals(AccionCantidad.QUITAR, accionCantidad(pendiente = 5, elegida = 0))
        assertEquals(0, cantidadMinima(5))
    }
}
