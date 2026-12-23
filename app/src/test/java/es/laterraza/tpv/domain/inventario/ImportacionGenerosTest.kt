package es.laterraza.tpv.domain.inventario

import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
            producto("HARINA", activo = true),
            producto("sal", activo = false),
        )
        val vista = vistaPreviaGeneros(fichero, existentes)
        assertEquals(listOf(GeneroFichero("Aceite", UnidadStock.L)), vista.nuevos)
        assertEquals(2, vista.yaExisten.size)
        assertEquals("HARINA", vista.yaExisten[0].nombre)
        assertFalse(vista.yaExisten[0].deBaja)
        assertEquals("sal", vista.yaExisten[1].nombre)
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

    // --- versión 2: familia, tipo y ubicación ---

    private fun maestro(tipo: TipoMaestroStock, id: String, nombre: String, activo: Boolean = true) =
        MaestroStock(id, tipo, nombre, 1, activo)

    private val familias = listOf(
        maestro(TipoMaestroStock.FAMILIA, "f-cer", "Cervezas"),
        maestro(TipoMaestroStock.FAMILIA, "f-des", "Despensa y salsas"),
        maestro(TipoMaestroStock.FAMILIA, "f-baja", "Vinos", activo = false),
    )
    private val ubicaciones = listOf(
        maestro(TipoMaestroStock.UBICACION, "u-alm", "Almacén"),
        maestro(TipoMaestroStock.UBICACION, "u-bar", "Barra"),
    )

    private fun conClasificacion(
        nombre: String,
        unidad: UnidadStock = UnidadStock.KG,
        familiaId: String? = null,
        tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA,
        ubicacionId: String? = null,
        activo: Boolean = true,
    ) = ProductoStock("id-$nombre", nombre, unidad, Cents(250), null, activo, 0L, familiaId, tipo, null, ubicacionId)

    private fun v2(g: GeneroFichero, vararg existentes: ProductoStock) =
        vistaPreviaGeneros(listOf(g), existentes.toList(), familias, ubicaciones)

    @Test
    fun `un género nuevo de la versión 2 entra con su familia sin distinguir mayúsculas ni acentos`() {
        val g = GeneroFichero("Aceite", UnidadStock.L, "DESPENSA y salsas", TipoArticulo.MATERIA_PRIMA, "almacen")
        val vista = v2(g)
        assertEquals(listOf(g), vista.nuevos)
        assertTrue(vista.familiasDesconocidas.isEmpty())
        assertTrue(vista.ubicacionesDesconocidas.isEmpty())
    }

    @Test
    fun `una familia que no existe sale en familiasDesconocidas una sola vez`() {
        val vista = vistaPreviaGeneros(
            listOf(
                GeneroFichero("A", UnidadStock.UD, "Barra", TipoArticulo.MERCANCIA),
                GeneroFichero("B", UnidadStock.UD, "barra", TipoArticulo.MERCANCIA),
                GeneroFichero("C", UnidadStock.UD, "Postres", TipoArticulo.MERCANCIA),
            ),
            emptyList(), familias, ubicaciones,
        )
        assertEquals(listOf("Barra", "Postres"), vista.familiasDesconocidas)
    }

    @Test
    fun `una familia de baja cuenta como desconocida`() {
        val vista = v2(GeneroFichero("Tinto", UnidadStock.L, "Vinos", TipoArticulo.MERCANCIA))
        assertEquals(listOf("Vinos"), vista.familiasDesconocidas)
    }

    @Test
    fun `una ubicación que no existe sale en ubicacionesDesconocidas`() {
        val vista = v2(GeneroFichero("Aceite", UnidadStock.L, "Cervezas", TipoArticulo.MATERIA_PRIMA, "Sótano"))
        assertEquals(listOf("Sótano"), vista.ubicacionesDesconocidas)
        assertTrue(vista.familiasDesconocidas.isEmpty())
    }

    @Test
    fun `un existente con la misma unidad se reclasifica cuando cambia la familia o el tipo`() {
        val g = GeneroFichero("Harina", UnidadStock.KG, "Despensa y salsas", TipoArticulo.MERCANCIA)
        val vista = v2(g, conClasificacion("Harina", familiaId = "f-cer"))
        assertTrue(vista.yaExisten.isEmpty())
        val e = vista.aReclasificar.single()
        assertEquals(Cambio("Cervezas", "Despensa y salsas"), e.familia)
        assertEquals(Cambio(TipoArticulo.MATERIA_PRIMA, TipoArticulo.MERCANCIA), e.tipo)
        assertNull(e.ubicacion)
        assertEquals(g, e.fichero)
    }

    @Test
    fun `el nombre que se enseña es el de la tablet y el producto a reclasificar sigue saliendo del fichero`() {
        val g = GeneroFichero("harina de trigo", UnidadStock.KG, "Despensa y salsas", TipoArticulo.MERCANCIA)
        val e = v2(g, conClasificacion("Harina De Trigo", familiaId = "f-cer")).aReclasificar.single()
        assertEquals("Harina De Trigo", e.nombre)
        assertEquals("harina de trigo", e.fichero!!.nombre)
        assertEquals(g, e.fichero)
    }

    @Test
    fun `un producto sin familia se reclasifica de sin familia a la del fichero`() {
        val vista = v2(GeneroFichero("Harina", UnidadStock.KG, "Cervezas", TipoArticulo.MATERIA_PRIMA), conClasificacion("Harina"))
        assertEquals(Cambio(null, "Cervezas"), vista.aReclasificar.single().familia)
        assertNull(vista.aReclasificar.single().tipo)
    }

    @Test
    fun `la ubicación del fichero solo cuenta si el producto no tiene ubicación`() {
        val g = GeneroFichero("Harina", UnidadStock.KG, "Cervezas", TipoArticulo.MATERIA_PRIMA, "Barra")
        val sin = v2(g, conClasificacion("Harina", familiaId = "f-cer"))
        assertEquals(Cambio(null, "Barra"), sin.aReclasificar.single().ubicacion)
        val con = v2(g, conClasificacion("Harina", familiaId = "f-cer", ubicacionId = "u-alm"))
        assertTrue(con.aReclasificar.isEmpty())
        assertEquals(1, con.yaExisten.size)
    }

    @Test
    fun `repetir con la misma clasificación no reclasifica nada`() {
        val g = GeneroFichero("Harina", UnidadStock.KG, "Cervezas", TipoArticulo.MERCANCIA, "Barra")
        val vista = v2(g, conClasificacion("Harina", familiaId = "f-cer", tipo = TipoArticulo.MERCANCIA, ubicacionId = "u-bar"))
        assertTrue(vista.aReclasificar.isEmpty())
        assertEquals(listOf("Harina"), vista.yaExisten.map { it.nombre })
    }

    @Test
    fun `otra unidad sale marcada y no se reclasifica`() {
        val g = GeneroFichero("Leche", UnidadStock.L, "Cervezas", TipoArticulo.MERCANCIA)
        val vista = v2(g, conClasificacion("Leche", unidad = UnidadStock.KG))
        assertTrue(vista.aReclasificar.isEmpty())
        assertTrue(vista.yaExisten.single().otraUnidad)
    }

    @Test
    fun `un existente de baja no se reclasifica y sigue saliendo de baja`() {
        val g = GeneroFichero("Sal", UnidadStock.KG, "Cervezas", TipoArticulo.MERCANCIA)
        val vista = v2(g, conClasificacion("Sal", activo = false))
        assertTrue(vista.aReclasificar.isEmpty())
        assertTrue(vista.yaExisten.single().deBaja)
    }

    @Test
    fun `una familia desconocida no impide ver las reclasificaciones pero se informa`() {
        val vista = v2(GeneroFichero("Harina", UnidadStock.KG, "Postres", TipoArticulo.MATERIA_PRIMA), conClasificacion("Harina"))
        assertEquals(listOf("Postres"), vista.familiasDesconocidas)
        assertTrue(vista.aReclasificar.isEmpty())
    }
}
