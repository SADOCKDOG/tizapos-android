package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.minutosPorJornada
import es.laterraza.tpv.esperaError
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FicharTest {

    private val e = Escenario()
    private val dia8 = LocalDate.of(2026, 11, 8)

    private fun ts(texto: String) = LocalDateTime.parse(texto).atZone(e.zona).toInstant().toEpochMilli()

    /** Paco, camarero con PIN 1234, dado de alta a la hora que marque el reloj. */
    private suspend fun paco(hasta: LocalDate? = null): String {
        e.sesion.abrir()
        val id = e.personal.alta("Paco", "1234", "1234", hasta = hasta)
        e.sesion.cerrar()
        return id
    }

    private suspend fun ficharA(hora: String, id: String): ResultadoFichaje {
        e.reloj.ts = ts(hora)
        return e.fichar(id, "1234")
    }

    @Test
    fun `fichar la entrada y luego la salida, sin abrir la sesión de la tablet`() = runTest {
        e.reloj.ts = ts("2026-11-08T09:00")
        val id = paco()
        val entrada = ficharA("2026-11-08T12:03", id)
        assertTrue(entrada.esEntrada)
        assertNull(entrada.salidaPendiente)
        assertEquals(dia8, entrada.tramo.jornada)
        assertEquals(ts("2026-11-08T12:03"), entrada.tramo.entrada)
        assertNull(entrada.tramo.salida)
        assertEquals(OrigenTramo.FICHADO, entrada.tramo.origen)
        assertFalse(entrada.tramo.relojSospechoso)
        assertEquals(entrada.tramo, e.estadoFichaje(id))

        val salida = ficharA("2026-11-08T18:00", id)
        assertFalse(salida.esEntrada)
        assertEquals(entrada.tramo.id, salida.tramo.id)
        assertEquals(ts("2026-11-08T18:00"), salida.tramo.salida)
        assertEquals(salida.tramo, e.tramos.tramo(entrada.tramo.id))
        assertNull(e.estadoFichaje(id))
        assertNull(e.sesionTablet.operador.value)
    }

    @Test
    fun `dos tramos en una jornada`() = runTest {
        e.reloj.ts = ts("2026-11-08T09:00")
        val id = paco()
        ficharA("2026-11-08T10:00", id)
        ficharA("2026-11-08T14:00", id)
        val tercero = ficharA("2026-11-08T17:00", id)
        assertTrue(tercero.esEntrada)
        ficharA("2026-11-08T23:00", id)
        val tramos = e.tramos.vigentes(id, dia8, dia8)
        assertEquals(2, tramos.size)
        assertEquals(mapOf(dia8 to 600L), minutosPorJornada(tramos))
    }

    @Test
    fun `un tramo de 20 00 a 02 00 es de la jornada de la entrada`() = runTest {
        e.reloj.ts = ts("2026-11-08T09:00")
        val id = paco()
        ficharA("2026-11-08T20:00", id)
        val salida = ficharA("2026-11-09T02:00", id)
        assertFalse(salida.esEntrada)
        assertEquals(dia8, salida.tramo.jornada)
        assertEquals(mapOf(dia8 to 360L), minutosPorJornada(e.tramos.vigentes(id, dia8, dia8.plusDays(1))))
    }

    @Test
    fun `con un tramo abierto de ayer abre uno nuevo y avisa de la salida pendiente`() = runTest {
        e.reloj.ts = ts("2026-11-07T09:00")
        val id = paco()
        val ayer = ficharA("2026-11-07T20:00", id)
        val hoy = ficharA("2026-11-08T12:00", id)
        assertTrue(hoy.esEntrada)
        assertEquals(dia8.minusDays(1), hoy.salidaPendiente)
        assertEquals(dia8, hoy.tramo.jornada)
        assertNull(e.tramos.tramo(ayer.tramo.id)!!.salida)
        assertEquals(hoy.tramo, e.estadoFichaje(id))
        // La siguiente cierra el de hoy; el de ayer sigue «Sin salida».
        val salida = ficharA("2026-11-08T16:00", id)
        assertEquals(hoy.tramo.id, salida.tramo.id)
        assertNull(e.tramos.tramo(ayer.tramo.id)!!.salida)
    }

    @Test
    fun `el tramo abierto de ayer no cuenta como el de la jornada en curso`() = runTest {
        e.reloj.ts = ts("2026-11-07T09:00")
        val id = paco()
        ficharA("2026-11-07T20:00", id)
        e.reloj.ts = ts("2026-11-08T07:00")
        assertNull(e.estadoFichaje(id))
    }

    @Test
    fun `PIN incorrecto queda en el Registro y bloquea tras los mismos intentos`() = runTest {
        e.reloj.ts = ts("2026-11-08T09:00")
        val id = paco()
        repeat(4) { esperaError<ErrorCuenta.PinIncorrecto> { e.fichar(id, "9999") } }
        esperaError<ErrorCuenta.PinBloqueado> { e.fichar(id, "9999") }
        esperaError<ErrorCuenta.PinBloqueado> { e.fichar(id, "1234") }
        // El bloqueo es el mismo de la tablet.
        esperaError<ErrorCuenta.PinBloqueado> { e.sesionTablet.entrar(id, "1234") }
        assertEquals(5, e.auditoria.eventos.count { it.tipo == TipoEvento.EMPLEADO_PIN_FALLIDO })
        assertTrue(e.tramos.vigentes(id, dia8, dia8).isEmpty())
    }

    @Test
    fun `el encargado no ficha, ni el genérico Camarero`() = runTest {
        e.almacenPin.pin = "4321"
        val err = esperaError<ErrorCuenta.TransicionInvalida> { e.fichar(SesionEncargado.ENCARGADO_ID, "4321") }
        assertEquals("El encargado no ficha", err.message)
        esperaError<ErrorCuenta.NoEncontrado> { e.fichar(SesionEncargado.CAMARERO_ID, "1234") }
        assertTrue(e.tramos.vigentes(null, LocalDate.of(2000, 1, 1), LocalDate.of(3000, 1, 1)).isEmpty())
    }

    @Test
    fun `fuera de su vigencia no ficha`() = runTest {
        e.reloj.ts = ts("2026-11-08T09:00")
        val id = paco(hasta = dia8)
        e.reloj.ts = ts("2026-11-09T06:00")
        esperaError<ErrorCuenta.NoEncontrado> { e.fichar(id, "1234") }
        assertTrue(e.tramos.vigentes(id, dia8, dia8.plusDays(1)).isEmpty())
    }

    @Test
    fun `reloj sospechoso si la hora es anterior a la última venta menos el margen`() = runTest {
        e.reloj.ts = ts("2026-11-08T09:00")
        val id = paco()
        e.ventas.ultima = ts("2026-11-08T12:00")
        assertFalse(ficharA("2026-11-08T11:59", id).tramo.relojSospechoso)
        ficharA("2026-11-08T11:59:30", id)
        assertTrue(ficharA("2026-11-08T11:57", id).tramo.relojSospechoso)
    }

    @Test
    fun `reloj sospechoso si la hora es anterior al último tramo menos el margen`() = runTest {
        e.reloj.ts = ts("2026-11-08T09:00")
        val id = paco()
        ficharA("2026-11-08T12:00", id)
        ficharA("2026-11-08T13:00", id)
        assertTrue(ficharA("2026-11-08T12:30", id).tramo.relojSospechoso)
    }

    @Test
    fun `una salida anterior a la entrada se guarda con el aviso de reloj`() = runTest {
        e.reloj.ts = ts("2026-11-08T09:00")
        val id = paco()
        val entrada = ficharA("2026-11-08T12:00", id)
        val salida = ficharA("2026-11-08T11:59:30", id)
        assertFalse(salida.esEntrada)
        assertEquals(entrada.tramo.id, salida.tramo.id)
        assertEquals(ts("2026-11-08T11:59:30"), salida.tramo.salida)
        assertTrue(salida.tramo.relojSospechoso)
        assertTrue(e.tramos.tramo(entrada.tramo.id)!!.relojSospechoso)
        assertEquals(0L, salida.tramo.minutos())
    }

    @Test
    fun `en el Registro quedan la entrada y la salida fichadas`() = runTest {
        e.reloj.ts = ts("2026-11-08T09:00")
        val id = paco()
        val t = ficharA("2026-11-08T12:00", id).tramo
        ficharA("2026-11-08T16:00", id)
        val eventos = e.auditoria.eventos.filter { it.tipoEntidad == TipoEntidad.TRAMO }
        assertEquals(listOf(TipoEvento.FICHAJE_ENTRADA, TipoEvento.FICHAJE_SALIDA), eventos.map { it.tipo })
        eventos.forEach {
            assertEquals(id, it.empleadoId)
            assertEquals("core", it.dispositivoId)
            assertEquals(t.id, it.entidadId)
            assertEquals("Paco", it.datos["nombre"])
            assertEquals("2026-11-08", it.datos["jornada"])
        }
    }
}
