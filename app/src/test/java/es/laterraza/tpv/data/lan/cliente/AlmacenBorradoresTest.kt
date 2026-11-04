package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.gestion.Cifrador
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AlmacenBorradoresTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    /** Cifrado de juguete: basta para comprobar que no se guarda en claro. */
    private val cifrador = object : Cifrador {
        override fun cifrar(datos: ByteArray) = datos.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun descifrar(datos: ByteArray): ByteArray {
            if (fallaElKeystore) throw IllegalStateException("Keystore")
            return cifrar(datos)
        }
    }

    private var fallaElKeystore = false
    private var ahora = 1_000L
    private val almacen by lazy { AlmacenBorradores(carpeta.root, cifrador) { ahora } }

    private fun borrador(id: String = "c-1") = Borrador(id, listOf(LineaGuardada("l-1", "p-cana", "fmt-cana", 2, "sin espuma", ahora)), ahora)

    @Test
    fun `guarda y lee el borrador de una cuenta`() {
        almacen.guardar(borrador())
        assertEquals(borrador(), almacen.leer("c-1"))
        assertNull(almacen.leer("c-2"))
    }

    @Test
    fun `no se guarda en claro`() {
        almacen.guardar(borrador())
        val bytes = carpeta.root.listFiles()!!.single().readBytes()
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("sin espuma"))
    }

    @Test
    fun `a las 12 horas caduca y se borra`() {
        almacen.guardar(borrador())
        ahora += VIDA_BORRADOR_MS + 1
        assertNull(almacen.leer("c-1"))
        assertEquals(0, carpeta.root.listFiles()!!.size)
    }

    @Test
    fun `borrar uno y borrar todos`() {
        almacen.guardar(borrador("c-1"))
        almacen.guardar(borrador("c-2"))
        almacen.borrar("c-1")
        assertNull(almacen.leer("c-1"))
        almacen.borrarTodos()
        assertNull(almacen.leer("c-2"))
    }

    @Test
    fun `un fichero roto se descarta`() {
        almacen.guardar(borrador())
        carpeta.root.listFiles()!!.single().writeBytes(byteArrayOf(1, 2, 3))
        assertNull(almacen.leer("c-1"))
    }

    @Test
    fun `si falla el descifrado el fichero se conserva`() {
        almacen.guardar(borrador())
        fallaElKeystore = true
        assertNull(almacen.leer("c-1"))
        assertEquals(1, carpeta.root.listFiles()!!.size)
        fallaElKeystore = false
        assertEquals(borrador(), almacen.leer("c-1"))
    }

    @Test
    fun `ids lista las cuentas con borrador y nada más`() {
        assertEquals(emptyList<String>(), almacen.ids())
        almacen.guardar(borrador("c-1"))
        almacen.guardar(borrador("c-2"))
        File(carpeta.root, "borrador-c-3.bin.tmp").writeBytes(byteArrayOf(1))
        File(carpeta.root, "otra-cosa.bin").writeBytes(byteArrayOf(1))
        assertEquals(setOf("c-1", "c-2"), almacen.ids().toSet())
    }

    @Test
    fun `ids no descifra nada, así que tampoco falla sin Keystore`() {
        almacen.guardar(borrador("c-1"))
        fallaElKeystore = true
        assertEquals(listOf("c-1"), almacen.ids())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `un id con caracteres raros no se usa como nombre de fichero`() {
        almacen.leer("../fuera")
    }
}
