package es.laterraza.tpv.ui.comandera

import es.laterraza.tpv.data.lan.EmpleadoDto
import es.laterraza.tpv.data.lan.EmpleadosDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.YoDto
import es.laterraza.tpv.data.lan.cliente.ErrorComandera
import es.laterraza.tpv.data.lan.cliente.ServicioComandera
import es.laterraza.tpv.data.lan.cliente.TipoErrorComandera
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ComanderaViewModelTest {

    private val programador = TestCoroutineScheduler()

    @get:Rule
    val main = ReglaMain(UnconfinedTestDispatcher(programador))

    private val qrTexto = DatosQr("192.168.1.10", 8443, "ab".repeat(32), "codigo").texto()
    private val sesionPaco = SesionDto("ses-1", "emp-paco", "Paco", 0L)

    private class Falso : ServicioComandera {
        var emparejado = false
        var estados = ArrayDeque(listOf("pendiente", "aceptado"))
        var consultasEstado = 0
        var errorSesion: ErrorComandera? = null
        var errorComprobar: ErrorComandera? = null
        var olvidado = false
        val empleadosDto = EmpleadosDto(listOf(EmpleadoDto("emp-encargado", "Encargado"), EmpleadoDto("emp-paco", "Paco")), "emp-paco")
        override fun emparejada() = emparejado
        override suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String) = "sol-1"
        override suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String): String {
            consultasEstado++
            return estados.removeFirst().also { if (it == "aceptado") emparejado = true }
        }
        override suspend fun empleados() = empleadosDto
        override suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto {
            errorSesion?.let { throw it }
            return SesionDto("ses-1", empleadoId, "Paco", 0L)
        }
        override suspend fun cerrarSesion(sesion: SesionDto) {}
        override suspend fun comprobar(sesion: SesionDto): YoDto {
            errorComprobar?.let { throw it }
            return YoDto("dev-1", "Móvil", sesion.empleadoId, "Paco")
        }
        override fun olvidar() {
            olvidado = true
            emparejado = false
        }
    }

    private val servicio = Falso()
    private val vm by lazy {
        ComanderaViewModel(servicio, "Xiaomi", esperaMs = 2_000L, comprobarMs = 30_000L, io = UnconfinedTestDispatcher(programador))
    }

    @Test
    fun `sin emparejar pide el QR, espera la aceptación y pasa a quién eres`() = runTest(UnconfinedTestDispatcher(programador)) {
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        vm.leido(qrTexto)
        assertTrue(vm.paso.value is PasoComandera.Esperando)
        advanceTimeBy(2_001); runCurrent()
        assertTrue(vm.paso.value is PasoComandera.Esperando)
        advanceTimeBy(2_000); runCurrent()
        val q = vm.paso.value as PasoComandera.QuienEres
        assertEquals("emp-paco", q.elegido)
        assertEquals(listOf("Encargado", "Paco"), q.empleados.map { it.nombre })
    }

    @Test
    fun `un QR que no es de la caja avisa`() = runTest(UnconfinedTestDispatcher(programador)) {
        vm.leido("https://ejemplo.es")
        assertEquals("Ese QR no es el de la caja", vm.mensaje.value)
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
    }

    @Test
    fun `rechazado vuelve a emparejar con el aviso`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.estados = ArrayDeque(listOf("rechazado"))
        vm.leido(qrTexto)
        advanceTimeBy(2_001); runCurrent()
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        assertEquals("La caja ha rechazado el emparejamiento", vm.mensaje.value)
    }

    @Test
    fun `entrar con el PIN, vigilar la conexión y cerrar sesión`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        "1234".forEach { vm.teclear(it) }
        vm.entrar()
        val inicio = vm.paso.value as PasoComandera.Inicio
        assertEquals("Paco", inicio.sesion.nombre)
        assertTrue(inicio.conectado)

        servicio.errorComprobar = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        advanceTimeBy(30_001); runCurrent()
        assertEquals(false, (vm.paso.value as PasoComandera.Inicio).conectado)
        servicio.errorComprobar = null
        advanceTimeBy(30_000); runCurrent()
        assertEquals(true, (vm.paso.value as PasoComandera.Inicio).conectado)

        vm.cerrarSesion()
        assertTrue(vm.paso.value is PasoComandera.QuienEres)
    }

    @Test
    fun `PIN malo deja el error y limpia el PIN`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        servicio.errorSesion = ErrorComandera(TipoErrorComandera.RECHAZO, "PIN incorrecto")
        "9999".forEach { vm.teclear(it) }
        vm.entrar()
        val q = vm.paso.value as PasoComandera.QuienEres
        assertEquals("PIN incorrecto", q.error)
        assertEquals("", q.pin)
    }

    @Test
    fun `revocado borra el emparejamiento y vuelve al QR`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        "1234".forEach { vm.teclear(it) }
        vm.entrar()
        servicio.errorComprobar = ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil se ha dado de baja: hay que emparejarlo otra vez")
        advanceTimeBy(30_001); runCurrent()
        assertTrue(servicio.olvidado)
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        assertEquals("Este móvil se ha dado de baja: hay que emparejarlo otra vez", vm.mensaje.value)
    }

    @Test
    fun `cancelar la espera vuelve a emparejar y deja de consultar`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.estados = ArrayDeque(List(10) { "pendiente" })
        vm.leido(qrTexto)
        advanceTimeBy(2_001); runCurrent()
        assertEquals(1, servicio.consultasEstado)
        vm.cancelarEspera()
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        advanceTimeBy(10_000); runCurrent()
        assertEquals(1, servicio.consultasEstado)
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
    }

    @Test
    fun `cancelar la espera fuera de la espera no hace nada`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        val antes = vm.paso.value
        vm.cancelarEspera()
        assertEquals(antes, vm.paso.value)
        assertTrue(vm.paso.value is PasoComandera.QuienEres)
    }

    @Test
    fun `limpiar el PIN lo vacía sin salir de quién eres`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        "123".forEach { vm.teclear(it) }
        assertEquals("123", (vm.paso.value as PasoComandera.QuienEres).pin)
        vm.limpiarPin()
        val q = vm.paso.value as PasoComandera.QuienEres
        assertEquals("", q.pin)
        assertEquals("emp-paco", q.elegido)
    }

    @Test
    fun `tras entrar bien y cerrar sesión el PIN no queda`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        "1234".forEach { vm.teclear(it) }
        vm.entrar()
        assertTrue(vm.paso.value is PasoComandera.Inicio)
        vm.cerrarSesion()
        assertEquals("", (vm.paso.value as PasoComandera.QuienEres).pin)
    }

    @Test
    fun `el texto de los estados no enseña el PIN ni el QR`() {
        val q = PasoComandera.QuienEres(emptyList(), "emp-paco", pin = "1234")
        assertFalse(q.toString().contains("1234"))
        val dq = DatosQr("192.168.1.10", 8443, "ab".repeat(32), "codigo-secreto")
        val e = PasoComandera.Esperando(dq, "sol-1")
        assertFalse(e.toString().contains("codigo-secreto"))
        assertFalse(e.toString().contains("192.168.1.10"))
        assertFalse(PasoComandera.Inicio(sesionPaco).toString().contains("ses-1"))
    }
}
