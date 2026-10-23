package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmpleadosCasosTest {

    private val e = Escenario().also { it.sesion.abrir() }

    @Test
    fun `alta de un camarero con nombre y PIN`() = runTest {
        val id = e.personal.alta("  Paco ", "1234", "1234")
        val paco = e.empleados.empleado(id)!!
        assertEquals("Paco", paco.nombre)
        assertEquals(RolEmpleado.CAMARERO, paco.rol)
        assertTrue(paco.activo)
        assertTrue(paco.tienePin)
        assertEquals("cod:1234", e.empleados.pinHash(id))
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.EMPLEADO_CREADO }
        assertEquals("Paco", ev.datos["nombre"])
        assertFalse(ev.datos.values.any { it.contains("1234") })
    }

    @Test
    fun `sin la sesión del encargado no se da de alta`() = runTest {
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { e.personal.alta("Paco", "1234", "1234") }
    }

    @Test
    fun `nombre vacío, largo o repetido entre los activos`() = runTest {
        e.personal.alta("Paco", "1234", "1234")
        val vacio = esperaError<ErrorCuenta.DatosNoValidos> { e.personal.alta(" ", "1234", "1234") }
        assertEquals("Escribe el nombre", vacio.errores.single().texto)
        val largo = esperaError<ErrorCuenta.DatosNoValidos> { e.personal.alta("x".repeat(41), "1234", "1234") }
        assertEquals("Como mucho 40 letras", largo.errores.single().texto)
        val repetido = esperaError<ErrorCuenta.DatosNoValidos> { e.personal.alta("paco", "1234", "1234") }
        assertEquals("Ya hay un empleado activo con ese nombre", repetido.errores.single().texto)
    }

    @Test
    fun `el PIN sigue las reglas del encargado`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { e.personal.alta("Paco", "12", "12") }
        assertEquals("pin", err.errores.single().campo)
        val distintos = esperaError<ErrorCuenta.DatosNoValidos> { e.personal.alta("Paco", "1234", "4321") }
        assertEquals("Los dos PIN no coinciden", distintos.errores.single().texto)
    }

    @Test
    fun `cambiar el PIN de un camarero`() = runTest {
        val id = e.personal.alta("Paco", "1234", "1234")
        e.personal.cambiarPin(id, "5678", "5678")
        assertEquals("cod:5678", e.empleados.pinHash(id))
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.EMPLEADO_PIN_CAMBIADO })
    }

    @Test
    fun `el encargado no se cambia ni se da de baja aquí`() = runTest {
        val cambio = esperaError<ErrorCuenta.TransicionInvalida> { e.personal.cambiarPin(SesionEncargado.ENCARGADO_ID, "5678", "5678") }
        assertEquals("El PIN del encargado se cambia en Permisos", cambio.message)
        val baja = esperaError<ErrorCuenta.TransicionInvalida> { e.personal.baja(SesionEncargado.ENCARGADO_ID) }
        assertEquals("El encargado no se puede dar de baja", baja.message)
    }

    @Test
    fun `baja y recuperar`() = runTest {
        val id = e.personal.alta("Paco", "1234", "1234")
        e.personal.baja(id)
        assertFalse(e.empleados.empleado(id)!!.activo)
        e.personal.alta("Paco", "1111", "1111")
        val choque = esperaError<ErrorCuenta.TransicionInvalida> { e.personal.recuperar(id) }
        assertEquals("Ya hay un empleado activo llamado Paco", choque.message)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.EMPLEADO_BAJA })
    }

    @Test
    fun `la lista no enseña al camarero genérico y los activos van primero`() = runTest {
        val b = e.personal.alta("Bea", "1234", "1234")
        e.personal.alta("Ana", "1234", "1234")
        e.personal.baja(b)
        val lista = e.personal.consultar().first()
        assertEquals(listOf("Ana", "Encargado", "Bea"), lista.map { it.nombre })
        assertFalse(lista.any { it.id == SesionEncargado.CAMARERO_ID })
        assertEquals(listOf("Ana", "Encargado"), e.personal.consultar.activos().map { it.nombre })
    }
}
