package es.laterraza.tpv.application.web

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.FakeAjustes
import es.laterraza.tpv.application.tarjeta.ModoPruebasTarjeta
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaveYDireccionTest {

    @Test
    fun `la clave vale con minúsculas, espacios y guiones`() {
        assertEquals(CLAVE_WEB, claveLimpia(CLAVE_WEB))
        assertEquals(CLAVE_WEB, claveLimpia(CLAVE_WEB.chunked(4).joinToString(" ", " ", "\n").lowercase()))
        assertEquals(CLAVE_WEB, claveLimpia(CLAVE_WEB.chunked(4).joinToString("-")))
        assertEquals(CLAVE_WEB, claveLimpia(CLAVE_WEB.chunked(4).joinToString("–\u00A0")))
        assertTrue(claveBien(OTRA_CLAVE_WEB))
    }

    @Test
    fun `una clave mal tecleada no vale`() {
        val mal = listOf(
            "", CLAVE_WEB.dropLast(1), CLAVE_WEB + "A", CLAVE_WEB.dropLast(1) + "8", "B" + CLAVE_WEB.drop(1),
            // Dos letras cambiadas de sitio, y una I y un 0, que no se usan.
            "AC" + CLAVE_WEB.drop(2), "I" + CLAVE_WEB.drop(1), "0" + CLAVE_WEB.drop(1), "Ñ" + CLAVE_WEB.drop(1),
        )
        mal.forEach { assertFalse(it, claveBien(it)) }
    }

    @Test
    fun `dice qué le pasa a la clave sin repetirla`() {
        assertNull(motivoClaveMala(CLAVE_WEB.chunked(4).joinToString("-").lowercase()))
        assertEquals("Escribe la clave de la carta en la web", motivoClaveMala(" - "))
        assertTrue("has escrito 27" in motivoClaveMala(CLAVE_WEB.dropLast(1))!!)
        assertTrue("has escrito 29" in motivoClaveMala(CLAVE_WEB + "A")!!)
        assertTrue("O, I, 0 ni 1" in motivoClaveMala("0" + CLAVE_WEB.drop(1))!!)
        assertTrue("alguna letra" in motivoClaveMala("B" + CLAVE_WEB.drop(1))!!)
    }

    @Test
    fun `la clave publicada en el vector no vale`() {
        val publica = Json.parseToJsonElement(File("../web/pruebas/vector.json").readText()).jsonObject.getValue("clave").jsonPrimitive.content
        assertFalse(claveBien(publica))
    }

    private fun direcciones(pruebas: Boolean = false, demo: Boolean = false, http: Boolean = true) =
        DireccionesWeb(ModoPruebasTarjeta(FakeAjustes(if (demo) mapOf(Ajuste.DEMO to "1") else emptyMap()), pruebas)) { http }

    private fun DireccionesWeb.mirar(texto: String) = runBlocking { this@mirar(texto) }

    @Test
    fun `en un bar de verdad vale https con dominio, y acaba en barra`() {
        val d = direcciones()
        assertEquals("https://www.ejemplo.es/carta/", d.mirar(" https://www.ejemplo.es/carta "))
        assertEquals("https://www.ejemplo.es/carta/", d.mirar("HTTPS://WWW.Ejemplo.ES/carta/"))
        assertEquals("https://www.ejemplo.es/", d.mirar("www.ejemplo.es"))
        assertEquals("https://ejemplo.es:8443/", d.mirar("https://ejemplo.es:8443"))
        assertEquals("https://xn--caas-hqa.es/", d.mirar("https://cañas.es"))
    }

    @Test
    fun `en un bar de verdad no vale nada más`() {
        val d = direcciones()
        val mal = listOf(
            "", "carta", "http://www.ejemplo.es/carta/", "ftp://ejemplo.es/", "https://", "https:///carta", "https://localhost/", "https://192.168.1.20/",
            "https://8.8.8.8/", "https://[::1]/", "https://yo@ejemplo.es/", "https://yo:clave@ejemplo.es/", "https://ejemplo.es/?a=1", "https://ejemplo.es/?",
            "https://ejemplo.es/#x", "https://ejemplo.es/a b/", "https://ejemplo.es\\@otro.es/", "https://ejemplo.es:0/", "https://ejemplo.es:99999/",
            "https://ejemplo.es:/", "https://ejemplo..es/", "https://ejemplo.es/../otra/", "https://ejemplo.es/carta\r\nX: 1",
        )
        mal.forEach { assertNull(it, d.mirar(it)) }
    }

    @Test
    fun `el bar de ejemplo y la app de pruebas solo aceptan direcciones locales`() {
        for (d in listOf(direcciones(pruebas = true), direcciones(demo = true))) {
            assertEquals("http://10.0.2.2:8000/carta/", d.mirar("http://10.0.2.2:8000/carta"))
            assertEquals("https://192.168.1.20/", d.mirar("https://192.168.1.20"))
            assertEquals("http://127.0.0.1:8080/", d.mirar("http://127.0.0.1:8080/"))
            assertEquals("http://localhost/", d.mirar("http://localhost"))
            val fuera = listOf(
                "https://www.ejemplo.es/carta/", "http://8.8.8.8/", "https://192.168.1.20.ejemplo.es/", "https://10.0.2.2@ejemplo.es/", "http://127.1/",
                "http://0177.0.0.1/", "http://172.32.0.1/",
            )
            fuera.forEach { assertNull(it, d.mirar(it)) }
        }
    }

    @Test
    fun `los ejemplos del modo de pruebas valen como los admite la release`() {
        val soloEsteEquipo = DireccionesWeb(ModoPruebasTarjeta(FakeAjustes(mapOf(Ajuste.DEMO to "1")), false)) { it in setOf("localhost", "127.0.0.1", "10.0.2.2") }
        val ejemplos = Regex("""https?://[^\s,]+/""").findAll(DireccionesWeb.SOLO_LOCAL).map { it.value }.toList()
        assertEquals(listOf("https://192.168.1.20/carta/", "http://127.0.0.1:8080/carta/"), ejemplos)
        ejemplos.forEach { assertEquals(it, soloEsteEquipo.mirar(it)) }
    }

    @Test
    fun `si el aparato no deja usar http, tampoco se acepta`() {
        val d = direcciones(demo = true, http = false)
        assertNull(d.mirar("http://192.168.1.20/"))
        assertEquals("https://192.168.1.20/", d.mirar("https://192.168.1.20/"))
    }
}
