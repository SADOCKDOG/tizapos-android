package es.laterraza.tpv.domain.copias

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportarReglasTest {

    @Test
    fun `sin cabecera no es una copia`() {
        assertEquals(ProblemaCabecera.NO_ES_COPIA, comprobarCabecera(null, 17))
    }

    @Test
    fun `formato desconocido no es una copia`() {
        assertEquals(ProblemaCabecera.NO_ES_COPIA, comprobarCabecera(CabeceraCopia(2, 17), 17))
    }

    @Test
    fun `esquema mayor que el de la app es de una version mas nueva`() {
        assertEquals(ProblemaCabecera.MAS_NUEVA, comprobarCabecera(CabeceraCopia(1, 18), 17))
    }

    @Test
    fun `esquema igual o anterior vale`() {
        assertNull(comprobarCabecera(CabeceraCopia(1, 17), 17))
        assertNull(comprobarCabecera(CabeceraCopia(1, 12), 17))
    }

    @Test
    fun `esquema cero no es una copia`() {
        assertEquals(ProblemaCabecera.NO_ES_COPIA, comprobarCabecera(CabeceraCopia(1, 0), 17))
    }

    @Test
    fun `campos menores detecta solo los que bajan`() {
        assertEquals(
            setOf(CampoNumeracion.TICKET),
            camposMenores(Numeracion(100, 10, 3), Numeracion(99, 10, 3)),
        )
    }

    @Test
    fun `campos menores con numeros iguales es vacio`() {
        assertEquals(emptySet<CampoNumeracion>(), camposMenores(Numeracion(100, 10, 3), Numeracion(100, 10, 3)))
    }

    @Test
    fun `campos menores con los tres menores`() {
        assertEquals(
            setOf(CampoNumeracion.TICKET, CampoNumeracion.Z, CampoNumeracion.JUSTIFICANTE),
            camposMenores(Numeracion(100, 10, 3), Numeracion(0, 0, 0)),
        )
    }

    @Test
    fun `numeros perdidos da los rangos de ticket y Z`() {
        assertEquals(
            listOf("T-000101 a T-000180", "Z-0011 a Z-0014"),
            numerosPerdidos(Numeracion(100, 10, 3), Numeracion(180, 14, 3)),
        )
    }

    @Test
    fun `numeros perdidos con un justificante`() {
        assertEquals(
            listOf("P-000004 a P-000004"),
            numerosPerdidos(Numeracion(100, 10, 3), Numeracion(100, 10, 4)),
        )
    }

    @Test
    fun `numeros perdidos con numeros iguales es vacia`() {
        assertEquals(emptyList<String>(), numerosPerdidos(Numeracion(100, 10, 3), Numeracion(100, 10, 3)))
    }

    @Test
    fun `copia sin nada y sin hueco es vacia`() {
        assertEquals(emptyList<String>(), numerosPerdidos(Numeracion(0, 0, 0), Numeracion(0, 0, 0)))
    }

    @Test
    fun `copia sin nada con tickets escritos empieza en el uno`() {
        assertEquals(
            listOf("T-000001 a T-000005"),
            numerosPerdidos(Numeracion(0, 0, 0), Numeracion(5, 0, 0)),
        )
    }
}
