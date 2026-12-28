package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SesionTabletTest {

    private val e = Escenario()
    private val tablet = e.sesionTablet
    private val minuto = 60_000L

    /** Paco, camarero con PIN 1234. El alta la hace el encargado en Gestión; luego se cierra. */
    private suspend fun paco(): String {
        e.sesion.abrir()
        val id = e.personal.alta("Paco", "1234", "1234")
        e.sesion.cerrar()
        return id
    }

    @Test
    fun `el encargado entra con el PIN de Permisos y abre también Gestión`() = runTest {
        e.almacenPin.pin = "4321"
        val op = tablet.entrar("emp-encargado", "4321")
        assertEquals(Operador("emp-encargado", "Encargado", RolEmpleado.ENCARGADO), op)
        assertEquals(op, tablet.operador.value)
        assertTrue(e.sesion.activa())
        assertEquals(Actor("emp-encargado", "core"), tablet.actor())
    }

    @Test
    fun `un camarero entra con su PIN y no abre Gestión`() = runTest {
        val id = paco()
        val op = tablet.entrar(id, "1234")
        assertEquals(Operador(id, "Paco", RolEmpleado.CAMARERO), op)
        assertFalse(e.sesion.activa())
        assertEquals(Actor(id, "core"), tablet.actor())
    }

    @Test
    fun `un camarero tras el encargado cierra Gestión`() = runTest {
        e.almacenPin.pin = "4321"
        val id = paco()
        tablet.entrar("emp-encargado", "4321")
        tablet.entrar(id, "1234")
        assertFalse(e.sesion.activa())
        assertEquals(id, tablet.actor().empleadoId)
    }

    @Test
    fun `la entrada y el cambio de persona quedan en el Registro`() = runTest {
        e.almacenPin.pin = "4321"
        val id = paco()
        tablet.entrar(id, "1234")
        tablet.entrar("emp-encargado", "4321")
        val tipos = e.auditoria.eventos.filter { it.tipo.startsWith("TABLET_") }
        assertEquals(
            listOf(TipoEvento.TABLET_ENTRADA, TipoEvento.TABLET_SALIDA, TipoEvento.TABLET_ENTRADA),
            tipos.map { it.tipo },
        )
        assertEquals(listOf(id, id, "emp-encargado"), tipos.map { it.empleadoId })
        assertEquals(listOf("core", "core", "core"), tipos.map { it.dispositivoId })
        assertEquals("Paco", tipos[0].datos["nombre"])
        assertEquals(MotivoSalidaTablet.CAMBIO, tipos[1].datos["motivo"])
    }

    @Test
    fun `PIN malo da PinIncorrecto y el bloqueo es el mismo que en el móvil`() = runTest {
        val id = paco()
        val movil = Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0)
        e.dispositivos.insertar(movil, sha256("token-1"))
        val abrirMovil = AbrirSesionEmpleado(e.comprobarPin, e.sesionesLan, e.secretos, e.reloj)
        repeat(2) { esperaError<ErrorCuenta.PinIncorrecto> { tablet.entrar(id, "9999") } }
        repeat(2) { esperaError<ErrorCuenta.PinIncorrecto> { abrirMovil(movil, id, "9999") } }
        // El quinto fallo, sea donde sea, bloquea en los dos sitios.
        esperaError<ErrorCuenta.PinBloqueado> { tablet.entrar(id, "9999") }
        esperaError<ErrorCuenta.PinBloqueado> { abrirMovil(movil, id, "1234") }
        esperaError<ErrorCuenta.PinBloqueado> { tablet.entrar(id, "1234") }
        val fallos = e.auditoria.eventos.filter { it.tipo == TipoEvento.EMPLEADO_PIN_FALLIDO }
        assertEquals(5, fallos.size)
        assertEquals(listOf("core", "core", "dev-1", "dev-1", "core"), fallos.map { it.dispositivoId })
        assertNull(tablet.operador.value)
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.TABLET_ENTRADA })
    }

    @Test
    fun `el encargado con PIN malo cuenta como en Gestión`() = runTest {
        e.almacenPin.pin = "4321"
        esperaError<ErrorCuenta.PinIncorrecto> { tablet.entrar("emp-encargado", "0000") }
        assertEquals(1, e.almacenPin.estadoGuardado.fallosSeguidos)
        assertFalse(e.sesion.activa())
    }

    @Test
    fun `un PIN del encargado mal escrito queda a nombre del encargado, en la tablet y en el móvil`() = runTest {
        e.almacenPin.pin = "4321"
        val movil = Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0)
        e.dispositivos.insertar(movil, sha256("token-1"))
        val abrirMovil = AbrirSesionEmpleado(e.comprobarPin, e.sesionesLan, e.secretos, e.reloj)
        // Gestión cerrada: antes quedaba a nombre del camarero genérico.
        esperaError<ErrorCuenta.PinIncorrecto> { tablet.entrar("emp-encargado", "0000") }
        esperaError<ErrorCuenta.PinIncorrecto> { abrirMovil(movil, "emp-encargado", "0000") }
        val fallos = e.auditoria.eventos.filter { it.tipo == TipoEvento.PIN_FALLIDO }
        assertEquals(listOf("emp-encargado", "emp-encargado"), fallos.map { it.empleadoId })
        assertEquals(listOf("core", "dev-1"), fallos.map { it.dispositivoId })
    }

    @Test
    fun `sin PIN en su ficha da el aviso de Personal`() = runTest {
        e.empleados.flujo.value += es.laterraza.tpv.domain.personal.Empleado("emp-ana", "Ana", RolEmpleado.CAMARERO)
        val err = esperaError<ErrorCuenta.TransicionInvalida> { tablet.entrar("emp-ana", "1234") }
        assertEquals("Ana no tiene PIN: pónselo en Gestión › Personal", err.message)
    }

    @Test
    fun `el genérico o uno que no existe no entran`() = runTest {
        esperaError<ErrorCuenta.NoEncontrado> { tablet.entrar("emp-camarero", "1234") }
        esperaError<ErrorCuenta.NoEncontrado> { tablet.entrar("emp-nadie", "1234") }
    }

    @Test
    fun `sin sesión actor lanza`() = runTest {
        val err = esperaError<ErrorCuenta.SinPermiso> { tablet.actor() }
        assertEquals("No tienes permiso para operar", err.message)
    }

    @Test
    fun `caduca a los minutos fijados sin toques`() = runTest {
        val id = paco()
        tablet.fijarMinutos(5)
        tablet.entrar(id, "1234")
        e.reloj.ts += 5 * minuto - 1
        tablet.comprobar()
        assertEquals(id, tablet.operador.value?.empleadoId)
        e.reloj.ts += 1
        esperaError<ErrorCuenta.SinPermiso> { tablet.actor() }
        tablet.comprobar()
        assertNull(tablet.operador.value)
        val salida = e.auditoria.eventos.last()
        assertEquals(TipoEvento.TABLET_SALIDA, salida.tipo)
        assertEquals(MotivoSalidaTablet.INACTIVIDAD, salida.datos["motivo"])
    }

    @Test
    fun `por defecto caduca a los 10 minutos`() = runTest {
        val id = paco()
        tablet.entrar(id, "1234")
        e.reloj.ts += 10 * minuto - 1
        tablet.actor()
        e.reloj.ts += 1
        esperaError<ErrorCuenta.SinPermiso> { tablet.actor() }
    }

    @Test
    fun `un toque lo alarga`() = runTest {
        val id = paco()
        tablet.fijarMinutos(2)
        tablet.entrar(id, "1234")
        e.reloj.ts += 2 * minuto - 1
        tablet.tocar()
        e.reloj.ts += 2 * minuto - 1
        assertEquals(id, tablet.actor().empleadoId)
        e.reloj.ts += 1
        // Caducada, un toque ya no la resucita.
        tablet.tocar()
        esperaError<ErrorCuenta.SinPermiso> { tablet.actor() }
    }

    @Test
    fun `con un diálogo retenido no caduca hasta soltarlo`() = runTest {
        val id = paco()
        tablet.fijarMinutos(2)
        tablet.entrar(id, "1234")
        tablet.retener()
        tablet.retener()
        e.reloj.ts += 30 * minuto
        tablet.comprobar()
        assertEquals(id, tablet.actor().empleadoId)
        tablet.soltar()
        tablet.comprobar()
        assertEquals(id, tablet.actor().empleadoId)
        tablet.soltar()
        tablet.comprobar()
        assertNull(tablet.operador.value)
    }

    @Test
    fun `los minutos fuera de la lista no valen`() {
        esperaError<IllegalArgumentException> { tablet.fijarMinutos(7) }
        assertEquals(10, SesionTablet.minutosDe(null))
        assertEquals(10, SesionTablet.minutosDe("7"))
        assertEquals(15, SesionTablet.minutosDe("15"))
    }

    @Test
    fun `salir cierra las dos sesiones y anota el motivo`() = runTest {
        e.almacenPin.pin = "4321"
        tablet.entrar("emp-encargado", "4321")
        tablet.salir(MotivoSalidaTablet.CAMBIO)
        assertNull(tablet.operador.value)
        assertFalse(e.sesion.activa())
        esperaError<ErrorCuenta.SinPermiso> { tablet.actor() }
        val salida = e.auditoria.eventos.last()
        assertEquals(TipoEvento.TABLET_SALIDA, salida.tipo)
        assertEquals("emp-encargado", salida.empleadoId)
        assertEquals(MotivoSalidaTablet.CAMBIO, salida.datos["motivo"])

        tablet.entrar("emp-encargado", "4321")
        tablet.salir(MotivoSalidaTablet.SALIDA)
        assertEquals(MotivoSalidaTablet.SALIDA, e.auditoria.eventos.last().datos["motivo"])
    }

    @Test
    fun `un empleado dado de baja pierde la sesión de la tablet`() = runTest {
        val id = paco()
        tablet.entrar(id, "1234")
        // El encargado le da de baja desde Gestión.
        e.sesion.abrir()
        e.personal.baja(id)
        assertNull(tablet.operador.value)
        esperaError<ErrorCuenta.SinPermiso> { tablet.actor() }
        val salida = e.auditoria.eventos.last()
        assertEquals(TipoEvento.TABLET_SALIDA, salida.tipo)
        assertEquals(id, salida.empleadoId)
        assertEquals(MotivoSalidaTablet.BAJA, salida.datos["motivo"])
        esperaError<ErrorCuenta.NoEncontrado> { tablet.entrar(id, "1234") }
    }

    @Test
    fun `la baja de otro no toca a quien está en la tablet`() = runTest {
        val id = paco()
        e.sesion.abrir()
        val ana = e.personal.alta("Ana", "5678", "5678")
        e.sesion.cerrar()
        tablet.entrar(id, "1234")
        e.sesion.abrir()
        e.personal.baja(ana)
        assertEquals(id, tablet.actor().empleadoId)
    }

    @Test
    fun `el encargado identificado no pierde Gestión mientras toca la tablet`() = runTest {
        e.almacenPin.pin = "4321"
        tablet.entrar("emp-encargado", "4321")
        // Gestión aguanta 5 minutos de partida; la tablet, 10. Los toques de la tablet alargan las dos.
        e.reloj.ts += 4 * minuto
        tablet.tocar()
        e.reloj.ts += 4 * minuto
        assertTrue(e.sesion.activa())
    }

    @Test
    fun `con el encargado identificado Gestión se vuelve a abrir sin PIN`() = runTest {
        e.almacenPin.pin = "4321"
        tablet.entrar("emp-encargado", "4321")
        e.sesion.cerrar()
        e.reloj.ts += 6 * minuto
        assertTrue(tablet.abrirGestion())
        assertTrue(e.sesion.activa())
        // Caducada la tablet, ya no.
        e.sesion.cerrar()
        e.reloj.ts += 10 * minuto
        assertFalse(tablet.abrirGestion())
        assertFalse(e.sesion.activa())
    }

    @Test
    fun `reabrir Gestión sin tocar la tablet no alarga la sesión`() = runTest {
        e.almacenPin.pin = "4321"
        tablet.entrar("emp-encargado", "4321")
        e.reloj.ts += 6 * minuto
        assertTrue(tablet.abrirGestion())
        // Diez minutos desde el último toque, no desde que Gestión se reabrió sola.
        e.reloj.ts += 4 * minuto
        assertFalse(tablet.abrirGestion())
        tablet.comprobar()
        assertNull(tablet.operador.value)
        assertFalse(e.sesion.activa())
    }

    @Test
    fun `un camarero no abre Gestión sin PIN`() = runTest {
        val id = paco()
        tablet.entrar(id, "1234")
        assertFalse(tablet.abrirGestion())
        assertFalse(e.sesion.activa())
    }

    @Test
    fun `Gestión se abre solo para el encargado de Permisos, no por el rol de la ficha`() = runTest {
        // Una ficha con rol de encargado que no es la del encargado entra con su PIN, como camarero.
        e.empleados.insertar(es.laterraza.tpv.domain.personal.Empleado("emp-otro", "Otro", RolEmpleado.ENCARGADO), e.codificadorPin.codificar("1111"))
        val op = tablet.entrar("emp-otro", "1111")
        assertEquals(RolEmpleado.CAMARERO, op.rol)
        assertFalse(e.sesion.activa())
        assertFalse(tablet.abrirGestion())
    }

    @Test
    fun `una retención sin soltar no pasa a la siguiente persona`() = runTest {
        e.almacenPin.pin = "4321"
        val id = paco()
        tablet.entrar(id, "1234")
        tablet.retener()
        tablet.entrar("emp-encargado", "4321")
        e.reloj.ts += 10 * minuto
        tablet.comprobar()
        assertNull(tablet.operador.value)
    }

    @Test
    fun `salir pone a cero las retenciones`() = runTest {
        val id = paco()
        tablet.entrar(id, "1234")
        tablet.retener()
        tablet.salir(MotivoSalidaTablet.CAMBIO)
        tablet.entrar(id, "1234")
        e.reloj.ts += 10 * minuto
        tablet.comprobar()
        assertNull(tablet.operador.value)
    }

    // Ronda 1: una retención no hace bueno un toque con el tiempo ya pasado.

    @Test
    fun `con la sesión retenida y el tiempo pasado un toque no la alarga y la cierra`() = runTest {
        val id = paco()
        tablet.entrar(id, "1234")
        tablet.retener() // Paco deja la tablet en Cobro
        e.reloj.ts += 30 * minuto
        assertEquals(id, tablet.actor().empleadoId)
        // María toca: no sigue a nombre de Paco.
        assertFalse(tablet.tocar())
        esperaError<ErrorCuenta.SinPermiso> { tablet.actor() }
        tablet.comprobar()
        assertNull(tablet.operador.value)
        assertEquals(MotivoSalidaTablet.INACTIVIDAD, e.auditoria.eventos.last().datos["motivo"])
        // Lo que se suelte después ya no la resucita.
        tablet.soltar()
        esperaError<ErrorCuenta.SinPermiso> { tablet.actor() }
    }

    @Test
    fun `con la sesión retenida un toque a tiempo sí la alarga`() = runTest {
        val id = paco()
        tablet.entrar(id, "1234")
        tablet.retener()
        e.reloj.ts += 9 * minuto
        assertTrue(tablet.tocar())
        tablet.soltar()
        e.reloj.ts += 9 * minuto
        tablet.comprobar()
        assertEquals(id, tablet.operador.value?.empleadoId)
    }

    @Test
    fun `al soltar con el tiempo pasado se cierra`() = runTest {
        val id = paco()
        tablet.entrar(id, "1234")
        tablet.retener()
        e.reloj.ts += 30 * minuto
        tablet.soltar()
        esperaError<ErrorCuenta.SinPermiso> { tablet.actor() }
        tablet.comprobar()
        assertNull(tablet.operador.value)
    }

    @Test
    fun `una sesión retenida y pasada de tiempo no reabre Gestión`() = runTest {
        e.almacenPin.pin = "4321"
        tablet.entrar("emp-encargado", "4321")
        tablet.retener()
        e.sesion.cerrar()
        e.reloj.ts += 30 * minuto
        assertFalse(tablet.abrirGestion())
        assertFalse(e.sesion.activa())
    }
}
