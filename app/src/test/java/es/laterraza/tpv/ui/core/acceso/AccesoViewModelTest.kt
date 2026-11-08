package es.laterraza.tpv.ui.core.acceso

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.gestion.CrearPin
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.MotivoSalidaTablet
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AccesoViewModelTest {

    @get:Rule val main = ReglaMain()

    private val e = Escenario().also { it.almacenPin.pin = "4321" }

    /** Paco, camarero con PIN 1234. */
    private val paco: String = runBlocking {
        e.sesion.abrir()
        e.personal.alta("Paco", "1234", "1234").also { e.sesion.cerrar() }
    }

    private val vm by lazy {
        AccesoViewModel(e.sesionTablet, e.personal.consultar, e.ajustes, e.almacenPin, CrearPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids))
    }

    private fun teclear(pin: String) = pin.forEach(vm::teclear)

    @Test
    fun `sin sesión enseña los empleados activos, el encargado incluido`() = runTest {
        val v = vm.estado.value
        assertEquals(listOf(SesionEncargado.ENCARGADO_ID to "Encargado", paco to "Paco"), v.empleados)
        assertNull(v.elegido)
        assertNull(vm.operador.value)
    }

    @Test
    fun `elegir y escribir el PIN entra y avisa`() = runTest {
        var entrado = false
        vm.elegir(paco)
        teclear("1234")
        assertEquals("1234", vm.estado.value.pin)
        vm.entrar { entrado = true }
        assertTrue(entrado)
        assertEquals("Paco", vm.operador.value?.nombre)
        assertEquals(paco, e.sesionTablet.actor().empleadoId)
        assertEquals("", vm.estado.value.pin)
    }

    @Test
    fun `un PIN malo se queda en la pantalla con el error y el PIN vacío`() = runTest {
        var entrado = false
        vm.elegir(paco)
        teclear("9999")
        vm.entrar { entrado = true }
        assertFalse(entrado)
        assertEquals("PIN incorrecto", vm.estado.value.error)
        assertEquals("", vm.estado.value.pin)
        assertNull(vm.operador.value)
    }

    @Test
    fun `borrar quita la última cifra y no se escribe más del máximo`() = runTest {
        vm.elegir(paco)
        teclear("12a3456789")
        assertEquals("123456", vm.estado.value.pin)
        vm.borrar()
        assertEquals("12345", vm.estado.value.pin)
    }

    @Test
    fun `cambiar de persona vuelve a pedir quién eres`() = runTest {
        vm.elegir(paco)
        teclear("1234")
        vm.entrar {}
        vm.cambiarPersona()
        assertNull(vm.operador.value)
        assertNull(vm.estado.value.elegido)
        val salida = e.auditoria.eventos.last()
        assertEquals(TipoEvento.TABLET_SALIDA, salida.tipo)
        assertEquals(MotivoSalidaTablet.CAMBIO, salida.datos["motivo"])
    }

    @Test
    fun `cerrar la app cierra la sesión y al volver a abrirla pide quién eres`() = runTest {
        vm.elegir(paco)
        teclear("1234")
        vm.entrar {}
        var cerrada = false
        vm.cerrarApp { cerrada = true }
        assertTrue(cerrada)
        assertNull(vm.operador.value)
        val salida = e.auditoria.eventos.last()
        assertEquals(TipoEvento.TABLET_SALIDA, salida.tipo)
        assertEquals(MotivoSalidaTablet.SALIDA, salida.datos["motivo"])
        // El servicio sigue vivo y no ha pasado el tiempo: la Activity nueva usa la misma sesión.
        e.reloj.ts += 60_000
        val otraVez = AccesoViewModel(e.sesionTablet, e.personal.consultar, e.ajustes, e.almacenPin, CrearPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids))
        assertNull(otraVez.operador.value)
        assertNull(otraVez.estado.value.elegido)
        assertEquals(listOf(SesionEncargado.ENCARGADO_ID to "Encargado", paco to "Paco"), otraVez.estado.value.empleados)
        esperaError<ErrorCuenta.SinPermiso> { e.sesionTablet.actor() }
    }

    @Test
    fun `al caducar vuelve a quién eres`() = runTest {
        vm.elegir(paco)
        teclear("1234")
        vm.entrar {}
        e.reloj.ts += 10 * 60_000
        vm.comprobar()
        assertNull(vm.operador.value)
    }

    @Test
    fun `un toque alarga la sesión`() = runTest {
        vm.elegir(paco)
        teclear("1234")
        vm.entrar {}
        e.reloj.ts += 9 * 60_000
        vm.tocar()
        e.reloj.ts += 9 * 60_000
        vm.comprobar()
        assertEquals(paco, vm.operador.value?.empleadoId)
    }

    @Test
    fun `los permisos siguen a quien está y a los interruptores`() = runTest {
        assertFalse(vm.permisos.value.ofrece(Permiso.COBRAR))
        vm.elegir(paco)
        teclear("1234")
        vm.entrar {}
        val p = vm.permisos.value
        assertEquals(RolEmpleado.CAMARERO, p.rol)
        assertFalse(p.ofrece(Permiso.INFORME_X))
        assertFalse(p.ofrece(Permiso.CERRAR_CAJA))
        assertFalse(p.ofrece(Permiso.REIMPRIMIR_Z))
        assertFalse(p.ofrece(Permiso.ENTRAR_GESTION))
        assertTrue(p.pidePin(Permiso.SALIDA_CAJA))
        assertFalse(p.pidePin(Permiso.COBRAR))
        e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        e.ajustes.guardar(Ajuste.CAMAREROS_ABREN_CAJON, "0")
        assertTrue(vm.permisos.value.pidePin(Permiso.COBRAR))
        assertTrue(vm.permisos.value.pidePin(Permiso.CAJON_SIN_COBRO))

        vm.cambiarPersona()
        vm.elegir(SesionEncargado.ENCARGADO_ID)
        teclear("4321")
        vm.entrar {}
        val enc = vm.permisos.value
        assertEquals(RolEmpleado.ENCARGADO, enc.rol)
        Permiso.entries.forEach { assertTrue(enc.ofrece(it)); assertFalse(enc.pidePin(it)) }
    }

    @Test
    fun `sin PIN del encargado lo crea al entrar como encargado`() = runTest {
        e.almacenPin.pin = null
        vm.cargar()
        assertTrue(vm.estado.value.faltaPinEncargado)
        var entrado = false
        vm.elegir(SesionEncargado.ENCARGADO_ID)
        vm.crearPinEncargado("2468", "2468") { entrado = true }
        assertTrue(entrado)
        assertEquals("2468", e.almacenPin.pin)
        assertEquals(SesionEncargado.ENCARGADO_ID, vm.operador.value?.empleadoId)
        assertFalse(vm.estado.value.faltaPinEncargado)
    }

    @Test
    fun `crear el PIN con dos distintos marca el error y no entra`() = runTest {
        e.almacenPin.pin = null
        vm.cargar()
        vm.elegir(SesionEncargado.ENCARGADO_ID)
        vm.crearPinEncargado("2468", "1357") {}
        assertEquals(listOf("repetido"), vm.erroresPin.value.map { it.campo })
        assertNull(vm.operador.value)
    }
}
