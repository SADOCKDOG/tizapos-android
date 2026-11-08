package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.CrearInvitacion
import es.laterraza.tpv.application.lan.ErrorLan
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.esperaError
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VigenciaTest {

    private val e = Escenario()
    private val dia8 = LocalDate.of(2026, 11, 8)

    private fun ts(texto: String) = LocalDateTime.parse(texto).atZone(e.zona).toInstant().toEpochMilli()

    private suspend fun alta(nombre: String, desde: LocalDate = dia8, hasta: LocalDate? = null): String {
        e.sesion.abrir()
        return e.personal.alta(nombre, "1234", "1234", desde, hasta).also { e.sesion.cerrar() }
    }

    private fun eventosVigencia() = e.auditoria.eventos.filter { it.tipo == TipoEvento.EMPLEADO_VIGENCIA }

    @Test
    fun `activos y quienes pueden fichar excluyen a los vencidos y a los que aún no han empezado`() = runTest {
        e.reloj.ts = ts("2026-11-08T12:00")
        alta("Ana")
        alta("Bea", desde = dia8.plusDays(1))
        alta("Carla", desde = dia8.minusDays(7), hasta = dia8.minusDays(1))
        alta("Dani", desde = dia8.minusDays(7), hasta = dia8)
        assertEquals(listOf("Ana", "Dani", "Encargado"), e.personal.consultar.activos().map { it.nombre })
        assertEquals(listOf("Ana", "Dani"), e.personal.consultar.puedenFichar().map { it.nombre })
        e.reloj.ts = ts("2026-11-09T12:00")
        assertEquals(listOf("Ana", "Bea"), e.personal.consultar.puedenFichar().map { it.nombre })
    }

    @Test
    fun `por defecto la vigencia empieza en la jornada en curso y es indefinida`() = runTest {
        e.reloj.ts = ts("2026-11-09T03:00")
        e.sesion.abrir()
        val id = e.personal.alta("Ana", "1234", "1234")
        val ana = e.empleados.empleado(id)!!
        assertEquals(dia8, ana.validoDesde)
        assertNull(ana.validoHasta)
        assertTrue(eventosVigencia().isEmpty())
    }

    @Test
    fun `el alta con Hasta deja la vigencia en el Registro`() = runTest {
        e.reloj.ts = ts("2026-11-08T12:00")
        val id = alta("Ana", hasta = dia8.plusDays(2))
        val ev = eventosVigencia().single()
        assertEquals(TipoEntidad.EMPLEADO, ev.tipoEntidad)
        assertEquals(id, ev.entidadId)
        assertEquals("Ana", ev.datos["nombre"])
        assertNull(ev.datos["antes"])
        assertEquals("Desde el 08/11/2026 · Hasta el 10/11/2026", ev.datos["despues"])
    }

    @Test
    fun `Hasta no puede ser anterior a Desde`() = runTest {
        e.reloj.ts = ts("2026-11-08T12:00")
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.DatosNoValidos> { e.personal.alta("Ana", "1234", "1234", dia8, dia8.minusDays(1)) }
        assertEquals("hasta", err.errores.single().campo)
        assertEquals("«Hasta» no puede ser anterior a «Desde»", err.errores.single().texto)
        val id = e.personal.alta("Ana", "1234", "1234")
        esperaError<ErrorCuenta.DatosNoValidos> { e.personal.cambiarVigencia(id, dia8, dia8.minusDays(1)) }
    }

    @Test
    fun `cambiar la vigencia la guarda y deja el antes y el después`() = runTest {
        e.reloj.ts = ts("2026-11-08T12:00")
        val id = alta("Ana")
        e.sesion.abrir()
        e.personal.cambiarVigencia(id, dia8, dia8.plusDays(4))
        assertEquals(dia8.plusDays(4), e.empleados.empleado(id)!!.validoHasta)
        e.personal.cambiarVigencia(id, dia8, dia8.plusDays(4)) // sin cambios: no anota nada
        e.personal.cambiarVigencia(id, dia8.plusDays(1), null)
        val ev = eventosVigencia()
        assertEquals(2, ev.size)
        assertEquals("Desde el 08/11/2026 · Indefinido", ev[0].datos["antes"])
        assertEquals("Desde el 08/11/2026 · Hasta el 12/11/2026", ev[0].datos["despues"])
        assertEquals("Desde el 09/11/2026 · Indefinido", ev[1].datos["despues"])
        assertEquals(SesionEncargado.ENCARGADO_ID, ev[0].empleadoId)
    }

    @Test
    fun `la vigencia la cambia solo el encargado y no la suya`() = runTest {
        e.reloj.ts = ts("2026-11-08T12:00")
        val id = alta("Ana")
        esperaError<ErrorCuenta.SinPermiso> { e.personal.cambiarVigencia(id, dia8, dia8) }
        e.sesion.abrir()
        val err = esperaError<ErrorCuenta.TransicionInvalida> { e.personal.cambiarVigencia(SesionEncargado.ENCARGADO_ID, dia8, dia8) }
        assertEquals("El encargado no tiene fechas de vigencia", err.message)
        esperaError<ErrorCuenta.NoEncontrado> { e.personal.cambiarVigencia(SesionEncargado.CAMARERO_ID, dia8, dia8) }
    }

    @Test
    fun `el encargado no tiene vigencia aunque el reloj vaya antes de su Desde`() = runTest {
        val encargado = e.empleados.empleado(SesionEncargado.ENCARGADO_ID)!!
        e.empleados.actualizar(encargado.copy(validoDesde = dia8))
        e.almacenPin.pin = "4321"
        e.reloj.ts = ts("2026-01-01T12:00")
        assertEquals(listOf("Encargado"), e.personal.consultar.activos().map { it.nombre })
        assertEquals(SesionEncargado.ENCARGADO_ID, e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "4321").empleadoId)
        e.sesionTablet.comprobar()
        assertNotNull(e.sesionTablet.operador.value)
    }

    @Test
    fun `a las 03 00 del día 9 quien trabaja hasta el 08 11 sigue vigente`() = runTest {
        e.reloj.ts = ts("2026-11-08T12:00")
        val id = alta("Ana", hasta = dia8)
        e.reloj.ts = ts("2026-11-09T03:00")
        assertEquals(listOf("Ana"), e.personal.consultar.puedenFichar().map { it.nombre })
        assertTrue(e.fichar(id, "1234").esEntrada)
        assertNotNull(e.sesionTablet.entrar(id, "1234"))
        e.reloj.ts = ts("2026-11-09T06:00")
        assertTrue(e.personal.consultar.puedenFichar().isEmpty())
        esperaError<ErrorCuenta.NoEncontrado> { e.sesionTablet.entrar(id, "1234") }
    }

    @Test
    fun `quien vence pierde la sesión de la tablet al comprobarla`() = runTest {
        e.reloj.ts = ts("2026-11-08T12:00")
        val id = alta("Ana", hasta = dia8)
        e.reloj.ts = ts("2026-11-09T05:55")
        e.sesionTablet.entrar(id, "1234")
        e.sesionTablet.comprobar()
        assertEquals(id, e.sesionTablet.operador.value?.empleadoId)
        e.reloj.ts = ts("2026-11-09T06:01")
        e.sesionTablet.comprobar()
        assertNull(e.sesionTablet.operador.value)
        val salida = e.auditoria.eventos.last { it.tipo == TipoEvento.TABLET_SALIDA }
        assertEquals(id, salida.empleadoId)
        assertEquals(MotivoSalidaTablet.VENCIDO, salida.datos["motivo"])
    }

    @Test
    fun `quien vence pierde la sesión del móvil en la petición siguiente`() = runTest {
        e.reloj.ts = ts("2026-11-08T12:00")
        val id = alta("Ana", hasta = dia8)
        val d = Dispositivo("dev-1", "Móvil", SesionEncargado.ENCARGADO_ID, Ejemplos.T0).also { e.dispositivos.insertar(it, "hash-1") }
        val abrir = AbrirSesionEmpleado(e.comprobarPin, e.sesionesLan, e.secretos, e.reloj)
        val validar = ValidarSesion(e.sesionesLan, e.empleados, e.jornada, e.reloj)
        e.reloj.ts = ts("2026-11-09T05:00")
        val s = abrir(d, id, "1234")
        assertEquals(s, validar(d, s.token))
        e.reloj.ts = ts("2026-11-09T06:00")
        esperaError<ErrorLan.SesionCaducada> { validar(d, s.token) }
        esperaError<ErrorCuenta.NoEncontrado> { abrir(d, id, "1234") }
    }

    @Test
    fun `a quien no está vigente no se le asigna un móvil ni se le invita`() = runTest {
        e.reloj.ts = ts("2026-11-08T12:00")
        val id = alta("Ana", desde = dia8.plusDays(1))
        e.sesion.abrir()
        val d = Dispositivo("dev-1", "Móvil", SesionEncargado.ENCARGADO_ID, Ejemplos.T0).also { e.dispositivos.insertar(it, "hash-1") }
        val cambiar = CambiarEmpleadoDispositivo(e.tx, e.dispositivos, e.empleados, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)
        val invitar = CrearInvitacion(e.emparejamientos, e.empleados, e.jornada, e.secretos, e.sesion, e.reloj)
        esperaError<ErrorCuenta.TransicionInvalida> { cambiar(d.id, id) }
        esperaError<ErrorCuenta.TransicionInvalida> { invitar("Móvil de Ana", id) }
        e.reloj.ts = ts("2026-11-09T12:00")
        e.sesion.abrir()
        cambiar(d.id, id)
        assertEquals(id, e.dispositivos.dispositivo(d.id)!!.empleadoPorDefectoId)
        assertEquals(id, invitar("Móvil de Ana", id).empleadoId)
    }
}
