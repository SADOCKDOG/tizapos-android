package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Decision
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.esEncargado
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExigirPermisoTest {

    private val e = Escenario().also { it.almacenPin.pin = "1234" }
    private val exigir = e.exigirPermiso
    private val encargado = Ejemplos.ACTOR
    private val camarero = Ejemplos.CAMARERO_TABLET

    private val conPin = listOf(Permiso.ANULAR_ENVIADO, Permiso.INVITAR, Permiso.ANULAR_CUENTA, Permiso.SALIDA_CAJA, Permiso.RESOLVER_COBRO_TARJETA, Permiso.ALTA_CLIENTE)
    private val prohibidos = listOf(
        Permiso.INFORME_X, Permiso.CERRAR_CAJA, Permiso.REIMPRIMIR_Z, Permiso.ENTRAR_GESTION, Permiso.VENTAS_POR_CAMARERO,
    )
    private val libres = listOf(
        Permiso.OPERAR_CUENTA, Permiso.QUITAR_SIN_ENVIAR, Permiso.ABRIR_CAJA, Permiso.ENTRADA_CAJA,
        Permiso.VER_TICKETS, Permiso.REIMPRIMIR_TICKET, Permiso.COBRAR, Permiso.CAJON_SIN_COBRO,
    )

    @Test
    fun `el encargado lo hace todo sin PIN y autoriza él mismo`() = runTest {
        Permiso.entries.forEach { p ->
            assertEquals(p.name, Decision.SI, exigir.decision(encargado, p))
            assertEquals(p.name, SesionEncargado.ENCARGADO_ID, exigir(encargado, p, null))
        }
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `el camarero hace lo suyo sin PIN y figura él`() = runTest {
        libres.forEach { p ->
            assertEquals(p.name, Decision.SI, exigir.decision(camarero, p))
            assertEquals(p.name, camarero.empleadoId, exigir(camarero, p, null))
        }
    }

    @Test
    fun `sin el PIN del encargado el camarero no anula, no invita ni saca dinero`() = runTest {
        conPin.forEach { p ->
            assertEquals(p.name, Decision.CON_PIN, exigir.decision(camarero, p))
            esperaError<ErrorCuenta.PinNecesario> { exigir(camarero, p, null) }
            esperaError<ErrorCuenta.PinNecesario> { exigir(camarero, p, "") }
        }
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `con el PIN bueno autoriza el encargado`() = runTest {
        conPin.forEach { p -> assertEquals(p.name, SesionEncargado.ENCARGADO_ID, exigir(camarero, p, "1234")) }
        assertTrue(e.auditoria.eventos.isEmpty())
        // El PIN para un permiso no abre Gestión.
        assertTrue(!e.sesion.activa())
    }

    @Test
    fun `con el PIN malo se rechaza y el fallo queda a nombre de quien lo pidió`() = runTest {
        esperaError<ErrorCuenta.PinIncorrecto> { exigir(camarero, Permiso.SALIDA_CAJA, "9999") }
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.PIN_FALLIDO, ev.tipo)
        assertEquals(camarero.empleadoId, ev.empleadoId)
        assertEquals(1, e.almacenPin.estadoGuardado.fallosSeguidos)
    }

    @Test
    fun `lo marcado No no se le da al camarero ni con el PIN del encargado`() = runTest {
        prohibidos.forEach { p ->
            assertEquals(p.name, Decision.NO, exigir.decision(camarero, p))
            esperaError<ErrorCuenta.SinPermiso> { exigir(camarero, p, null) }
            esperaError<ErrorCuenta.SinPermiso> { exigir(camarero, p, "1234") }
        }
        // Ni siquiera se comprueba el PIN: no se gasta un intento.
        assertTrue(e.auditoria.eventos.isEmpty())
        assertEquals(0, e.almacenPin.estadoGuardado.fallosSeguidos)
    }

    @Test
    fun `los mensajes de lo prohibido dicen qué no se puede`() = runTest {
        assertEquals("No tienes permiso para sacar el informe X",
            esperaError<ErrorCuenta.SinPermiso> { exigir(camarero, Permiso.INFORME_X, null) }.message)
        assertEquals("No tienes permiso para cerrar la caja",
            esperaError<ErrorCuenta.SinPermiso> { exigir(camarero, Permiso.CERRAR_CAJA, null) }.message)
        assertEquals("No tienes permiso para reimprimir un cierre",
            esperaError<ErrorCuenta.SinPermiso> { exigir(camarero, Permiso.REIMPRIMIR_Z, null) }.message)
    }

    @Test
    fun `con el interruptor de cobrar apagado el camarero cobra con el PIN del encargado`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        assertEquals(Decision.CON_PIN, exigir.decision(camarero, Permiso.COBRAR))
        esperaError<ErrorCuenta.PinNecesario> { exigir(camarero, Permiso.COBRAR, null) }
        assertEquals(SesionEncargado.ENCARGADO_ID, exigir(camarero, Permiso.COBRAR, "1234"))
        // El otro interruptor no cambia, y el encargado sigue sin PIN.
        assertEquals(Decision.SI, exigir.decision(camarero, Permiso.CAJON_SIN_COBRO))
        assertEquals(SesionEncargado.ENCARGADO_ID, exigir(encargado, Permiso.COBRAR, null))
    }

    @Test
    fun `con el interruptor del cajón apagado el camarero lo abre con el PIN del encargado`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_ABREN_CAJON, "0")
        assertEquals(Decision.CON_PIN, exigir.decision(camarero, Permiso.CAJON_SIN_COBRO))
        esperaError<ErrorCuenta.PinNecesario> { exigir(camarero, Permiso.CAJON_SIN_COBRO, null) }
        assertEquals(SesionEncargado.ENCARGADO_ID, exigir(camarero, Permiso.CAJON_SIN_COBRO, "1234"))
        assertEquals(Decision.SI, exigir.decision(camarero, Permiso.COBRAR))
        assertEquals(SesionEncargado.ENCARGADO_ID, exigir(encargado, Permiso.CAJON_SIN_COBRO, null))
    }

    @Test
    fun `con los dos interruptores encendidos de forma explícita el camarero cobra y abre el cajón`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "1")
        e.ajustes.guardar(Ajuste.CAMAREROS_ABREN_CAJON, "1")
        assertEquals(camarero.empleadoId, exigir(camarero, Permiso.COBRAR, null))
        assertEquals(camarero.empleadoId, exigir(camarero, Permiso.CAJON_SIN_COBRO, null))
    }

    @Test
    fun `un camarero del móvil sigue la misma tabla`() = runTest {
        e.sesion.abrir()
        val id = e.personal.alta("Paco", "5678", "5678")
        e.sesion.cerrar()
        val paco = Actor(id, "dev-1")
        assertEquals(paco.empleadoId, exigir(paco, Permiso.OPERAR_CUENTA, null))
        esperaError<ErrorCuenta.PinNecesario> { exigir(paco, Permiso.INVITAR, null) }
        assertEquals(SesionEncargado.ENCARGADO_ID, exigir(paco, Permiso.INVITAR, "1234"))
        esperaError<ErrorCuenta.SinPermiso> { exigir(paco, Permiso.INFORME_X, null) }
    }

    @Test
    fun `alguien que no está en Personal cuenta como camarero`() = runTest {
        val nadie = Actor("emp-desconocido", "core")
        esperaError<ErrorCuenta.PinNecesario> { exigir(nadie, Permiso.ANULAR_ENVIADO, null) }
        esperaError<ErrorCuenta.SinPermiso> { exigir(nadie, Permiso.CERRAR_CAJA, null) }
    }

    @Test
    fun `una ficha con rol de encargado que no es la del encargado cuenta como camarero`() = runTest {
        e.empleados.insertar(Empleado("emp-otro", "Otro", RolEmpleado.ENCARGADO), "cod:1111")
        val otro = Actor("emp-otro", "core")
        prohibidos.forEach { assertEquals(it.name, Decision.NO, exigir.decision(otro, it)) }
        conPin.forEach { assertEquals(it.name, Decision.CON_PIN, exigir.decision(otro, it)) }
        assertTrue(esEncargado(SesionEncargado.ENCARGADO_ID))
        assertFalse(esEncargado("emp-otro"))
    }
}
