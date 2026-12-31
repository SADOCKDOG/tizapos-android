package es.laterraza.tpv.application.pantalla

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.NotaRapida
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CartaVigenteTest {

    private val rabo = Ejemplos.SECRETO.copy(id = "rabo", nombre = "Rabo de toro", fueraDeCarta = true)
    private val tarta = Ejemplos.ENSALADA.copy(id = "tarta", familiaId = "fam-postres", nombre = "Tarta de queso", fueraDeCarta = true)
    private val carta = Carta(
        familias = listOf(Familia("fam-bebidas", "Bebidas", 0), Familia("fam-carnes", "Carnes", 1), Familia("fam-postres", "Postres", 2)),
        productos = listOf(Ejemplos.CANA, Ejemplos.SECRETO, rabo, tarta),
        notas = listOf(NotaRapida("n-1", "fam-carnes", "Poco hecho", 1)),
    )
    private val conCocina = Franja.FUERA_DE_SERVICIO.copy(conCocina = true)

    private fun vigente(ofrecidos: Set<String>, agotados: Set<String> = emptySet(), franja: Franja = conCocina) =
        cartaVigente(carta, franja, Ejemplos.PUESTOS, agotados, ofrecidos, puedeMarcar = false)

    @Test
    fun `sin ofrecer nada no hay familia ni salen esos platos`() {
        val v = vigente(emptySet())
        assertEquals(listOf("fam-bebidas", "fam-carnes"), v.carta.familias.map { it.id })
        assertEquals(listOf(Ejemplos.CANA.id, Ejemplos.SECRETO.id), v.carta.productos.map { it.id })
        assertEquals(carta, v.completa)
    }

    @Test
    fun `lo ofrecido sale en la primera familia y no se repite en la suya`() {
        val v = vigente(setOf(rabo.id, tarta.id))
        // «Postres» solo tenía la tarta: no sale vacía.
        assertEquals(listOf("Fuera de carta", "Bebidas", "Carnes"), v.carta.familias.sortedBy { it.orden }.map { it.nombre })
        assertEquals(Familia("fam-fuera-de-carta", "Fuera de carta", orden = -1), v.carta.familias.first())
        assertEquals(listOf(rabo.id, tarta.id), v.carta.productosDe("fam-fuera-de-carta").map { it.id })
        assertEquals(listOf(Ejemplos.SECRETO.id), v.carta.productosDe("fam-carnes").map { it.id })
    }

    @Test
    fun `la carta completa conserva su familia, con sus notas`() {
        val v = vigente(setOf(rabo.id))
        assertEquals(carta, v.completa)
        assertEquals(listOf("Poco hecho"), v.completa.notasPara(v.completa.productos.first { it.id == rabo.id }.familiaId).map { it.texto })
    }

    @Test
    fun `agotado y ofrecido sigue saliendo, para verlo tachado`() {
        val v = vigente(setOf(rabo.id), agotados = setOf(rabo.id))
        assertEquals(listOf(rabo.id), v.carta.productosDe("fam-fuera-de-carta").map { it.id })
        assertTrue(rabo.id in v.agotados)
    }

    @Test
    fun `sin cocina no sale lo ofrecido de cocina ni la familia vacía`() {
        val v = vigente(setOf(rabo.id), franja = Franja.FUERA_DE_SERVICIO)
        assertEquals(listOf("fam-bebidas"), v.carta.familias.map { it.id })
    }

    @Test
    fun `un plato de la carta no cambia de familia aunque conste una oferta suya`() {
        val v = vigente(setOf(Ejemplos.SECRETO.id))
        assertEquals(listOf("fam-bebidas", "fam-carnes"), v.carta.familias.map { it.id })
    }
}
