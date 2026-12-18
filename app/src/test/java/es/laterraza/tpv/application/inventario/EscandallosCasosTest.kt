package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Guardar la referencia a inventario es cosa de `GuardarPlato`: sus reglas están en `EdicionCartaCasosTest`. */
class EscandallosCasosTest {

    private val e = Escenario()
    private val consultar = ConsultarEscandallos(e.escandallos)

    @Test
    fun `consultar da el escandallo de un formato y observa todos`() = runTest {
        val lineas = listOf(LineaEscandallo("stk-barril", Milesimas(200)))
        e.escandallos.guardar("fmt-cana", lineas)
        assertEquals(lineas, consultar.de("fmt-cana"))
        assertEquals(emptyList<LineaEscandallo>(), consultar.de("fmt-otro"))
        assertEquals(mapOf("fmt-cana" to lineas), consultar.observar().first())
    }
}
