package es.laterraza.tpv.domain.venta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** El número de operación del recibo de la tarjeta manual: normalizar y elegir el vigente. */
class NumeroOperacionTest {

    @Test
    fun `solo dígitos se queda igual`() = assertEquals("123456", normalizarNumeroOperacion("123456"))

    @Test
    fun `los espacios se quitan`() {
        assertEquals("123456", normalizarNumeroOperacion("12 34 56"))
        assertEquals("7", normalizarNumeroOperacion(" 7 "))
    }

    @Test
    fun `cualquier carácter que no sea dígito lo invalida`() {
        assertNull(normalizarNumeroOperacion("12-34"))
        assertNull(normalizarNumeroOperacion("12a"))
    }

    @Test
    fun `vacío o solo espacios no es un número`() {
        assertNull(normalizarNumeroOperacion(""))
        assertNull(normalizarNumeroOperacion("   "))
    }

    @Test
    fun `admite hasta 20 dígitos`() {
        assertEquals("1".repeat(20), normalizarNumeroOperacion("1".repeat(20)))
        assertNull(normalizarNumeroOperacion("1".repeat(21)))
    }

    private fun ref(id: String, numero: String?, ts: Long) =
        ReferenciaOperacion(id, OrigenCobroTarjeta.SALE, "venta-1", numero, ts, "emp-paco")

    @Test
    fun `sin filas no hay número vigente`() = assertNull(numeroVigente(emptyList()))

    @Test
    fun `una fila sin número deja Sin recibo`() = assertNull(numeroVigente(listOf(ref("a", null, 1))))

    @Test
    fun `una fila sin número y luego otra con número, vale la segunda`() =
        assertEquals("123", numeroVigente(listOf(ref("a", null, 1), ref("b", "123", 2))))

    @Test
    fun `con dos números vale el de mayor ts, esté donde esté en la lista`() {
        assertEquals("222", numeroVigente(listOf(ref("a", "111", 1), ref("b", "222", 2))))
        assertEquals("222", numeroVigente(listOf(ref("b", "222", 2), ref("a", "111", 1))))
    }

    @Test
    fun `una fila posterior sin número no borra el número anterior`() =
        assertEquals("111", numeroVigente(listOf(ref("a", "111", 1), ref("b", null, 2))))
}
