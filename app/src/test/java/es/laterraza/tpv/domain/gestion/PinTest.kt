package es.laterraza.tpv.domain.gestion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinTest {

    private val minuto = 60_000L

    @Test
    fun `el PIN tiene de 4 a 6 cifras`() {
        assertNull(ReglasPin.errorDeFormato("1234"))
        assertNull(ReglasPin.errorDeFormato("123456"))
        assertEquals("Entre 4 y 6 cifras", ReglasPin.errorDeFormato("123"))
        assertEquals("Entre 4 y 6 cifras", ReglasPin.errorDeFormato("1234567"))
        assertEquals("Solo cifras", ReglasPin.errorDeFormato("12a4"))
    }

    private fun fallar(e: EstadoPin, veces: Int, ahora: Long): EstadoPin = (1..veces).fold(e) { s, _ -> s.fallo(ahora) }

    @Test
    fun `tras 5 fallos espera un minuto`() {
        val cuatro = fallar(EstadoPin(), 4, 0)
        assertFalse(cuatro.bloqueado(0))
        val cinco = cuatro.fallo(0)
        assertTrue(cinco.bloqueado(minuto - 1))
        assertFalse(cinco.bloqueado(minuto))
        assertEquals(0, cinco.fallosSeguidos)
    }

    @Test
    fun `la espera se dobla en cada bloqueo hasta 30 minutos`() {
        var e = EstadoPin()
        var ahora = 0L
        val esperas = (1..7).map {
            e = fallar(e, 5, ahora)
            val espera = (e.bloqueadoHasta - ahora) / minuto
            ahora = e.bloqueadoHasta
            espera
        }
        assertEquals(listOf(1L, 2L, 4L, 8L, 16L, 30L, 30L), esperas)
    }

    @Test
    fun `un acierto lo pone todo a cero`() {
        assertEquals(EstadoPin(), fallar(EstadoPin(), 7, 0).acierto())
    }

    @Test
    fun `normalizado recorta la espera a 30 minutos`() {
        val largo = EstadoPin(0, 4, 10L * 24 * 3_600_000)
        assertEquals(30 * 60_000L, largo.normalizado(0).bloqueadoHasta)
        val normal = EstadoPin(0, 1, 60_000)
        assertEquals(normal, normal.normalizado(0))
    }
}
