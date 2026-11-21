package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas de las diferencias de un recuento. */
class RecuentoTest {

    private fun linea(producto: String, contado: Long?, contadoTs: Long? = 100L) =
        LineaRecuento("r1", producto, contado?.let { Milesimas(it) }, if (contado == null) null else contadoTs)

    @Test
    fun `diferencia y valor con signo`() {
        val r = diferencias(
            listOf(linea("p", 28_000)),
            teoricos = mapOf("p" to Milesimas(28_800)),
            costes = mapOf("p" to Cents(300)),
            ultimoMovimientoTs = emptyMap(),
        ).single()
        assertEquals(Milesimas(-800), r.diferencia)
        assertEquals(Cents(-240), r.valor)
        assertEquals(Milesimas(28_000), r.contado)
        assertEquals(Milesimas(28_800), r.teorico)
    }

    @Test
    fun `valor positivo si sobra`() {
        val r = diferencias(
            listOf(linea("p", 1_000)),
            mapOf("p" to Milesimas(0)), mapOf("p" to Cents(300)), emptyMap(),
        ).single()
        assertEquals(Cents(300), r.valor)
    }

    @Test
    fun `contado cero deja la diferencia en menos el teorico`() {
        val r = diferencias(
            listOf(linea("p", 0)), mapOf("p" to Milesimas(5_000)), mapOf("p" to Cents(100)), emptyMap(),
        ).single()
        assertEquals(Milesimas(-5_000), r.diferencia)
    }

    @Test
    fun `una linea sin contar no sale`() {
        val r = diferencias(
            listOf(linea("p", null), linea("q", 1_000)),
            mapOf("p" to Milesimas(5_000), "q" to Milesimas(1_000)), emptyMap(), emptyMap(),
        )
        assertEquals(listOf("q"), r.map { it.productoId })
    }

    @Test
    fun `sin coste el valor es cero`() {
        val r = diferencias(listOf(linea("p", 1_000)), mapOf("p" to Milesimas(0)), emptyMap(), emptyMap()).single()
        assertEquals(Cents.ZERO, r.valor)
    }

    @Test
    fun `cambio durante el recuento solo si el ultimo movimiento es posterior a la cuenta`() {
        fun cambio(ultimo: Map<String, Long>) = diferencias(
            listOf(linea("p", 1_000, contadoTs = 100L)),
            mapOf("p" to Milesimas(1_000)), emptyMap(), ultimo,
        ).single().cambioDuranteRecuento
        assertTrue(cambio(mapOf("p" to 101L)))
        assertFalse(cambio(mapOf("p" to 100L)))
        assertFalse(cambio(mapOf("p" to 99L)))
        assertFalse(cambio(emptyMap()))
    }
}
