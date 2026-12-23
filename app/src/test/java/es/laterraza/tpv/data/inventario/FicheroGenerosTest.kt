package es.laterraza.tpv.data.inventario

import es.laterraza.tpv.domain.inventario.FicheroGenerosNoValido
import es.laterraza.tpv.domain.inventario.GeneroFichero
import es.laterraza.tpv.domain.inventario.TipoArticulo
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
            listOf("Versión de fichero 3 desconocida: esta aplicación lee la 1 y la 2"),
            errores("""{"version": 3, "generos": []}"""),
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

    // --- versión 2 ---

    private fun v2(vararg generos: String) = """{"version": 2, "generos": [${generos.joinToString(",")}]}"""

    @Test
    fun `la version 2 lee familia, tipo y ubicacion`() {
        val texto = v2(
            """{"nombre": "Cerveza", "unidad": "UD", "familia": " Cervezas ", "tipo": "MERCANCIA", "ubicacion": "Barra"}""",
            """{"nombre": "Harina", "unidad": "KG", "familia": "Despensa y salsas", "tipo": "materia_prima"}""",
        )
        assertEquals(
            listOf(
                GeneroFichero("Cerveza", UnidadStock.UD, "Cervezas", TipoArticulo.MERCANCIA, "Barra"),
                GeneroFichero("Harina", UnidadStock.KG, "Despensa y salsas", TipoArticulo.MATERIA_PRIMA, null),
            ),
            leerFicheroGeneros(texto),
        )
    }

    @Test
    fun `una ubicacion en blanco es sin ubicacion`() {
        val g = leerFicheroGeneros(v2("""{"nombre": "Sal", "unidad": "KG", "familia": "Huerta", "tipo": "MATERIA_PRIMA", "ubicacion": "  "}""")).single()
        assertEquals(null, g.ubicacion)
    }

    @Test
    fun `en la version 2 la familia y el tipo son obligatorios`() {
        val e = errores(
            v2(
                """{"nombre": "Sal", "unidad": "KG", "tipo": "MATERIA_PRIMA"}""",
                """{"nombre": "Pan", "unidad": "UD", "familia": "  ", "tipo": "MERCANCIA"}""",
                """{"nombre": "Ron", "unidad": "L", "familia": "Licores y destilados"}""",
            ),
        )
        assertEquals(3, e.size)
        assertTrue(e[0], e[0].contains("Sal") && e[0].contains("familia"))
        assertTrue(e[1], e[1].contains("Pan") && e[1].contains("familia"))
        assertTrue(e[2], e[2].contains("Ron") && e[2].contains("tipo"))
    }

    @Test
    fun `un tipo no valido es un error listado con los demas`() {
        val e = errores(
            v2(
                """{"nombre": "Sal", "unidad": "G", "familia": "Huerta", "tipo": "MATERIA_PRIMA"}""",
                """{"nombre": "Pan", "unidad": "UD", "familia": "Panadería", "tipo": "ELABORACION"}""",
            ),
        )
        assertEquals(2, e.size)
        assertTrue(e[0], e[0].contains("Sal") && e[0].contains("G"))
        assertTrue(e[1], e[1].contains("Pan") && e[1].contains("ELABORACION"))
    }

    @Test
    fun `la version 1 con campos de la version 2 es un error`() {
        val e = errores("""{"version": 1, "generos": [{"nombre": "Sal", "unidad": "KG", "familia": "Huerta"}]}""")
        assertEquals(1, e.size)
        assertTrue(e[0], e[0].contains("Sal") && e[0].contains("versión 1"))
    }

    @Test
    fun `la version 1 sigue dando generos sin clasificacion`() {
        val g = leerFicheroGeneros(valido).first()
        assertEquals(null, g.familia)
        assertEquals(null, g.tipo)
        assertEquals(null, g.ubicacion)
    }
}
