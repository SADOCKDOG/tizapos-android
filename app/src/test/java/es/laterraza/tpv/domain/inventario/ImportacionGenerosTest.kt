package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportacionGenerosTest {

    private fun producto(nombre: String, unidad: UnidadStock = UnidadStock.KG, activo: Boolean = true) =
        ProductoStock("id-$nombre-$activo", nombre, unidad, Cents(0), null, activo, 0L)

    @Test
    fun `separa nuevos de existentes activos y de baja`() {
        val fichero = listOf(
            GeneroFichero("Aceite", UnidadStock.L),
            GeneroFichero("Harina", UnidadStock.KG),
            GeneroFichero("Sal", UnidadStock.KG),
        )
        val existentes = listOf(
            producto("  HARINA ", activo = true),
            producto("sal", activo = false),
        )
        val vista = vistaPreviaGeneros(fichero, existentes)
        assertEquals(listOf(GeneroFichero("Aceite", UnidadStock.L)), vista.nuevos)
        assertEquals(2, vista.yaExisten.size)
        assertEquals("Harina", vista.yaExisten[0].nombre)
        assertFalse(vista.yaExisten[0].deBaja)
        assertEquals("Sal", vista.yaExisten[1].nombre)
        assertTrue(vista.yaExisten[1].deBaja)
    }

    @Test
    fun `otra unidad cuando difiere de la de la tablet`() {
        val vista = vistaPreviaGeneros(
            listOf(GeneroFichero("Leche", UnidadStock.L), GeneroFichero("Sal", UnidadStock.KG)),
            listOf(producto("Leche", UnidadStock.KG), producto("Sal", UnidadStock.KG)),
        )
        val leche = vista.yaExisten[0]
        assertEquals(UnidadStock.KG, leche.unidadTablet)
        assertEquals(UnidadStock.L, leche.unidadFichero)
        assertTrue(leche.otraUnidad)
        assertFalse(vista.yaExisten[1].otraUnidad)
    }

    @Test
    fun `sin acentos no coincide con acentuado`() {
        val vista = vistaPreviaGeneros(
            listOf(GeneroFichero("Azucar", UnidadStock.KG)),
            listOf(producto("Azúcar")),
        )
        assertEquals(1, vista.nuevos.size)
        assertTrue(vista.yaExisten.isEmpty())
    }
}
