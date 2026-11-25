package es.laterraza.tpv.data.copias

import java.io.File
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

    @Before
    fun preparar() {
        bases = tmp.newFolder("databases")
        importar = tmp.newFolder("cache", CambioDeBase.DIRECTORIO)
        trabajo = File(importar, "copia-1").apply { mkdirs() }
        File(bases, "terraza.db").writeText("vieja")
        File(bases, "terraza.db-wal").writeText("wal viejo")
        File(bases, "terraza.db-shm").writeText("shm viejo")
    }

    private fun conMarca() {
        File(trabajo, CambioDeBase.NUEVA).writeText("nueva")
        File(trabajo, CambioDeBase.LISTO).writeText("")
    }

    private fun contenido(nombre: String) = File(bases, nombre).readText()

    @Test
    fun `sin marca no hace nada`() {
        File(trabajo, CambioDeBase.NUEVA).writeText("nueva")

        assertFalse(CambioDeBase.pendiente(trabajo))
        assertEquals(ResultadoCambio.NADA, CambioDeBase.aplicar(bases, trabajo))

        assertEquals("vieja", contenido("terraza.db"))
        assertEquals("wal viejo", contenido("terraza.db-wal"))
        assertEquals("shm viejo", contenido("terraza.db-shm"))
        assertTrue(File(trabajo, CambioDeBase.NUEVA).exists())
    }

    @Test
    fun `con marca cambia la base y no deja nada de la vieja`() {
        conMarca()

        assertTrue(CambioDeBase.pendiente(trabajo))
        assertEquals(ResultadoCambio.APLICADO, CambioDeBase.aplicar(bases, trabajo))

        assertEquals("nueva", contenido("terraza.db"))
        assertFalse(File(bases, "terraza.db-wal").exists())
        assertFalse(File(bases, "terraza.db-shm").exists())
        assertEquals(listOf("terraza.db"), bases.list()!!.toList())
        assertFalse(trabajo.exists())
    }

    @Test
    fun `si falla al mover la nueva deja la base vieja entera y sin marca`() {
        // nueva.db es un directorio: no se puede poner como base.
        File(trabajo, CambioDeBase.NUEVA).mkdirs()
        File(trabajo, CambioDeBase.LISTO).writeText("")

        assertEquals(ResultadoCambio.FALLIDO, CambioDeBase.aplicar(bases, trabajo))

        assertEquals("vieja", contenido("terraza.db"))
        assertEquals("wal viejo", contenido("terraza.db-wal"))
        assertEquals("shm viejo", contenido("terraza.db-shm"))
        assertEquals(setOf("terraza.db", "terraza.db-wal", "terraza.db-shm"), bases.list()!!.toSet())
        assertFalse(File(trabajo, CambioDeBase.LISTO).exists())
        assertFalse(File(trabajo, CambioDeBase.NUEVA).exists())
        assertFalse(CambioDeBase.pendiente(trabajo))
    }

    @Test
    fun `sin la nueva no toca la base y quita la marca`() {
        File(trabajo, CambioDeBase.LISTO).writeText("")

        assertEquals(ResultadoCambio.FALLIDO, CambioDeBase.aplicar(bases, trabajo))

        assertEquals("vieja", contenido("terraza.db"))
        assertEquals("wal viejo", contenido("terraza.db-wal"))
        assertFalse(CambioDeBase.pendiente(trabajo))
    }

    @Test
    fun `si se cortó a mitad de apartar la vieja la devuelve y cambia`() {
        conMarca()
        // El arranque anterior apartó la base y el -wal y se cortó antes del -shm.
        val anterior = File(trabajo, CambioDeBase.ANTERIOR).apply { mkdirs() }
        File(bases, "terraza.db").renameTo(File(anterior, "terraza.db"))
        File(bases, "terraza.db-wal").renameTo(File(anterior, "terraza.db-wal"))

        assertEquals(ResultadoCambio.APLICADO, CambioDeBase.aplicar(bases, trabajo))

        assertEquals("nueva", contenido("terraza.db"))
        assertEquals(listOf("terraza.db"), bases.list()!!.toList())
        assertFalse(trabajo.exists())
    }

    @Test
    fun `si se cortó con la nueva ya puesta solo termina`() {
        File(trabajo, CambioDeBase.LISTO).writeText("")
        val anterior = File(trabajo, CambioDeBase.ANTERIOR).apply { mkdirs() }
        for (n in listOf("terraza.db", "terraza.db-wal", "terraza.db-shm")) File(bases, n).renameTo(File(anterior, n))
        File(bases, "terraza.db").writeText("nueva")

        assertEquals(ResultadoCambio.APLICADO, CambioDeBase.aplicar(bases, trabajo))

        assertEquals("nueva", contenido("terraza.db"))
        assertEquals(listOf("terraza.db"), bases.list()!!.toList())
        assertFalse(trabajo.exists())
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
        assertEquals("vieja", contenido("terraza.db"))
    }
}
