package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.domain.impresion.EstadoImpresora
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaludImpresorasTest {

    private val s = SaludImpresoras()

    @Test
    fun `empieza sin caídas ni estados`() {
        assertEquals(Salud(), s.estado.value)
        assertTrue(s.caidas().isEmpty())
    }

    @Test
    fun `caer y recuperar`() {
        s.caer("imp-cocina")
        s.caer("imp-barra")
        s.caer("imp-cocina")
        assertEquals(setOf("imp-cocina", "imp-barra"), s.caidas())
        s.recuperar("imp-cocina")
        assertEquals(setOf("imp-barra"), s.estado.value.caidas)
        s.recuperar("imp-x")
        assertEquals(setOf("imp-barra"), s.caidas())
    }

    @Test
    fun `anotar guarda el último estado de cada impresora`() {
        s.anotar("imp-caja", EstadoImpresora.LISTA)
        s.anotar("imp-cocina", EstadoImpresora.SIN_PAPEL)
        s.anotar("imp-caja", EstadoImpresora.TAPA_ABIERTA)
        assertEquals(
            mapOf("imp-caja" to EstadoImpresora.TAPA_ABIERTA, "imp-cocina" to EstadoImpresora.SIN_PAPEL),
            s.estado.value.estados,
        )
        assertTrue(s.caidas().isEmpty())
    }
}
