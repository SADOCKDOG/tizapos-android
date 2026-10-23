package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.cuenta.TipoComanda
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ComandaTest {

    private val zona = ZoneId.of("Europe/Madrid")
    private val ts = Instant.parse("2026-10-16T08:30:00Z").toEpochMilli()
    private val grande = Estilo(negrita = true, dobleAlto = true, dobleAncho = true)
    private val alto = Estilo(dobleAlto = true)

    private fun textos(d: Documento) = d.bloques.filterIsInstance<Bloque.Texto>().map { it.texto }
    private fun estilo(d: Documento, texto: String) = d.bloques.filterIsInstance<Bloque.Texto>().first { it.texto == texto }.estilo

    private fun datos(tipo: TipoComanda = TipoComanda.COMANDA, mesa: String? = "I1", etiqueta: String? = null, lineas: List<LineaPapel>? = null) = DatosComanda(
        tipo = tipo, puesto = "Cocina", numero = 7, ts = ts, mesa = mesa, etiqueta = etiqueta,
        comensales = 4, camarero = "Paco",
        lineas = lineas ?: listOf(
            LineaPapel("Bebidas", 1, "Caña", "Caña", 2, marchadaTs = ts),
            LineaPapel("Bebidas", 1, "Caña", "Caña", 1, marchadaTs = ts),
            LineaPapel("Segundos", 3, "Secreto ibérico", "Ración", 1, nota = "Poco hecho"),
        ),
    )

    @Test
    fun `partir no corta palabras salvo las que no caben`() {
        assertEquals(listOf("Caña"), partir("Caña", 10))
        assertEquals(listOf("Secreto", "ibérico a la", "brasa"), partir("Secreto ibérico a la brasa", 12))
        assertEquals(listOf("Supercal", "ifragilí", "stico"), partir("Supercalifragilístico", 8))
        assertEquals(listOf(""), partir("", 10))
    }

    @Test
    fun `partirSangrado sangra las líneas de continuación`() {
        assertEquals(listOf("Caña"), partirSangrado("Caña", 10, 4))
        assertEquals(listOf("1 x Secreto", "    ibérico", "    a la", "    brasa"), partirSangrado("1 x Secreto ibérico a la brasa", 12, 4))
    }

    @Test
    fun `comanda a 48 columnas`() {
        val d = maquetaComanda(datos(), 48, zona)
        assertEquals(
            listOf(
                "Mesa I1", fila("Cocina", "Nº 7", 48), "10:30", fila("Comensales", "4", 48), fila("Camarero", "Paco", 48),
                "Bebidas", "3 x Caña", "Segundos · EN ESPERA", "1 x Secreto ibérico (Ración)", "  · Poco hecho",
            ),
            textos(d),
        )
        assertEquals(grande, estilo(d, "Mesa I1"))
        assertEquals(grande, estilo(d, "Bebidas"))
        assertEquals(alto, estilo(d, "3 x Caña"))
        assertEquals(Estilo.NORMAL, estilo(d, "  · Poco hecho"))
        assertEquals(listOf(Bloque.Raya, Bloque.Salto, Bloque.Corte), d.bloques.takeLast(3))
        assertEquals(Bloque.Raya, d.bloques[d.bloques.indexOfFirst { it is Bloque.Texto && it.texto == "Bebidas" } - 1])
    }

    @Test
    fun `anulación a 33 columnas parte la cabecera grande`() {
        val t = textos(maquetaComanda(datos(TipoComanda.ANULACION), 33, zona))
        assertEquals(listOf("ANULACIÓN · NO", "PREPARAR"), t.take(2))
        assertTrue("Segundos" in t)
        assertFalse(t.any { "EN ESPERA" in it })
    }

    @Test
    fun `marcha sin en espera`() {
        val t = textos(maquetaComanda(datos(TipoComanda.MARCHA), 48, zona))
        assertEquals("MARCHA", t.first())
        assertTrue("Segundos" in t)
        assertFalse(t.any { "EN ESPERA" in it })
    }

    @Test
    fun `barra con etiqueta`() {
        assertEquals("Barra · Paco", textos(maquetaComanda(datos(mesa = null, etiqueta = "Paco"), 48, zona)).first())
        assertEquals("Barra", textos(maquetaComanda(datos(mesa = null), 48, zona)).first())
    }

    @Test
    fun `una línea larga se parte sin puntos suspensivos`() {
        val largo = LineaPapel("Segundos", 3, "Chuletón de buey madurado 45 días a la brasa", "", 1, marchadaTs = ts)
        val t = textos(maquetaComanda(datos(lineas = listOf(largo)), 32, zona))
        assertTrue("1 x Chuletón de buey madurado 45" in t)
        assertTrue("    días a la brasa" in t)
        assertFalse(t.any { "…" in it })
    }

    @Test
    fun `por el respaldo la primera línea dice para quién es`() {
        val d = maquetaComanda(datos(), 48, zona, respaldo = true)
        assertEquals("RESPALDO · PARA COCINA", textos(d).first())
        assertEquals(grande, estilo(d, "RESPALDO · PARA COCINA"))
        assertEquals("Mesa I1", textos(d)[1])
    }

    @Test
    fun `por el respaldo a 33 columnas la cabecera se parte`() {
        val d = maquetaComanda(datos(tipo = TipoComanda.ANULACION), 33, zona, respaldo = true)
        assertEquals(listOf("RESPALDO · PARA", "COCINA"), textos(d).take(2))
    }

    @Test
    fun `sin respaldo no cambia nada`() {
        assertEquals(maquetaComanda(datos(), 48, zona), maquetaComanda(datos(), 48, zona, respaldo = false))
        assertFalse(textos(maquetaComanda(datos(), 48, zona)).any { it.startsWith("RESPALDO") })
    }
}
