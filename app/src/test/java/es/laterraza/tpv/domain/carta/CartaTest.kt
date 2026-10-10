package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.esperaError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CartaTest {

    private fun formato(id: String, nombre: String, euros: Long, orden: Int = 1) =
        Formato(id, "p", nombre, Cents.of(euros), coste = null, orden = orden)

    private fun producto(id: String, familia: String, nombre: String, orden: Int, vararg formatos: Formato) =
        Producto(
            id = id, familiaId = familia, nombre = nombre, iva = VatRate.REDUCED,
            puestoId = "cocina", paseId = "primeros", formatos = formatos.toList(), orden = orden,
        )

    @Test
    fun `un producto sin formatos no se puede crear`() {
        esperaError<IllegalArgumentException> { producto("p", "f", "Nada", 1) }
    }

    @Test
    fun `con un solo formato no hay que preguntar`() {
        val unidad = formato("u", "Unidad", 4)
        assertEquals(unidad, producto("p", "f", "Montao", 1, unidad).formatoUnico)
        assertNull(producto("p", "f", "Carne", 1, formato("t", "Tapa", 4), formato("r", "Ración", 16)).formatoUnico)
    }

    @Test
    fun `son los catorce alérgenos del reglamento`() {
        assertEquals(14, Alergeno.TODOS.size)
        assertEquals(14, Alergeno.TODOS.toSet().size)
    }

    @Test
    fun `las notas generales salen en todas las familias`() {
        val carta = Carta(
            familias = emptyList(),
            productos = emptyList(),
            notas = listOf(
                NotaRapida("n1", familiaId = null, texto = "Para compartir", orden = 2),
                NotaRapida("n2", familiaId = "carnes", texto = "Al punto", orden = 1),
                NotaRapida("n3", familiaId = "postres", texto = "Sin nata", orden = 1),
            ),
        )
        assertEquals(listOf("Al punto", "Para compartir"), carta.notasPara("carnes").map { it.texto })
    }

    @Test
    fun `los productos de una familia salen en su orden`() {
        val u = formato("u", "Unidad", 4)
        val carta = Carta(
            familias = listOf(Familia("montaos", "Montaos", 1)),
            productos = listOf(
                producto("b", "montaos", "Pollo", 2, u),
                producto("a", "montaos", "Lomo", 1, u),
                producto("c", "tostas", "Salmón", 1, u),
            ),
            notas = emptyList(),
        )
        assertEquals(listOf("Lomo", "Pollo"), carta.productosDe("montaos").map { it.nombre })
    }
}
