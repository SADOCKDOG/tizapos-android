package es.laterraza.tpv.data.copias

import es.laterraza.tpv.data.copias.CambioDeBase.RENOMBRAR
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** El cambio de ficheros al arrancar, con ficheros de texto en lugar de bases. */
class CambioDeBaseTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var bases: File
    private lateinit var importar: File
    private lateinit var trabajo: File
    private lateinit var anterior: File

    @Before
    fun preparar() {
        bases = tmp.newFolder("databases")
        importar = tmp.newFolder("cache", CambioDeBase.DIRECTORIO)
        trabajo = File(importar, "copia-1").apply { mkdirs() }
        anterior = CambioDeBase.dirAnterior(bases)
        File(bases, "terraza.db").writeText("vieja")
        File(bases, "terraza.db-wal").writeText("wal viejo")
        File(bases, "terraza.db-shm").writeText("shm viejo")
    }

    private fun conMarca() {
        File(trabajo, CambioDeBase.NUEVA).writeText("nueva")
        File(trabajo, CambioDeBase.LISTO).writeText("")
    }

    private fun contenido(nombre: String) = File(bases, nombre).readText()

    private fun assertBaseVieja() {
        assertEquals(setOf("terraza.db", "terraza.db-wal", "terraza.db-shm"), bases.list()!!.toSet())
        assertEquals("vieja", contenido("terraza.db"))
        assertEquals("wal viejo", contenido("terraza.db-wal"))
        assertEquals("shm viejo", contenido("terraza.db-shm"))
    }

    /** Mueve como siempre, salvo los movimientos que [falla] dice, que lanzan. */
    private fun moverQueFalla(falla: (File, File) -> Boolean) = CambioDeBase.Mover { origen, destino ->
        if (falla(origen, destino)) throw IOException("fallo simulado")
        RENOMBRAR.mover(origen, destino)
    }

    @Test
    fun `la base vieja se aparta fuera de la caché`() {
        assertEquals(File(tmp.root, CambioDeBase.ANTERIOR).absoluteFile, anterior)
        assertFalse(anterior.path.startsWith(importar.parentFile!!.path))
    }

    @Test
    fun `sin marca no hace nada`() {
        File(trabajo, CambioDeBase.NUEVA).writeText("nueva")

        assertFalse(CambioDeBase.pendiente(trabajo))
        assertEquals(ResultadoCambio.NADA, CambioDeBase.aplicar(bases, trabajo))

        assertBaseVieja()
        assertTrue(File(trabajo, CambioDeBase.NUEVA).exists())
    }

    @Test
    fun `con marca cambia la base y no deja nada de la vieja`() {
        conMarca()

        assertTrue(CambioDeBase.pendiente(trabajo))
        assertEquals(ResultadoCambio.APLICADO, CambioDeBase.aplicar(bases, trabajo))

        assertEquals("nueva", contenido("terraza.db"))
        assertEquals(listOf("terraza.db"), bases.list()!!.toList())
        assertFalse(trabajo.exists())
        assertFalse(anterior.exists())
    }

    @Test
    fun `si falla al mover la nueva deja la base vieja entera y sin marca`() {
        // nueva.db es un directorio: no se puede poner como base.
        File(trabajo, CambioDeBase.NUEVA).mkdirs()
        File(trabajo, CambioDeBase.LISTO).writeText("")

        assertEquals(ResultadoCambio.FALLIDO, CambioDeBase.aplicar(bases, trabajo))

        assertBaseVieja()
        assertFalse(CambioDeBase.pendiente(trabajo))
        assertFalse(File(trabajo, CambioDeBase.NUEVA).exists())
        assertFalse(anterior.exists())
        assertFalse(CambioDeBase.baseApartada(bases))
    }

    @Test
    fun `sin la nueva no toca la base y quita la marca`() {
        File(trabajo, CambioDeBase.LISTO).writeText("")

        assertEquals(ResultadoCambio.FALLIDO, CambioDeBase.aplicar(bases, trabajo))

        assertBaseVieja()
        assertFalse(CambioDeBase.pendiente(trabajo))
    }

    @Test
    fun `si no se puede deshacer la base queda apartada y el siguiente arranque la devuelve`() {
        conMarca()
        // Falla poner la nueva y también devolver terraza.db.
        val m = moverQueFalla { origen, destino ->
            origen.name == CambioDeBase.NUEVA || (origen.parentFile == anterior && destino.name == "terraza.db")
        }

        assertEquals(ResultadoCambio.FALLIDO, CambioDeBase.alArrancar(bases, importar, m))

        // No hay base en su sitio y sigue apartada, con su marca: no se abre la base.
        assertTrue(CambioDeBase.baseApartada(bases))
        assertEquals("vieja", File(anterior, "terraza.db").readText())
        assertTrue(File(anterior, CambioDeBase.CAMBIANDO).exists())
        assertFalse(importar.exists())

        // El siguiente arranque, con la caché vacía, la devuelve entera.
        assertEquals(ResultadoCambio.NADA, CambioDeBase.alArrancar(bases, importar))

        assertBaseVieja()
        assertFalse(anterior.exists())
        assertFalse(CambioDeBase.baseApartada(bases))
    }

    @Test
    fun `si solo el -wal no vuelve el siguiente arranque lo devuelve junto a su base`() {
        conMarca()
        val m = moverQueFalla { origen, destino ->
            origen.name == CambioDeBase.NUEVA || (origen.parentFile == anterior && destino.name == "terraza.db-wal")
        }

        assertEquals(ResultadoCambio.FALLIDO, CambioDeBase.alArrancar(bases, importar, m))
        assertFalse(CambioDeBase.baseApartada(bases))
        assertTrue(File(anterior, "terraza.db-wal").exists())

        assertEquals(ResultadoCambio.NADA, CambioDeBase.alArrancar(bases, importar))

        assertBaseVieja()
        assertFalse(anterior.exists())
    }

    @Test
    fun `con una base apartada sin devolver no se aplica otro cambio encima`() {
        anterior.mkdirs()
        File(anterior, CambioDeBase.CAMBIANDO).writeText("")
        File(bases, "terraza.db").renameTo(File(anterior, "terraza.db"))
        conMarca()
        // Devolverla falla también en este arranque.
        val m = moverQueFalla { origen, _ -> origen.parentFile == anterior && origen.name == "terraza.db" }

        assertEquals(ResultadoCambio.FALLIDO, CambioDeBase.alArrancar(bases, importar, m))

        assertTrue(CambioDeBase.baseApartada(bases))
        assertEquals("vieja", File(anterior, "terraza.db").readText())
        assertFalse(File(bases, "terraza.db").exists())
    }

    @Test
    fun `si se cortó a mitad de apartar la vieja la devuelve y cambia`() {
        conMarca()
        // El arranque anterior apartó la base y el -wal y se cortó antes del -shm.
        anterior.mkdirs()
        File(anterior, CambioDeBase.CAMBIANDO).writeText("")
        File(bases, "terraza.db").renameTo(File(anterior, "terraza.db"))
        File(bases, "terraza.db-wal").renameTo(File(anterior, "terraza.db-wal"))

        assertEquals(ResultadoCambio.APLICADO, CambioDeBase.alArrancar(bases, importar))

        assertEquals("nueva", contenido("terraza.db"))
        assertEquals(listOf("terraza.db"), bases.list()!!.toList())
        assertFalse(anterior.exists())
        assertFalse(importar.exists())
    }

    @Test
    fun `si se cortó con la nueva ya puesta solo termina`() {
        File(trabajo, CambioDeBase.LISTO).writeText("")
        anterior.mkdirs()
        File(anterior, CambioDeBase.CAMBIANDO).writeText("")
        for (n in listOf("terraza.db", "terraza.db-wal", "terraza.db-shm")) File(bases, n).renameTo(File(anterior, n))
        File(bases, "terraza.db").writeText("nueva")

        assertEquals(ResultadoCambio.APLICADO, CambioDeBase.alArrancar(bases, importar))

        assertEquals("nueva", contenido("terraza.db"))
        assertEquals(listOf("terraza.db"), bases.list()!!.toList())
        assertFalse(anterior.exists())
        assertFalse(importar.exists())
    }

    @Test
    fun `una base apartada sin marca es la ya sustituida y se borra`() {
        anterior.mkdirs()
        File(anterior, "terraza.db").writeText("sustituida")

        assertEquals(ResultadoCambio.NADA, CambioDeBase.alArrancar(bases, importar))

        assertBaseVieja()
        assertFalse(anterior.exists())
    }

    @Test
    fun `al arrancar aplica el pendiente y borra los restos de otras veces`() {
        conMarca()
        val resto = File(importar, "copia-0").apply { mkdirs() }
        File(resto, CambioDeBase.NUEVA).writeText("de otra vez")

        assertEquals(ResultadoCambio.APLICADO, CambioDeBase.alArrancar(bases, importar))

        assertEquals("nueva", contenido("terraza.db"))
        assertFalse(importar.exists())
    }

    @Test
    fun `al arrancar sin nada pendiente no toca la base`() {
        assertEquals(ResultadoCambio.NADA, CambioDeBase.alArrancar(bases, File(tmp.root, "no-existe")))
        assertBaseVieja()
    }
}
