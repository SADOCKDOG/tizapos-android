package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.ErrorTramo
import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.Tramo
import es.laterraza.tpv.domain.personal.minutosPorJornada
import es.laterraza.tpv.esperaError
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CorreccionesTramoTest {

    private val e = Escenario()
    private val dia8 = LocalDate.of(2026, 11, 8)

    private fun ts(texto: String) = LocalDateTime.parse(texto).atZone(e.zona).toInstant().toEpochMilli()

    /** Paco fichó de 12:00 a 16:00 el día 8; son las 20:00 y el encargado tiene Gestión abierta. */
    private suspend fun prepara(): Pair<String, Tramo> {
        e.reloj.ts = ts("2026-11-08T09:00")
        e.sesion.abrir()
        val id = e.personal.alta("Paco", "1234", "1234")
        e.sesion.cerrar()
        e.reloj.ts = ts("2026-11-08T12:00")
        val t = e.fichar(id, "1234").tramo
        e.reloj.ts = ts("2026-11-08T16:00")
        e.fichar(id, "1234")
        e.reloj.ts = ts("2026-11-08T20:00")
        e.sesion.abrir()
        return id to e.tramos.tramo(t.id)!!
    }

    private fun eventosTramo() = e.auditoria.eventos.filter { it.tipo.startsWith("WORK_PERIOD_") }

    @Test
    fun `corregir crea una versión nueva y deja la anterior sustituida`() = runTest {
        val (id, t) = prepara()
        val nuevoId = e.corregirTramo(t.id, ts("2026-11-08T12:30"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRA_HORA, null)
        val nuevo = e.tramos.tramo(nuevoId)!!
        assertEquals(t.id, nuevo.sustituyeA)
        assertFalse(nuevo.sustituido)
        assertEquals(ts("2026-11-08T12:30"), nuevo.entrada)
        assertEquals(ts("2026-11-08T16:00"), nuevo.salida)
        assertEquals(dia8, nuevo.jornada)
        assertEquals(OrigenTramo.FICHADO, nuevo.origen)
        assertEquals(EstadoTramo.VIGENTE, nuevo.estado)
        assertEquals(MotivoCorreccion.OTRA_HORA, nuevo.motivo)
        assertEquals(SesionEncargado.ENCARGADO_ID, nuevo.corregidoPor)
        assertEquals(ts("2026-11-08T20:00"), nuevo.corregidoTs)
        assertTrue(e.tramos.tramo(t.id)!!.sustituido)
        assertEquals(listOf(nuevoId), e.tramos.vigentes(id, dia8, dia8).map { it.id })
        assertEquals(listOf(nuevoId), e.consultarTramos.observar(id, dia8, dia8).first().map { it.id })
    }

    @Test
    fun `poner la salida que falta`() = runTest {
        val (id, _) = prepara()
        e.reloj.ts = ts("2026-11-08T17:00")
        val abierto = e.fichar(id, "1234").tramo
        e.reloj.ts = ts("2026-11-09T12:00")
        e.sesion.abrir()
        val nuevoId = e.corregirTramo(abierto.id, abierto.entrada, ts("2026-11-08T23:00"), MotivoCorreccion.OLVIDO, null)
        assertEquals(ts("2026-11-08T23:00"), e.tramos.tramo(nuevoId)!!.salida)
        assertNull(e.tramos.abierto(id))
    }

    @Test
    fun `el historial va de la original a la vigente`() = runTest {
        val (_, t) = prepara()
        val v2 = e.corregirTramo(t.id, ts("2026-11-08T12:30"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRA_HORA, null)
        val v3 = e.corregirTramo(v2, ts("2026-11-08T12:30"), ts("2026-11-08T15:45"), MotivoCorreccion.OTRO, "Lo dijo él")
        assertEquals(listOf(t.id, v2, v3), e.consultarTramos.historial(t.id).map { it.id })
        assertEquals(listOf(t.id, v2, v3), e.consultarTramos.historial(v3).map { it.id })
        assertEquals("Lo dijo él", e.tramos.tramo(v3)!!.nota)
    }

    @Test
    fun `una versión ya sustituida no se vuelve a corregir ni a anular`() = runTest {
        val (id, t) = prepara()
        e.corregirTramo(t.id, ts("2026-11-08T12:30"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRA_HORA, null)
        val err = esperaError<ErrorCuenta.TransicionInvalida> {
            e.corregirTramo(t.id, ts("2026-11-08T12:15"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRA_HORA, null)
        }
        assertEquals("Ese fichaje ya se ha cambiado: vuelve a abrirlo para ver cómo está", err.message)
        esperaError<ErrorCuenta.TransicionInvalida> { e.anularTramo(t.id, MotivoCorreccion.ERROR, null) }
        assertEquals(1, e.tramos.vigentes(id, dia8, dia8).size)
        assertEquals(1, eventosTramo().size)
    }

    @Test
    fun `anular crea una versión anulada que no suma`() = runTest {
        val (id, t) = prepara()
        val nuevoId = e.anularTramo(t.id, MotivoCorreccion.ERROR, null)
        val nuevo = e.tramos.tramo(nuevoId)!!
        assertEquals(EstadoTramo.ANULADO, nuevo.estado)
        assertEquals(t.id, nuevo.sustituyeA)
        assertEquals(t.entrada, nuevo.entrada)
        assertEquals(t.salida, nuevo.salida)
        assertTrue(e.tramos.tramo(t.id)!!.sustituido)
        assertTrue(minutosPorJornada(e.tramos.vigentes(id, dia8, dia8)).isEmpty())
        val otra = esperaError<ErrorCuenta.TransicionInvalida> { e.anularTramo(nuevoId, MotivoCorreccion.ERROR, null) }
        assertEquals("Ese fichaje está anulado", otra.message)
    }

    @Test
    fun `anular un tramo abierto lo deja sin abrir`() = runTest {
        val (id, _) = prepara()
        val abierto = e.fichar(id, "1234").tramo
        e.anularTramo(abierto.id, MotivoCorreccion.ERROR, null)
        assertNull(e.tramos.abierto(id))
        assertNull(e.estadoFichaje(id))
    }

    @Test
    fun `añadir crea un tramo marcado como añadido`() = runTest {
        val (id, _) = prepara()
        val nuevoId = e.anadirTramo(id, ts("2026-11-08T17:00"), ts("2026-11-08T19:00"), MotivoCorreccion.OLVIDO, null)
        val nuevo = e.tramos.tramo(nuevoId)!!
        assertEquals(OrigenTramo.ANADIDO, nuevo.origen)
        assertEquals(id, nuevo.empleadoId)
        assertEquals(dia8, nuevo.jornada)
        assertNull(nuevo.sustituyeA)
        assertEquals(MotivoCorreccion.OLVIDO, nuevo.motivo)
        assertEquals(SesionEncargado.ENCARGADO_ID, nuevo.corregidoPor)
        assertEquals(mapOf(dia8 to 360L), minutosPorJornada(e.tramos.vigentes(id, dia8, dia8)))
    }

    @Test
    fun `al encargado y a quien no existe no se les añade`() = runTest {
        prepara()
        esperaError<ErrorCuenta.TransicionInvalida> {
            e.anadirTramo(SesionEncargado.ENCARGADO_ID, ts("2026-11-08T17:00"), ts("2026-11-08T19:00"), MotivoCorreccion.OLVIDO, null)
        }
        esperaError<ErrorCuenta.NoEncontrado> {
            e.anadirTramo("emp-nadie", ts("2026-11-08T17:00"), ts("2026-11-08T19:00"), MotivoCorreccion.OLVIDO, null)
        }
        esperaError<ErrorCuenta.NoEncontrado> { e.corregirTramo("tramo-nada", 0, null, MotivoCorreccion.OLVIDO, null) }
    }

    @Test
    fun `con Otro la nota es obligatoria`() = runTest {
        val (id, t) = prepara()
        listOf(null, "   ").forEach { nota ->
            val err = esperaError<ErrorCuenta.DatosNoValidos> {
                e.corregirTramo(t.id, ts("2026-11-08T12:30"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRO, nota)
            }
            assertEquals("nota", err.errores.single().campo)
            assertEquals(ErrorTramo.MotivoSinNota.mensaje, err.errores.single().texto)
            esperaError<ErrorCuenta.DatosNoValidos> { e.anularTramo(t.id, MotivoCorreccion.OTRO, nota) }
            esperaError<ErrorCuenta.DatosNoValidos> {
                e.anadirTramo(id, ts("2026-11-08T17:00"), ts("2026-11-08T19:00"), MotivoCorreccion.OTRO, nota)
            }
        }
        val nuevoId = e.anularTramo(t.id, MotivoCorreccion.OTRO, "  Fichó Ana con su nombre  ")
        assertEquals("Fichó Ana con su nombre", e.tramos.tramo(nuevoId)!!.nota)
    }

    @Test
    fun `se rechazan los solapes, las horas futuras y una salida anterior a la entrada`() = runTest {
        val (id, t) = prepara()
        val solape = esperaError<ErrorCuenta.DatosNoValidos> {
            e.anadirTramo(id, ts("2026-11-08T15:00"), ts("2026-11-08T17:00"), MotivoCorreccion.OLVIDO, null)
        }
        assertEquals(ErrorTramo.Solape(t.id).mensaje, solape.errores.single().texto)
        val futura = esperaError<ErrorCuenta.DatosNoValidos> {
            e.anadirTramo(id, ts("2026-11-08T19:00"), ts("2026-11-08T21:00"), MotivoCorreccion.OLVIDO, null)
        }
        assertEquals(ErrorTramo.HoraFutura.mensaje, futura.errores.single().texto)
        assertEquals("salida", futura.errores.single().campo)
        val alReves = esperaError<ErrorCuenta.DatosNoValidos> {
            e.corregirTramo(t.id, ts("2026-11-08T16:00"), ts("2026-11-08T12:00"), MotivoCorreccion.OTRA_HORA, null)
        }
        assertEquals(ErrorTramo.SalidaAntesDeEntrada.mensaje, alReves.errores.single().texto)
        assertEquals("salida", alReves.errores.single().campo)
        assertEquals(listOf(t.id), e.tramos.vigentes(id, dia8, dia8).map { it.id })
        assertTrue(eventosTramo().isEmpty())
    }

    @Test
    fun `un tramo sin salida de otra jornada no ocupa hasta ahora`() = runTest {
        val (id, _) = prepara()
        e.reloj.ts = ts("2026-11-08T21:00")
        e.fichar(id, "1234") // se queda sin salida
        e.reloj.ts = ts("2026-11-09T20:00")
        e.sesion.abrir()
        val nuevoId = e.anadirTramo(id, ts("2026-11-09T12:00"), ts("2026-11-09T16:00"), MotivoCorreccion.OLVIDO, null)
        assertEquals(listOf(nuevoId), e.tramos.vigentes(id, dia8.plusDays(1), dia8.plusDays(1)).map { it.id })
        // El de ayer sigue sin salida.
        assertEquals(dia8, e.tramos.abierto(id)!!.jornada)
    }

    @Test
    fun `solo el encargado corrige, anula o añade`() = runTest {
        val (id, t) = prepara()
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> {
            e.corregirTramo(t.id, ts("2026-11-08T12:30"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRA_HORA, null)
        }
        esperaError<ErrorCuenta.SinPermiso> { e.anularTramo(t.id, MotivoCorreccion.ERROR, null) }
        esperaError<ErrorCuenta.SinPermiso> {
            e.anadirTramo(id, ts("2026-11-08T17:00"), ts("2026-11-08T19:00"), MotivoCorreccion.OLVIDO, null)
        }
        assertFalse(e.tramos.tramo(t.id)!!.sustituido)
        assertTrue(eventosTramo().isEmpty())
    }

    @Test
    fun `en el Registro quedan la corrección, la anulación y el añadido con el antes y el después`() = runTest {
        val (id, t) = prepara()
        val v2 = e.corregirTramo(t.id, ts("2026-11-08T12:30"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRA_HORA, null)
        val v3 = e.anularTramo(v2, MotivoCorreccion.OTRO, "Era de Ana")
        val nuevo = e.anadirTramo(id, ts("2026-11-08T17:00"), ts("2026-11-08T19:00"), MotivoCorreccion.OLVIDO, null)
        val ev = eventosTramo()
        assertEquals(listOf(TipoEvento.TRAMO_CORREGIDO, TipoEvento.TRAMO_ANULADO, TipoEvento.TRAMO_ANADIDO), ev.map { it.tipo })
        assertEquals(listOf(v2, v3, nuevo), ev.map { it.entidadId })
        ev.forEach {
            assertEquals(TipoEntidad.TRAMO, it.tipoEntidad)
            assertEquals(SesionEncargado.ENCARGADO_ID, it.empleadoId)
            assertEquals("Paco", it.datos["nombre"])
            assertEquals(id, it.datos["empleadoId"])
        }
        assertEquals("08/11 12:00–16:00", ev[0].datos["antes"])
        assertEquals("08/11 12:30–16:00", ev[0].datos["despues"])
        assertEquals(MotivoCorreccion.OTRA_HORA.name, ev[0].motivo)
        assertEquals(t.id, ev[0].datos["anteriorId"])
        assertEquals("08/11 12:30–16:00", ev[1].datos["antes"])
        assertEquals("Anulado", ev[1].datos["despues"])
        assertEquals(MotivoCorreccion.OTRO.name, ev[1].motivo)
        assertEquals("Era de Ana", ev[1].datos["nota"])
        assertNull(ev[2].datos["antes"])
        assertEquals("08/11 17:00–19:00", ev[2].datos["despues"])
        assertEquals(MotivoCorreccion.OLVIDO.name, ev[2].motivo)
    }
}
