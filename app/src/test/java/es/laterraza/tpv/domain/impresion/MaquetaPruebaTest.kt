package es.laterraza.tpv.domain.impresion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class MaquetaPruebaTest {

    private val barra = Impresora("imp-1", "Barra", "192.168.1.50", 9100, 48, tieneCajon = true, activa = true, creadaTs = 0L)
    private val ts = Instant.parse("2026-10-16T08:30:00Z").toEpochMilli()
    private val zona = ZoneId.of("Europe/Madrid")

    private fun textos(d: Documento) = d.bloques.filterIsInstance<Bloque.Texto>().map { it.texto }

    @Test
    fun `empieza por el título y acaba en salto y corte`() {
        val d = maquetaPrueba(barra, EstadoImpresora.LISTA, listOf("Barra", "Cocina"), ts, zona)
        assertEquals(Bloque.Texto("PRUEBA DE IMPRESIÓN", Estilo(negrita = true, dobleAlto = true, centrado = true)), d.bloques.first())
        assertEquals(Bloque.Raya, d.bloques[1])
        assertEquals(listOf(Bloque.Salto, Bloque.Corte), d.bloques.takeLast(2))
        assertTrue(d.bloques.none { it == Bloque.Cajon })
    }

    @Test
    fun `lleva los datos de la impresora, los puestos y la fecha`() {
        val t = textos(maquetaPrueba(barra, EstadoImpresora.SIN_RESPUESTA, listOf("Barra", "Cocina"), ts, zona))
        assertTrue(t.contains(fila("Impresora", "Barra", 48)))
        assertTrue(t.contains(fila("IP", "192.168.1.50:9100", 48)))
        assertTrue(t.contains(fila("Columnas", "48", 48)))
        assertTrue(t.contains(fila("Estado", "Sin respuesta", 48)))
        val i = t.indexOf("Puestos que la usan:")
        assertEquals(listOf("  Barra", "  Cocina"), t.subList(i + 1, i + 3))
        assertTrue(t.contains(fila("Fecha", "16/10/2026 10:30", 48)))
    }

    @Test
    fun `sin puestos dice Ninguno`() {
        val t = textos(maquetaPrueba(barra, EstadoImpresora.LISTA, emptyList(), ts, zona))
        assertEquals("  Ninguno", t[t.indexOf("Puestos que la usan:") + 1])
    }

    @Test
    fun `lleva los caracteres de PC858 y los tres estilos`() {
        val d = maquetaPrueba(barra, EstadoImpresora.LISTA, emptyList(), ts, zona)
        assertEquals("€ ñ Ñ ¿ ¡ á é í ó ú Á É Í Ó Ú ü", CARACTERES_PRUEBA)
        assertEquals(31, CARACTERES_PRUEBA.length)
        assertTrue(d.bloques.contains(Bloque.Texto(CARACTERES_PRUEBA)))
        assertTrue(d.bloques.contains(Bloque.Texto("Negrita", Estilo(negrita = true))))
        assertTrue(d.bloques.contains(Bloque.Texto("Doble alto", Estilo(dobleAlto = true))))
        assertTrue(d.bloques.contains(Bloque.Texto("Doble ancho", Estilo(dobleAncho = true))))
    }

    @Test
    fun `la regla mide justo las columnas de la impresora`() {
        listOf(48, 42, 40, 33).forEach { n ->
            val t = textos(maquetaPrueba(barra.copy(columnas = n), EstadoImpresora.LISTA, emptyList(), ts, zona))
            val unidades = t[t.size - 1]
            val decenas = t[t.size - 2]
            assertEquals(n, unidades.length)
            assertEquals(n, decenas.length)
            assertEquals('1', unidades[0])
            assertEquals('0', unidades[9])
            assertEquals('1', decenas[9])
            assertEquals(' ', decenas[8])
            assertEquals('0' + n % 10, unidades.last())
        }
        val t = textos(maquetaPrueba(barra, EstadoImpresora.LISTA, emptyList(), ts, zona))
        assertEquals("         1         2         3         4        ", t[t.size - 2])
        assertEquals("123456789012345678901234567890123456789012345678", t[t.size - 1])
    }

    @Test
    fun `ninguna línea normal se pasa del ancho`() {
        val larga = barra.copy(nombre = "Impresora con un nombre larguísimo que no cabe en el papel", columnas = 33)
        val d = maquetaPrueba(larga, EstadoImpresora.LISTA, listOf("Puesto con un nombre larguísimo que tampoco cabe"), ts, zona)
        d.bloques.filterIsInstance<Bloque.Texto>().filter { it.estilo == Estilo.NORMAL }.forEach {
            assertTrue(it.texto, it.texto.length <= 33)
        }
    }
}
