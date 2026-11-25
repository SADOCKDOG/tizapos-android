package es.laterraza.tpv.domain.copias

import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CopiasTest {
    private val madrid = ZoneId.of("Europe/Madrid")

    private fun ms(año: Int, mes: Int, dia: Int, hora: Int, min: Int, zona: ZoneId = madrid): Long =
        ZonedDateTime.of(año, mes, dia, hora, min, 0, 0, zona).toInstant().toEpochMilli()

    @Test
    fun `el nombre lleva la fecha y la hora de Madrid`() {
        assertEquals("laterraza-copia-2026-11-25-1330.ltcopia", nombreCopia(ms(2026, 11, 25, 13, 30)))
    }

    @Test
    fun `las 00_30 de Madrid cuentan en el dia de Madrid y no en el de UTC`() {
        val ts = ms(2026, 10, 31, 23, 30, ZoneOffset.UTC)
        assertEquals("laterraza-copia-2026-11-01-0030.ltcopia", nombreCopia(ts))
    }

    @Test
    fun `sin copia no hay dias`() {
        assertNull(diasSinCopia(null, ms(2026, 11, 25, 12, 0)))
    }

    @Test
    fun `una copia de hoy son 0 dias`() {
        assertEquals(0, diasSinCopia(ms(2026, 11, 25, 8, 0), ms(2026, 11, 25, 23, 59)))
    }

    @Test
    fun `ayer a las 23_59 y ahora las 00_01 es 1 dia`() {
        assertEquals(1, diasSinCopia(ms(2026, 11, 24, 23, 59), ms(2026, 11, 25, 0, 1)))
    }

    @Test
    fun `hace 8 dias son 8`() {
        assertEquals(8, diasSinCopia(ms(2026, 11, 17, 10, 0), ms(2026, 11, 25, 9, 0)))
    }

    @Test
    fun `a traves del cambio de hora de octubre siguen siendo dias naturales`() {
        // El 25/10/2026 dura 25 horas en Madrid.
        assertEquals(2, diasSinCopia(ms(2026, 10, 24, 23, 30), ms(2026, 10, 26, 0, 30)))
        assertEquals(1, diasSinCopia(ms(2026, 10, 25, 0, 30), ms(2026, 10, 26, 0, 10)))
    }

    @Test
    fun `el aviso salta sin copia o pasados mas de 7 dias`() {
        assertTrue(necesitaAviso(null))
        assertFalse(necesitaAviso(7))
        assertTrue(necesitaAviso(8))
        assertFalse(necesitaAviso(6))
    }

    @Test
    fun `la contrasena corta se rechaza`() {
        assertEquals(ErrorContrasena.CORTA, validarContrasena("1234567", "1234567"))
    }

    @Test
    fun `las contrasenas distintas no coinciden`() {
        assertEquals(ErrorContrasena.NO_COINCIDEN, validarContrasena("12345678", "12345679"))
    }

    @Test
    fun `la contrasena con tildes y enes vale y cuenta caracteres`() {
        assertNull(validarContrasena("año pañuelo", "año pañuelo"))
        assertNull(validarContrasena("ñ ñ ñ ñ ", "ñ ñ ñ ñ "))
        // 3 caracteres que ocupan 6 bytes: sigue siendo corta.
        assertEquals(ErrorContrasena.CORTA, validarContrasena("ñññ", "ñññ"))
    }

    @Test
    fun `la cabecera se escribe y se lee`() {
        val bytes = cabeceraCopia(17)
        assertArrayEquals("LTCOPIA;formato=1;esquema=17\n".toByteArray(Charsets.US_ASCII), bytes)
        val con = bytes + byteArrayOf(0, 1, 2, -1, 10)
        assertEquals(CabeceraCopia(1, 17), leerCabecera(con))
    }

    @Test
    fun `una cabecera ajena o incompleta no se lee`() {
        assertNull(leerCabecera("SQLite format 3".toByteArray(Charsets.US_ASCII)))
        assertNull(leerCabecera("LTCOPIA;formato=1;esquema=17".toByteArray(Charsets.US_ASCII)))
        assertNull(leerCabecera("LTCOPIA;formato=1\n".toByteArray(Charsets.US_ASCII)))
        assertNull(leerCabecera("LTCOPIA;formato=x;esquema=17\n".toByteArray(Charsets.US_ASCII)))
    }
}
