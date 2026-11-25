package es.laterraza.tpv.data.inventario

import es.laterraza.tpv.domain.inventario.FicheroGenerosNoValido
import es.laterraza.tpv.domain.inventario.GeneroFichero
import es.laterraza.tpv.domain.inventario.UnidadStock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FicheroGenerosTest {

    private fun errores(texto: String): List<String> =
        try {
            leerFicheroGeneros(texto)
            fail("Debía lanzar FicheroGenerosNoValido")
            emptyList()
        } catch (e: FicheroGenerosNoValido) {
            e.errores
        }

    private val valido = """
        {"version": 1, "generos": [
          {"nombre": "Aceite de oliva", "unidad": "L"},
          {"nombre": "Huevos", "unidad": "UD"}
        ]}
    """.trimIndent()

    @Test
    fun `fichero valido`() {
        assertEquals(
            listOf(GeneroFichero("Aceite de oliva", UnidadStock.L), GeneroFichero("Huevos", UnidadStock.UD)),
            leerFicheroGeneros(valido),
        )
    }

    @Test
    fun `con BOM y CRLF se lee igual`() {
        val texto = "\uFEFF" + valido.replace("\n", "\r\n")
        assertEquals(leerFicheroGeneros(valido), leerFicheroGeneros(texto))
    }

    @Test
    fun `unidad sin distinguir mayusculas y recortada`() {
        val texto = """{"version": 1, "generos": [
            {"nombre": "Harina", "unidad": "kg"},
            {"nombre": "Leche", "unidad": " L "}
        ]}"""
        assertEquals(
            listOf(GeneroFichero("Harina", UnidadStock.KG), GeneroFichero("Leche", UnidadStock.L)),
            leerFicheroGeneros(texto),
        )
    }

    @Test
    fun `unidad desconocida da error que nombra el genero`() {
        val texto = """{"version": 1, "generos": [
            {"nombre": "Sal", "unidad": "G"},
            {"nombre": "Vino", "unidad": "litro"}
        ]}"""
        val e = errores(texto)
        assertEquals(2, e.size)
        assertTrue(e[0], e[0].contains("Sal") && e[0].contains("G"))
        assertTrue(e[1], e[1].contains("Vino") && e[1].contains("litro"))
    }

    @Test
    fun `version desconocida`() {
        assertEquals(
            listOf("Versión de fichero 2 desconocida: esta aplicación lee la 1"),
            errores("""{"version": 2, "generos": []}"""),
        )
    }

    @Test
    fun `json roto`() {
        val e = errores("""{"version": 1, "generos": [""")
        assertEquals(1, e.size)
        assertTrue(e[0], e[0].startsWith("El fichero no se puede leer"))
    }

    @Test
    fun `clave desconocida es error de lectura`() {
        val e = errores("""{"version": 1, "generos": [{"nombre": "Sal", "unidad": "KG", "precio": 1}]}""")
        assertTrue(e[0], e[0].startsWith("El fichero no se puede leer"))
    }

    @Test
    fun `nombre vacio`() {
        val e = errores("""{"version": 1, "generos": [{"nombre": "  ", "unidad": "KG"}]}""")
        assertEquals(1, e.size)
    }

    @Test
    fun `nombre de 61 caracteres`() {
        val largo = "a".repeat(61)
        val ok = "a".repeat(60)
        val e = errores("""{"version": 1, "generos": [{"nombre": "$largo", "unidad": "KG"}]}""")
        assertEquals(1, e.size)
        assertEquals(1, leerFicheroGeneros("""{"version": 1, "generos": [{"nombre": "$ok", "unidad": "KG"}]}""").size)
    }

    @Test
    fun `nombre repetido dentro del fichero`() {
        val e = errores(
            """{"version": 1, "generos": [
            {"nombre": "Sal", "unidad": "KG"},
            {"nombre": " SAL ", "unidad": "KG"}
        ]}""",
        )
        assertEquals(1, e.size)
        assertTrue(e[0], e[0].contains("SAL") || e[0].contains("Sal"))
    }

    @Test
    fun `todos los errores juntos`() {
        val e = errores(
            """{"version": 1, "generos": [
            {"nombre": "", "unidad": "KG"},
            {"nombre": "Sal", "unidad": "G"},
            {"nombre": "Pan", "unidad": "UD"},
            {"nombre": "pan", "unidad": "UD"}
        ]}""",
        )
        assertEquals(3, e.size)
    }

    @Test
    fun `lista vacia`() {
        assertEquals(listOf("No hay géneros que importar"), errores("""{"version": 1, "generos": []}"""))
    }
}
