package es.laterraza.tpv

import android.app.Application
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.seed.Inicializador
import es.laterraza.tpv.data.seed.SemillaDebug
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.sinNombreId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SemillaDebugTest {

    private lateinit var db: PosDatabase
    private lateinit var catalogo: RoomCatalogRepository

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        Inicializador(db, SemillaDebug()).asegurarDatos()
        catalogo = RoomCatalogRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `la sala tiene interior, terraza y barra`() = runBlocking<Unit> {
        val sala = catalogo.observarSala().first()

        assertEquals(listOf("zona-interior", "zona-terraza", "zona-barra"), sala.zonas.map { it.id })
        assertEquals((1..5).map { "I$it" }, sala.mesasDe("zona-interior").map { it.nombre })
        assertEquals((1..8).map { "T$it" }, sala.mesasDe("zona-terraza").map { it.nombre })
        assertEquals(emptyList<Any>(), sala.mesasDe("zona-barra"))
        assertEquals(Ejemplos.I1, catalogo.mesa(Ejemplos.I1.id))
        assertEquals(Ejemplos.BARRA, catalogo.zonaBarra())
    }

    @Test
    fun `los productos de los ejemplos están tal cual`() = runBlocking<Unit> {
        assertEquals(Ejemplos.CANA.sinNombreId(), catalogo.producto(Ejemplos.CANA.id))
        assertEquals(Ejemplos.ENSALADA.sinNombreId(), catalogo.producto(Ejemplos.ENSALADA.id))
        assertEquals(Ejemplos.SECRETO.sinNombreId(), catalogo.producto(Ejemplos.SECRETO.id))
        assertEquals(Ejemplos.COCINA, catalogo.puestos()[Ejemplos.COCINA.id])
        assertEquals(Ejemplos.SEGUNDOS, catalogo.pases()[Ejemplos.SEGUNDOS.id])
    }

    @Test
    fun `cada producto apunta a un pase y a un puesto que existen`() = runBlocking<Unit> {
        val carta = catalogo.observarCarta().first()
        val pases = catalogo.pases()
        val puestos = catalogo.puestos()
        val familias = carta.familias.map { it.id }.toSet()

        assertTrue(carta.productos.size >= 12)
        for (p in carta.productos) {
            assertTrue("${p.nombre}: pase ${p.paseId}", p.paseId in pases)
            assertTrue("${p.nombre}: puesto ${p.puestoId}", p.puestoId in puestos)
            assertTrue("${p.nombre}: familia ${p.familiaId}", p.familiaId in familias)
            assertTrue("${p.nombre}: precio", p.formatos.all { it.precio.value > 0 })
        }
    }

    @Test
    fun `pases, puestos y notas son los de la especificación`() = runBlocking<Unit> {
        val pases = catalogo.pases().values.sortedBy { it.orden }
        assertEquals(listOf("Bebidas", "Primeros", "Segundos", "Postres"), pases.map { it.nombre })
        assertEquals(listOf(true, true, false, false), pases.map { it.marchaAlEnviar })
        assertEquals(setOf("Cocina", "Barra"), catalogo.puestos().values.map { it.nombre }.toSet())

        val notas = catalogo.observarCarta().first().notas.map { it.texto }
        assertEquals(listOf("Poco hecho", "Al punto", "Muy hecho", "Sin sal", "Sin cebolla", "Para compartir"), notas)
    }

    @Test
    fun `la semilla no lleva datos del bar`() = runBlocking<Unit> {
        val textos = catalogo.observarCarta().first().let { c ->
            c.familias.map { it.nombre } + c.productos.map { it.nombre } + c.notas.map { it.texto }
        }
        // Ni NIF, ni teléfono, ni dirección: ningún texto con 9 cifras seguidas ni «calle».
        assertFalse(textos.any { Regex("\\d{9}").containsMatchIn(it) || it.contains("calle", ignoreCase = true) })
    }
}
