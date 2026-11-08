package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DispositivosCasosTest {

    private val e = Escenario().also { it.sesion.abrir() }
    private val renombrar = RenombrarDispositivo(e.tx, e.dispositivos, e.sesion, e.auditoria, e.reloj, e.ids)
    private val cambiarEmpleado = CambiarEmpleadoDispositivo(e.tx, e.dispositivos, e.empleados, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)
    private val revocar = RevocarDispositivo(e.tx, e.dispositivos, e.sesion, e.auditoria, e.reloj, e.ids)

    private suspend fun movil(): Dispositivo =
        Dispositivo("dev-1", "Móvil de Paco", "emp-encargado", Ejemplos.T0).also { e.dispositivos.insertar(it, "hash-1") }

    @Test
    fun `renombrar con nombre válido`() = runTest {
        movil()
        renombrar("dev-1", "  Móvil 2 ")
        assertEquals("Móvil 2", e.dispositivos.dispositivo("dev-1")!!.nombre)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.DISPOSITIVO_CAMBIADO })
        val vacio = esperaError<ErrorCuenta.DatosNoValidos> { renombrar("dev-1", " ") }
        assertEquals("Escribe un nombre para el móvil", vacio.errores.single().texto)
    }

    @Test
    fun `el empleado por defecto tiene que estar activo`() = runTest {
        movil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        cambiarEmpleado("dev-1", paco)
        assertEquals(paco, e.dispositivos.dispositivo("dev-1")!!.empleadoPorDefectoId)
        e.personal.baja(paco)
        val err = esperaError<ErrorCuenta.TransicionInvalida> { cambiarEmpleado("dev-1", paco) }
        assertEquals("Elige un empleado activo", err.message)
    }

    @Test
    fun `revocar deja la fecha y no se deshace`() = runTest {
        movil()
        e.reloj.ts = Ejemplos.T0 + 1_000
        revocar("dev-1")
        val d = e.dispositivos.dispositivo("dev-1")!!
        assertFalse(d.activo)
        assertEquals(Ejemplos.T0 + 1_000, d.revocadoTs)
        val err = esperaError<ErrorCuenta.TransicionInvalida> { renombrar("dev-1", "Otro") }
        assertEquals("Esa comandera está revocada", err.message)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.DISPOSITIVO_REVOCADO })
    }

    @Test
    fun `sin la sesión del encargado no se toca nada`() = runTest {
        movil()
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { revocar("dev-1") }
        assertEquals(listOf("dev-1"), ConsultarDispositivos(e.dispositivos)().first().map { it.id })
    }
}
