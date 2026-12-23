package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.domain.inventario.MaestroStock
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** El agrupado por familia y el filtro de texto que comparten Gestión › Stock y el selector de referencia. */
class AgruparPorFamiliaTest {

    private fun familia(id: String, nombre: String, orden: Int, activo: Boolean = true) =
        MaestroStock(id, TipoMaestroStock.FAMILIA, nombre, orden, activo)

    private val familias = listOf(
        familia("f-cerv", "Cervezas", 1),
        familia("f-vino", "Vinos", 2),
        familia("f-desp", "Despensa", 3),
    )

    /** (nombre, id de familia) */
    private fun agrupar(items: List<Pair<String, String?>>, f: List<MaestroStock> = familias) =
        agruparPorFamilia(items, { it.second }, f).map { (grupo, lista) -> grupo to lista.map { it.first } }

    @Test
    fun `los grupos siguen el orden de las familias y se omiten las vacías`() {
        val grupos = agrupar(listOf("Rioja" to "f-vino", "Sal" to "f-desp", "Barril" to "f-cerv", "Lata" to "f-cerv"))
        assertEquals(
            listOf("Cervezas" to listOf("Barril", "Lata"), "Vinos" to listOf("Rioja"), "Despensa" to listOf("Sal")),
            grupos,
        )
        assertEquals(listOf("Vinos"), agrupar(listOf("Rioja" to "f-vino")).map { it.first })
    }

    @Test
    fun `sin familia o con una familia desconocida va al final en Sin familia`() {
        val grupos = agrupar(listOf("Suelto" to null, "Rioja" to "f-vino", "Raro" to "f-borrada"))
        assertEquals(listOf("Vinos" to listOf("Rioja"), "Sin familia" to listOf("Suelto", "Raro")), grupos)
    }

    @Test
    fun `un producto de una familia de baja sigue bajo su nombre`() {
        val grupos = agrupar(listOf("Rioja" to "f-vino"), familias + familia("f-vieja", "Antigua", 4, activo = false) + familia("f-v2", "Vinos", 5, false))
        assertEquals(listOf("Vinos" to listOf("Rioja")), grupos)
        val deBaja = agrupar(listOf("Algo" to "f-vieja"), familias + familia("f-vieja", "Antigua", 4, activo = false))
        assertEquals(listOf("Antigua" to listOf("Algo")), deBaja)
    }

    @Test
    fun `sin productos no hay grupos`() {
        assertTrue(agrupar(emptyList()).isEmpty())
    }

    @Test
    fun `el filtro de texto contiene, sin mayúsculas ni tildes`() {
        assertTrue(coincideConTexto("Refresco de cola", "cola"))
        assertTrue(coincideConTexto("Refresco de cola sin azúcar", "cola"))
        assertTrue(coincideConTexto("Refresco de cola sin azúcar", "AZUCAR"))
        assertTrue(coincideConTexto("Cafetería", "cafeteria"))
        assertTrue(coincideConTexto("Harina", "  "))
        assertFalse(coincideConTexto("Harina", "cola"))
    }
}
