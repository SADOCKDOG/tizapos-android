package es.laterraza.tpv.data.sistema

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class RelojDelSistemaTest {

    private fun relojEn(instante: String) =
        RelojDelSistema(RelojDelSistema.ZONA_BAR, java.time.Clock.fixed(Instant.parse(instante), ZoneOffset.UTC))

    private fun ms(instante: String) = Instant.parse(instante).toEpochMilli()

    @Test
    fun `la hora es la del reloj en milisegundos`() {
        assertEquals(ms("2026-10-09T18:00:00Z"), relojEn("2026-10-09T18:00:00Z").ahora())
    }

    @Test
    fun `el día empieza a medianoche de Madrid, no de UTC`() {
        // 23:30 UTC del 9 es la 1:30 del 10 en Madrid (verano, UTC+2).
        val reloj = relojEn("2026-10-09T23:30:00Z")
        assertEquals(ms("2026-10-09T22:00:00Z"), reloj.inicioDelDia(reloj.ahora()))
    }

    @Test
    fun `el día del cambio de hora también empieza a medianoche`() {
        // El 25 de octubre de 2026 se atrasa la hora; la medianoche aún es UTC+2.
        val reloj = relojEn("2026-10-25T12:00:00Z")
        assertEquals(ms("2026-10-24T22:00:00Z"), reloj.inicioDelDia(reloj.ahora()))
    }
}
