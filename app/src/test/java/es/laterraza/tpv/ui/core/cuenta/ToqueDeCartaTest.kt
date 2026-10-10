package es.laterraza.tpv.ui.core.cuenta

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToqueDeCartaTest {

    @Test
    fun `el toque que llega justo al abrir la cuenta no añade nada`() {
        assertFalse(toqueDeCartaValido(visibleDesdeMs = 10_000, ahoraMs = 10_000))
        assertFalse(toqueDeCartaValido(visibleDesdeMs = 10_000, ahoraMs = 10_000 + ESPERA_TOQUE_CARTA_MS - 1))
    }

    @Test
    fun `pasada la espera los toques valen`() {
        assertTrue(toqueDeCartaValido(visibleDesdeMs = 10_000, ahoraMs = 10_000 + ESPERA_TOQUE_CARTA_MS))
        assertTrue(toqueDeCartaValido(visibleDesdeMs = 10_000, ahoraMs = 60_000))
    }
}
