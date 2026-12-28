package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.gestion.EstadoPin
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GestionViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()
    private val vm by lazy { GestionViewModel(casosGestion(e)) }

    @Test
    fun `la primera vez pide crear el PIN y luego entra`() = runTest {
        assertEquals(PasoPin.CREAR, vm.paso.value)
        vm.crear("1234", "1234")
        assertEquals(PasoPin.DENTRO, vm.paso.value)
    }

    @Test
    fun `con PIN lo pide y uno mal dice PIN incorrecto`() = runTest {
        e.almacenPin.pin = "1234"
        assertEquals(PasoPin.PEDIR, vm.paso.value)
        vm.entrar("0000")
        assertEquals("PIN incorrecto", vm.mensaje.value)
        assertEquals(PasoPin.PEDIR, vm.paso.value)
        vm.entrar("1234")
        assertEquals(PasoPin.DENTRO, vm.paso.value)
    }

    @Test
    fun `a los 5 minutos sin tocar vuelve a pedir el PIN, y al salir se cierra`() = runTest {
        e.almacenPin.pin = "1234"
        vm.entrar("1234")
        e.reloj.ts += 5 * 60_000
        vm.comprobarSesion()
        assertEquals(PasoPin.PEDIR, vm.paso.value)
        vm.entrar("1234")
        vm.salir()
        assertFalse(e.sesion.activa())
    }

    @Test
    fun `con el cierre guardado a 10 minutos a los 5 sigue dentro y a los 10 pide el PIN`() = runTest {
        e.ajustes.guardar(Ajuste.CIERRE_GESTION_MIN, "10")
        e.almacenPin.pin = "1234"
        vm.entrar("1234")
        assertEquals(10, vm.minutosCierre.value)
        e.reloj.ts += 5 * 60_000
        vm.comprobarSesion()
        assertEquals(PasoPin.DENTRO, vm.paso.value)
        e.reloj.ts += 5 * 60_000
        vm.comprobarSesion()
        assertEquals(PasoPin.PEDIR, vm.paso.value)
    }

    @Test
    fun `cambiar el cierre desde Permisos lo guarda y lo enseña`() = runTest {
        e.almacenPin.pin = "1234"
        vm.entrar("1234")
        assertEquals(5, vm.minutosCierre.value)
        vm.cambiarCierre(2)
        assertEquals(2, vm.minutosCierre.value)
        assertEquals("2", e.ajustes.valor(Ajuste.CIERRE_GESTION_MIN))
        e.reloj.ts += 2 * 60_000
        vm.comprobarSesion()
        assertEquals(PasoPin.PEDIR, vm.paso.value)
    }

    @Test
    fun `sin PIN creado nunca se pide, entrar no verifica y lleva a crear`() = runTest {
        assertEquals(PasoPin.CREAR, vm.paso.value)
        vm.entrar("1234")
        assertEquals(PasoPin.CREAR, vm.paso.value)
        assertNull(vm.mensaje.value)
        assertEquals(EstadoPin(), e.almacenPin.estadoGuardado) // ni un fallo contado
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `si el PIN se borra con la sesión caducada, el paso es crear y no pedir`() = runTest {
        e.almacenPin.pin = "1234"
        vm.entrar("1234")
        e.almacenPin.olvidar() // el receptor de adb
        e.reloj.ts += 5 * 60_000
        vm.comprobarSesion()
        assertEquals(PasoPin.CREAR, vm.paso.value)
    }

    @Test
    fun `reabrir recalcula el paso, con la sesión viva entra directo y sin ella pide`() = runTest {
        e.almacenPin.pin = "1234"
        vm.entrar("1234")
        vm.salir()
        vm.reabrir()
        assertEquals(PasoPin.PEDIR, vm.paso.value)
        e.sesion.abrir()
        vm.reabrir()
        assertEquals(PasoPin.DENTRO, vm.paso.value)
    }

    @Test
    fun `crear con dos PIN distintos marca el segundo y no entra`() = runTest {
        vm.crear("1234", "4321")
        assertEquals(PasoPin.CREAR, vm.paso.value)
        assertEquals(listOf("repetido"), vm.erroresPin.value.map { it.campo })
    }

    @Test
    fun `si ya hay PIN, crear no lo pisa y pasa a pedir`() = runTest {
        assertEquals(PasoPin.CREAR, vm.paso.value)
        e.almacenPin.pin = "9999"
        vm.crear("1234", "1234")
        assertEquals(PasoPin.PEDIR, vm.paso.value)
        assertEquals("9999", e.almacenPin.pin)
    }

    @Test
    fun `mientras se verifica el botón queda ocupado y un segundo toque no cuenta`() = runTest {
        e.almacenPin.pin = "1234"
        val puerta = CompletableDeferred<Unit>()
        var comprobaciones = 0
        val lento = object : AlmacenPin by e.almacenPin {
            override suspend fun comprueba(pin: String): Boolean {
                comprobaciones++
                puerta.await()
                return e.almacenPin.comprueba(pin)
            }
        }
        val vmLento = GestionViewModel(casosGestion(e, lento))
        vmLento.entrar("1234")
        assertTrue(vmLento.verificando.value)
        vmLento.entrar("1234")
        assertEquals(1, comprobaciones)
        assertEquals(PasoPin.PEDIR, vmLento.paso.value)

        puerta.complete(Unit)
        assertFalse(vmLento.verificando.value)
        assertEquals(PasoPin.DENTRO, vmLento.paso.value)
    }

    @Test
    fun `tocar con la sesión caducada pide el PIN al momento, sin esperar al tic`() = runTest {
        e.almacenPin.pin = "1234"
        vm.entrar("1234")
        e.reloj.ts += 5 * 60_000
        vm.tocar()
        assertEquals(PasoPin.PEDIR, vm.paso.value)
    }

    @Test
    fun `si la sesión deja de estar activa estando dentro, el paso vuelve a pedir`() = runTest {
        e.almacenPin.pin = "1234"
        vm.entrar("1234")
        assertEquals(PasoPin.DENTRO, vm.paso.value)
        e.sesion.cerrar()
        assertEquals(PasoPin.PEDIR, vm.paso.value)
    }

    @Test
    fun `reabrir sin sesión no deja el paso en DENTRO mientras averigua`() = runTest {
        e.almacenPin.pin = "1234"
        vm.entrar("1234")
        val puerta = CompletableDeferred<Unit>()
        val lento = object : AlmacenPin by e.almacenPin {
            override suspend fun hayPin(): Boolean {
                puerta.await()
                return e.almacenPin.hayPin()
            }
        }
        val vmNuevo = GestionViewModel(casosGestion(e, lento)) // sesión viva: DENTRO
        assertEquals(PasoPin.DENTRO, vmNuevo.paso.value)
        e.reloj.ts += 5 * 60_000 // caduca; el ViewModel sigue en DENTRO
        vmNuevo.reabrir()
        assertEquals(PasoPin.CARGANDO, vmNuevo.paso.value)
        puerta.complete(Unit)
        assertEquals(PasoPin.PEDIR, vmNuevo.paso.value)
    }

    // Con alguien identificado en la tablet (spec §3)

    private val vmTablet by lazy { GestionViewModel(casosGestion(e), e.sesionTablet::abrirGestion) }

    @Test
    fun `con el encargado identificado en la tablet entra sin PIN`() = runTest {
        e.almacenPin.pin = "1234"
        e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "1234")
        e.sesion.cerrar() // salió de Gestión antes
        assertEquals(PasoPin.DENTRO, vmTablet.paso.value)
        vmTablet.salir()
        vmTablet.reabrir()
        assertEquals(PasoPin.DENTRO, vmTablet.paso.value)
    }

    @Test
    fun `con el encargado identificado Gestión no caduca antes que la tablet`() = runTest {
        e.almacenPin.pin = "1234"
        e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "1234")
        assertEquals(PasoPin.DENTRO, vmTablet.paso.value)
        e.reloj.ts += 6 * 60_000
        vmTablet.comprobarSesion()
        assertEquals(PasoPin.DENTRO, vmTablet.paso.value)
        assertTrue(e.sesion.activa())
        // Caducada la tablet (10 minutos sin tocar), ya pide el PIN.
        e.reloj.ts += 10 * 60_000
        vmTablet.comprobarSesion()
        assertEquals(PasoPin.PEDIR, vmTablet.paso.value)
    }

    @Test
    fun `con Gestión abierta y sin tocar nada la sesión del encargado se cierra a los 10 minutos`() = runTest {
        e.almacenPin.pin = "1234"
        e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "1234")
        assertEquals(PasoPin.DENTRO, vmTablet.paso.value)
        // Como en la tablet: cada 10 segundos miran las dos, Gestión y la raíz.
        repeat(59) {
            e.reloj.ts += 10_000
            vmTablet.comprobarSesion()
            e.sesionTablet.comprobar()
        }
        assertEquals(PasoPin.DENTRO, vmTablet.paso.value)
        e.reloj.ts += 10_000
        vmTablet.comprobarSesion()
        e.sesionTablet.comprobar()
        assertNull(e.sesionTablet.operador.value)
        assertFalse(e.sesion.activa())
        assertEquals(PasoPin.PEDIR, vmTablet.paso.value)
    }

    @Test
    fun `tocando Gestión de vez en cuando la sesión del encargado sigue`() = runTest {
        e.almacenPin.pin = "1234"
        e.sesionTablet.entrar(SesionEncargado.ENCARGADO_ID, "1234")
        assertEquals(PasoPin.DENTRO, vmTablet.paso.value)
        repeat(4) {
            e.reloj.ts += 9 * 60_000
            vmTablet.comprobarSesion()
            e.sesionTablet.comprobar()
            e.sesionTablet.tocar() // la raíz ve cada toque, también los de Gestión
            vmTablet.tocar()
        }
        assertEquals(PasoPin.DENTRO, vmTablet.paso.value)
        assertEquals(SesionEncargado.ENCARGADO_ID, e.sesionTablet.operador.value?.empleadoId)
    }

    @Test
    fun `con un camarero identificado Gestión pide el PIN`() = runTest {
        e.almacenPin.pin = "1234"
        e.sesion.abrir()
        val paco = e.personal.alta("Paco", "5678", "5678")
        e.sesion.cerrar()
        e.sesionTablet.entrar(paco, "5678")
        assertEquals(PasoPin.PEDIR, vmTablet.paso.value)
    }

    @Test
    fun `permisos y cambiar PIN`() = runTest {
        vm.crear("1234", "1234")
        assertTrue(vm.camarerosMarcanAgotado.value)
        vm.cambiarPermiso(false)
        assertFalse(vm.camarerosMarcanAgotado.value)
        vm.cambiarPin("1234", "5678", "5678")
        assertEquals("5678", e.almacenPin.pin)
        assertEquals(1, vm.pinCambiado.value)
    }

    @Test
    fun `cambiar PIN con el actual mal o el nuevo mal formado no lo cambia`() = runTest {
        vm.crear("1234", "1234")
        vm.cambiarPin("0000", "5678", "5678")
        assertEquals("PIN incorrecto", vm.mensaje.value)
        assertEquals("1234", e.almacenPin.pin)
        vm.cambiarPin("1234", "56", "56")
        assertEquals("1234", e.almacenPin.pin)
        assertTrue(vm.erroresPin.value.any { it.campo == "pin" })
        assertEquals(0, vm.pinCambiado.value)
    }

    @Test
    fun `avisa si la hora es anterior a la última venta`() = runTest {
        e.ventas.ultima = e.reloj.ts + 3_600_000
        vm.revisarReloj()
        assertTrue(vm.avisoReloj.value!!.startsWith("La hora de la tablet es anterior a la última venta"))
    }

    @Test
    fun `sin venta posterior al reloj no hay aviso`() = runTest {
        e.ventas.ultima = e.reloj.ts - 1
        vm.revisarReloj()
        assertNull(vm.avisoReloj.value)
    }

    @Test
    fun `un desfase de un minuto con la última venta no avisa`() = runTest {
        e.ventas.ultima = e.reloj.ts + 60_000
        vm.revisarReloj()
        assertNull(vm.avisoReloj.value)
    }
}
