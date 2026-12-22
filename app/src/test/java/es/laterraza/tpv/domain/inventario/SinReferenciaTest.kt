package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.Ejemplos
import org.junit.Assert.assertEquals
import org.junit.Test

class SinReferenciaTest {

    private val plato = Ejemplos.SECRETO.formatos[0]
    private val racion = Ejemplos.SECRETO.formatos[1]

    @Test
    fun `un producto con un formato con referencia y otro sin ella sale solo con el que le falta`() {
        assertEquals(
            listOf(SinReferencia(Ejemplos.SECRETO, listOf(racion))),
            productosSinReferencia(listOf(Ejemplos.SECRETO), setOf(plato.id)),
        )
    }

    @Test
    fun `uno completo no sale, y los demás conservan su orden y el de sus formatos`() {
        val alReves = Ejemplos.SECRETO.copy(formatos = listOf(racion, plato))
        assertEquals(
            listOf(SinReferencia(alReves, listOf(racion, plato)), SinReferencia(Ejemplos.CANA, Ejemplos.CANA.formatos)),
            productosSinReferencia(listOf(alReves, Ejemplos.ENSALADA, Ejemplos.CANA), setOf("fmt-ensalada")),
        )
    }
}
