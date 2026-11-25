package es.laterraza.tpv.data.copias

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lo de la foto que no necesita la librería nativa: cómo se escribe el SQL y cómo se tapa la contraseña. */
class FotoCifradaTextoTest {

    @Test
    fun `el literal dobla las comillas simples y deja tildes y espacios`() {
        assertEquals("'año pañuelo'", literal("año pañuelo"))
        assertEquals("'l''hora d''en ñu'", literal("l'hora d'en ñu"))
        assertEquals("''''", literal("'"))
    }

    @Test
    fun `el identificador dobla las comillas dobles`() {
        assertEquals("\"sales\"", identificador("sales"))
        assertEquals("\"a\"\"b\"", identificador("a\"b"))
    }

    @Test
    fun `el error relanzado no lleva la contraseña`() {
        val contrasena = "l'hora d'en ñu"
        val sql = "ATTACH DATABASE '/cache/copias/foto.db' AS copia KEY ${literal(contrasena)}"
        val original = IllegalStateException("near \"x\": syntax error, while compiling: $sql")
        val limpio = sinContrasena(original, contrasena)
        val mensaje = limpio.message ?: ""
        assertFalse(mensaje.contains("hora d"))
        assertFalse(mensaje.contains("ñu"))
        assertTrue(mensaje.contains("syntax error"))
        assertEquals(null, limpio.cause)
        assertEquals(original.stackTrace.toList(), limpio.stackTrace.toList())
    }

    @Test
    fun `el SHA-256 va en hexadecimal en minúsculas`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex(ByteArrayInputStream("abc".toByteArray())),
        )
    }
}
