package es.laterraza.tpv.domain.impresion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvisoDemoTest {

    private fun textos(d: Documento) = d.bloques.filterIsInstance<Bloque.Texto>().map { it.texto }

    @Test
    fun `el aviso es lo primero y lo último antes de cortar`() {
        val d = conAvisoDemo(Documento(listOf(Bloque.Texto("Ticket"), Bloque.Salto, Bloque.Corte)), 48)

        assertEquals(listOf(AVISO_DEMO, "Ticket", AVISO_DEMO), textos(d))
        assertEquals(Bloque.Corte, d.bloques.last())
        assertEquals(1, d.bloques.count { it == Bloque.Corte })
    }

    @Test
    fun `si no cabe se parte, sin perder palabras`() {
        for (columnas in listOf(20, 32, 33, 40)) {
            val t = textos(conAvisoDemo(Documento(listOf(Bloque.Texto("x"), Bloque.Corte)), columnas))
            assertTrue(t.all { it.length <= columnas })
            assertEquals("$AVISO_DEMO x $AVISO_DEMO", t.joinToString(" "))
        }
    }

    @Test
    fun `abrir el cajón no imprime nada`() {
        val cajon = Documento(listOf(Bloque.Cajon))
        assertEquals(cajon, conAvisoDemo(cajon, 48))
    }

    @Test
    fun `un papel sin corte también lo lleva abajo`() {
        assertEquals(listOf(AVISO_DEMO, "x", AVISO_DEMO), textos(conAvisoDemo(Documento(listOf(Bloque.Texto("x"))), 48)))
    }
}
