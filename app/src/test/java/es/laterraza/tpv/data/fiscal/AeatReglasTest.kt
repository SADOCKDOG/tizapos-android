package es.laterraza.tpv.data.fiscal

import es.laterraza.tpv.data.fiscal.aeat.ReglasAeat
import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AeatReglasTest {
    @Test
    fun `regla 1150 admite hasta 3010 euros incluida la tolerancia de diez`() {
        assertTrue(ReglasAeat.cumple1150("F2", Cents.of(3000), null, false))
        assertTrue(ReglasAeat.cumple1150("F2", Cents.of(3010), null, false))
        assertFalse(ReglasAeat.cumple1150("F2", Cents.of(3010, 1), null, false))
    }

    @Test
    fun `cada excepcion de 15 8 excluye independientemente la validacion 1150`() {
        val importe = Cents.of(4000)

        assertTrue(ReglasAeat.cumple1150("F2", importe, "ACUERDO-TEST", false))
        assertTrue(ReglasAeat.cumple1150("F2", importe, null, true))
        assertTrue(ReglasAeat.cumple1150("F2", importe, "  ", false).not())
    }

    @Test
    fun `regla 1150 solo se aplica a F2`() {
        assertTrue(ReglasAeat.cumple1150("F1", Cents.of(4000), null, false))
        assertTrue(ReglasAeat.cumple1150("R5", Cents.of(4000), null, false))
    }
}
