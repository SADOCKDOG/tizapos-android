package es.laterraza.tpv.domain.apagado

import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApagadoTest {
    private val madrid = ZoneId.of("Europe/Madrid")

    private fun ms(dia: Int, hora: Int, min: Int, seg: Int = 0, zona: ZoneId = madrid): Long =
        ZonedDateTime.of(2026, 11, dia, hora, min, seg, 0, zona).toInstant().toEpochMilli()

    // Banda de batería

    @Test
    fun `desenchufada con la caja abierta dice cuanta bateria queda`() {
        assertEquals(
            "Caja desenchufada · batería 82 %",
            avisoBateria(EstadoBateria(82, false), cajaAbierta = true),
        )
    }

    @Test
    fun `con el 30 por ciento todavia no es bateria baja`() {
        assertEquals(
            "Caja desenchufada · batería 30 %",
            avisoBateria(EstadoBateria(30, false), cajaAbierta = true),
        )
    }

    @Test
    fun `por debajo del 30 por ciento pide enchufar ya`() {
        assertEquals(
            "Batería baja: 29 %. Enchufa la caja ya",
            avisoBateria(EstadoBateria(29, false), cajaAbierta = true),
        )
        assertEquals(
            "Batería baja: 0 %. Enchufa la caja ya",
            avisoBateria(EstadoBateria(0, false), cajaAbierta = true),
        )
    }

    @Test
    fun `enchufada no hay banda aunque quede poca bateria`() {
        assertNull(avisoBateria(EstadoBateria(82, true), cajaAbierta = true))
        assertNull(avisoBateria(EstadoBateria(5, true), cajaAbierta = true))
    }

    @Test
    fun `con la caja cerrada no hay banda`() {
        assertNull(avisoBateria(EstadoBateria(82, false), cajaAbierta = false))
        assertNull(avisoBateria(EstadoBateria(5, false), cajaAbierta = false))
    }

    @Test
    fun `sin dato de bateria no hay banda`() {
        assertNull(avisoBateria(null, cajaAbierta = true))
    }

    // Cuándo se apunta el apagado

    @Test
    fun `sin senal anterior no se apunta nada`() {
        assertNull(apagonDesde(null, arranqueActual = 4, encendida = ms(25, 23, 30)))
    }

    @Test
    fun `sin reinicio no se apunta aunque pasen horas`() {
        val senal = Senal(ms(25, 15, 0), arranque = 4)

        assertNull(apagonDesde(senal, arranqueActual = 4, encendida = ms(25, 23, 30)))
        assertNull(apagonDesde(senal, arranqueActual = 4, encendida = ms(25, 9, 0)))
    }

    @Test
    fun `sin numero de arranque no se apunta`() {
        val senal = Senal(ms(25, 23, 0), arranque = 4)

        assertNull(apagonDesde(senal, arranqueActual = null, encendida = ms(25, 23, 30)))
    }

    @Test
    fun `un reinicio de 4 minutos y 59 segundos no se apunta`() {
        val senal = Senal(ms(25, 23, 0), arranque = 4)

        assertNull(apagonDesde(senal, arranqueActual = 5, encendida = ms(25, 23, 4, 59)))
    }

    @Test
    fun `un reinicio de 5 minutos exactos se apunta`() {
        val senal = Senal(ms(25, 23, 0), arranque = 4)
        val encendida = ms(25, 23, 5)

        val apagon = apagonDesde(senal, arranqueActual = 5, encendida = encendida)

        assertEquals(Apagon(senal.ts, encendida), apagon)
        assertFalse(apagon!!.horaDudosa)
    }

    @Test
    fun `encendida antes de la ultima senal se apunta con la hora dudosa`() {
        val senal = Senal(ms(25, 23, 0), arranque = 4)
        val encendida = ms(25, 22, 59, 59)

        val apagon = apagonDesde(senal, arranqueActual = 5, encendida = encendida)

        assertEquals(Apagon(senal.ts, encendida), apagon)
        assertTrue(apagon!!.horaDudosa)
    }

    @Test
    fun `un numero de arranque menor que el guardado cuenta como reinicio`() {
        // Una tablet restaurada vuelve a contar los arranques desde el principio.
        val senal = Senal(ms(25, 23, 0), arranque = 40)
        val encendida = ms(25, 23, 30)

        assertEquals(Apagon(senal.ts, encendida), apagonDesde(senal, arranqueActual = 1, encendida = encendida))
    }

    // Texto del Registro

    @Test
    fun `el mismo dia solo dice las horas`() {
        assertEquals(
            "Caja apagada. Última señal 23:00 · encendida 23:30",
            textoApagon(Apagon(ms(25, 23, 0), ms(25, 23, 30)), madrid),
        )
    }

    @Test
    fun `en dias distintos dice tambien las fechas`() {
        assertEquals(
            "Caja apagada. Última señal 25/11 23:00 · encendida 26/11 08:00",
            textoApagon(Apagon(ms(25, 23, 0), ms(26, 8, 0)), madrid),
        )
    }

    @Test
    fun `los dias se cuentan en la hora de Madrid y no en la de UTC`() {
        // El mismo día en UTC; en Madrid, el 25 a la 01:30 y el 26 a las 00:30.
        val apagon = Apagon(
            ultimaSenal = ms(25, 0, 30, zona = ZoneOffset.UTC),
            encendida = ms(25, 23, 30, zona = ZoneOffset.UTC),
        )

        assertEquals(
            "Caja apagada. Última señal 25/11 01:30 · encendida 26/11 00:30",
            textoApagon(apagon, madrid),
        )
    }

    @Test
    fun `con la hora dudosa no se dan horas`() {
        assertEquals(
            "Caja apagada (la hora de la tablet no cuadra)",
            textoApagon(Apagon(ms(25, 23, 0), ms(25, 22, 59, 59)), madrid),
        )
    }
}
