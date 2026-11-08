package es.laterraza.tpv.application.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmparejamientoTest {

    private val e = Escenario().also { it.sesion.abrir() }
    private val crear = CrearInvitacion(e.emparejamientos, e.empleados, e.jornada, e.secretos, e.sesion, e.reloj)
    private val pedir = PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj)
    private val consultar = ConsultarEmparejamiento(e.emparejamientos, e.reloj)
    private val aceptar = AceptarEmparejamiento(e.tx, e.emparejamientos, e.dispositivos, e.secretos, e.sesion, e.auditoria, e.reloj, e.ids)
    private val rechazar = RechazarEmparejamiento(e.emparejamientos, e.sesion, e.auditoria, e.reloj, e.ids)

    @Test
    fun `invitación, pedido, aceptación y token entregado una sola vez`() = runTest {
        val inv = crear("Móvil de Paco", "emp-encargado")
        assertEquals(Ejemplos.T0 + VIGENCIA_EMPAREJAMIENTO_MS, inv.expiraTs)
        val id = pedir(inv.codigo, "Xiaomi 22111317G")
        assertNull(e.emparejamientos.invitacion.value)
        assertEquals("Xiaomi 22111317G", e.emparejamientos.solicitud.value!!.modelo)
        assertEquals(EstadoEmparejamiento.Pendiente, consultar(id, inv.codigo))

        val d = aceptar(id)
        assertEquals("Móvil de Paco", d.nombre)
        assertEquals("emp-encargado", d.empleadoPorDefectoId)
        val aceptado = consultar(id, inv.codigo) as EstadoEmparejamiento.Aceptado
        assertEquals(d.id, aceptado.dispositivoId)
        assertEquals(sha256(aceptado.token), e.dispositivos.hashes[d.id])
        esperaError<ErrorLan.CodigoCaducado> { consultar(id, inv.codigo) }
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.DISPOSITIVO_EMPAREJADO })
    }

    @Test
    fun `el código vale una vez y caduca a los 5 minutos`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        esperaError<ErrorLan.CodigoCaducado> { pedir("otro", "Modelo") }
        pedir(inv.codigo, "Modelo")
        esperaError<ErrorLan.CodigoCaducado> { pedir(inv.codigo, "Modelo") }

        val otra = crear("Móvil", "emp-encargado")
        e.reloj.ts = otra.expiraTs
        esperaError<ErrorLan.CodigoCaducado> { pedir(otra.codigo, "Modelo") }
    }

    @Test
    fun `la solicitud caduca si nadie la acepta`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        val id = pedir(inv.codigo, "Modelo")
        e.reloj.ts = Ejemplos.T0 + VIGENCIA_EMPAREJAMIENTO_MS
        assertEquals(EstadoEmparejamiento.Caducado, consultar(id, inv.codigo))
        e.sesion.abrir() // la sesión del encargado también ha caducado por inactividad
        val err = esperaError<ErrorCuenta.NoEncontrado> { aceptar(id) }
        assertEquals("No existe esa solicitud", err.message)
    }

    @Test
    fun `rechazar avisa al móvil y no crea nada`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        val id = pedir(inv.codigo, "Modelo")
        rechazar(id)
        assertEquals(EstadoEmparejamiento.Rechazado, consultar(id, inv.codigo))
        assertTrue(e.dispositivos.flujo.value.isEmpty())
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.EMPAREJAMIENTO_RECHAZADO })
    }

    @Test
    fun `crear la invitación exige encargado, nombre y empleado activo`() = runTest {
        val vacio = esperaError<ErrorCuenta.DatosNoValidos> { crear(" ", "emp-encargado") }
        assertEquals("Escribe un nombre para el móvil", vacio.errores.single().texto)
        val sinEmpleado = esperaError<ErrorCuenta.TransicionInvalida> { crear("Móvil", "emp-camarero") }
        assertEquals("Elige un empleado activo", sinEmpleado.message)
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { crear("Móvil", "emp-encargado") }
    }

    @Test
    fun `dos aceptar seguidos crean un solo dispositivo y un solo evento`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        val id = pedir(inv.codigo, "Modelo")
        aceptar(id)
        esperaError<ErrorCuenta.NoEncontrado> { aceptar(id) }
        assertEquals(1, e.dispositivos.flujo.value.size)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.DISPOSITIVO_EMPAREJADO })
    }

    @Test
    fun `solo una llamada consigue reclamar la solicitud`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        val id = pedir(inv.codigo, "Modelo")
        assertTrue(e.emparejamientos.reclamar(id, e.reloj.ahora()) != null)
        assertNull(e.emparejamientos.reclamar(id, e.reloj.ahora()))
        esperaError<ErrorCuenta.NoEncontrado> { aceptar(id) }
        assertTrue(e.dispositivos.flujo.value.isEmpty())
    }

    @Test
    fun `aceptar después de rechazar falla y no crea dispositivo`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        val id = pedir(inv.codigo, "Modelo")
        rechazar(id)
        esperaError<ErrorCuenta.NoEncontrado> { aceptar(id) }
        assertTrue(e.dispositivos.flujo.value.isEmpty())
        assertEquals(0, e.auditoria.eventos.count { it.tipo == TipoEvento.DISPOSITIVO_EMPAREJADO })
        assertEquals(EstadoEmparejamiento.Rechazado, consultar(id, inv.codigo))
    }

    @Test
    fun `el resultado que el móvil no recoge caduca y el dispositivo sigue`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        val id = pedir(inv.codigo, "Modelo")
        val d = aceptar(id)
        e.reloj.ts = Ejemplos.T0 + VIGENCIA_EMPAREJAMIENTO_MS
        assertEquals(EstadoEmparejamiento.Caducado, consultar(id, inv.codigo))
        assertEquals(listOf(d.id), e.dispositivos.flujo.value.map { it.id })
        assertTrue(e.dispositivos.flujo.value.single().activo)
    }

    @Test
    fun `toString no deja ver códigos ni tokens`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        val id = pedir(inv.codigo, "Modelo")
        val sol = e.emparejamientos.solicitud.value!!
        aceptar(id)
        val aceptado = consultar(id, inv.codigo) as EstadoEmparejamiento.Aceptado
        val sesion = SesionLan("token-sesion-raro", "dev-1", "emp-encargado", 1L)
        assertTrue(inv.codigo !in inv.toString() && "codigo=***" in inv.toString())
        assertTrue(inv.codigo !in sol.toString() && "codigo=***" in sol.toString())
        assertTrue(aceptado.token !in aceptado.toString() && "token=***" in aceptado.toString())
        assertTrue("token-sesion-raro" !in sesion.toString() && "token=***" in sesion.toString())
    }
}
