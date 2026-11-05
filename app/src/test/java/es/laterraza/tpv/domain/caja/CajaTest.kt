package es.laterraza.tpv.domain.caja

import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

private val madrid = ZoneId.of("Europe/Madrid")
private fun ts(fecha: String, hora: String) = LocalDateTime.parse("${fecha}T$hora").atZone(madrid).toInstant().toEpochMilli()

class CajaTest {
    @Test fun `la madrugada cuenta en el día anterior`() =
        assertEquals(LocalDate.parse("2026-11-04"), jornadaDe(ts("2026-11-05", "02:00"), LocalTime.of(6, 0), madrid))

    @Test fun `desde la hora de inicio es el mismo día`() =
        assertEquals(LocalDate.parse("2026-11-05"), jornadaDe(ts("2026-11-05", "06:00"), LocalTime.of(6, 0), madrid))

    @Test fun `el cambio de hora de octubre no mueve la jornada`() =
        assertEquals(LocalDate.parse("2026-10-24"), jornadaDe(ts("2026-10-25", "02:30"), LocalTime.of(6, 0), madrid))

    @Test fun `hora mal escrita usa las 6`() = assertEquals(LocalTime.of(6, 0), leerHora("25:99"))

    @Test fun `hora nula usa las 6`() = assertEquals(LocalTime.of(6, 0), leerHora(null))

    @Test fun `hora válida se lee`() = assertEquals(LocalTime.of(5, 30), leerHora("05:30"))

    @Test fun `esperado suma fondo ventas y entradas y resta salidas`() {
        val a = Arqueo(Cents(15000), Cents(32050), Cents(2000), Cents(5000))
        assertEquals(Cents(44050), a.esperado)
        assertEquals(Cents(-550), a.descuadre(Cents(43500)))
        assertEquals(Cents(0), a.descuadre(Cents(44050)))
    }

    @Test fun `retirada deja el fondo fijo`() =
        assertEquals(Cents(29400), Arqueo(Cents(15000), Cents(29400), Cents(0), Cents(0)).retirada(Cents(44400), Cents(15000)))

    @Test fun `retirada nunca negativa`() =
        assertEquals(Cents(0), Arqueo(Cents(15000), Cents(0), Cents(0), Cents(0)).retirada(Cents(10000), Cents(15000)))

    @Test fun `recuento por piezas suma`() = assertEquals(
        Cents(7385),
        Recuento.dePiezas(mapOf(5000L to 1, 2000L to 1, 200L to 1, 100L to 1, 50L to 1, 20L to 1, 10L to 1, 5L to 1)).total,
    )

    @Test fun `recuento descarta las denominaciones a cero`() =
        assertEquals(mapOf(100L to 2), Recuento.dePiezas(mapOf(100L to 2, 50L to 0)).porDenominacion)

    @Test fun `recuento por total no tiene piezas`() {
        val r = Recuento.deTotal(Cents(1234))
        assertNull(r.porDenominacion)
        assertEquals(Cents(1234), r.total)
    }

    @Test fun `recuento rechaza denominaciones raras`() {
        assertThrows(IllegalArgumentException::class.java) { Recuento.dePiezas(mapOf(300L to 1)) }
    }

    @Test fun `recuento rechaza piezas negativas`() {
        assertThrows(IllegalArgumentException::class.java) { Recuento.dePiezas(mapOf(100L to -1)) }
    }

    @Test fun `recuento rechaza total negativo`() {
        assertThrows(IllegalArgumentException::class.java) { Recuento.deTotal(Cents(-1)) }
    }

    @Test fun `numero de Z con cuatro cifras`() = assertEquals("Z-0007", numeroZ(7))

    @Test fun `los motivos otros piden nota`() {
        assertTrue(MotivoMovimiento.OTRA_ENTRADA.pideNota)
        assertTrue(MotivoMovimiento.OTRA_SALIDA.pideNota)
        assertTrue(MotivoDescuadre.OTRO.pideNota)
        assertFalse(MotivoMovimiento.CAMBIO.pideNota)
    }

    @Test fun `cada motivo tiene su tipo`() {
        assertEquals(3, MotivoMovimiento.entries.count { it.tipo == TipoMovimiento.ENTRADA })
        assertEquals(3, MotivoMovimiento.entries.count { it.tipo == TipoMovimiento.SALIDA })
    }

    @Test fun `las denominaciones son las quince`() = assertEquals(15, DENOMINACIONES.size)

    @Test fun `mensaje de otra jornada lleva el día`() = assertEquals(
        "Hay una caja sin cerrar del día 4: ciérrala antes",
        ErrorCaja.CajaDeOtraJornada(LocalDate.parse("2026-11-04")).message,
    )

    @Test fun `mensajes de los errores`() {
        assertEquals("La caja está cerrada: ábrela para cobrar", ErrorCaja.CajaCerrada().message)
        assertEquals("La caja ya está abierta", ErrorCaja.YaAbierta().message)
        assertEquals("Elige un motivo", ErrorCaja.MotivoNecesario().message)
        assertEquals("Escribe una nota", ErrorCaja.NotaNecesaria().message)
        assertEquals("Escribe un importe mayor que cero", ErrorCaja.ImporteNoValido().message)
    }
}
