package es.laterraza.tpv.ui.core

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.comandera.pideConfirmarVolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Los textos cortos de la sala y la carta: el tiempo de una cuenta abierta y el precio de un plato. */
class TextosSalaTest {

    @Test
    fun `el tiempo abierta se lee en minutos, horas o días`() {
        assertEquals("0 min", textoTiempoAbierta(0))
        assertEquals("59 min", textoTiempoAbierta(59))
        assertEquals("1 h 00", textoTiempoAbierta(60))
        assertEquals("2 h 05", textoTiempoAbierta(125))
        assertEquals("23 h 59", textoTiempoAbierta(1_439))
        assertEquals("1 d", textoTiempoAbierta(1_440))
        assertEquals("22 d", textoTiempoAbierta(32_238))
    }

    @Test
    fun `un plato de un solo formato dice cuál es, salvo que se llame igual que el plato`() {
        val agua = Ejemplos.CANA.copy(
            nombre = "Agua",
            formatos = listOf(Formato("f-agua", "prod-cana", "0,5 L", Cents.of(2, 80), coste = null, orden = 1)),
        )
        assertEquals("0,5 L · 2,80 €", textoPrecioCarta(agua))
        // La caña de ejemplo tiene el formato «Caña»: repetirlo no dice nada.
        assertEquals("1,50 €", textoPrecioCarta(Ejemplos.CANA))
        val dos = agua.copy(formatos = agua.formatos + agua.formatos.first().copy(id = "f-2", nombre = "1 L", orden = 2))
        assertEquals("2 formatos", textoPrecioCarta(dos))
    }

    @Test
    fun `volver a la sala solo pregunta si quedan líneas sin enviar`() {
        assertFalse(pideConfirmarVolver(0))
        assertTrue(pideConfirmarVolver(1))
    }
}
