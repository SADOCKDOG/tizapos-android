package es.laterraza.tpv.ui.comandera

import es.laterraza.tpv.data.lan.CuentaDto
import es.laterraza.tpv.data.lan.PUERTO_LAN
import es.laterraza.tpv.data.lan.EmpleadoDto
import es.laterraza.tpv.data.lan.EmpleadosDto
import es.laterraza.tpv.data.lan.LineaBorradorDto
import es.laterraza.tpv.data.lan.SalaDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.YoDto
import es.laterraza.tpv.data.lan.cliente.CartaRespuesta
import es.laterraza.tpv.data.lan.cliente.ErrorComandera
import es.laterraza.tpv.data.lan.cliente.ServicioComandera
import es.laterraza.tpv.data.lan.cliente.TipoErrorComandera
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        override fun huellaGuardada(): String? = null
        override fun direccionGuardada(): Pair<String, Int>? = null
        override suspend fun probarDireccion(host: String, puerto: Int) = false
        override suspend fun cambiarDireccion(host: String, puerto: Int) = Unit
        var emparejado = false
        var estados = ArrayDeque(listOf("pendiente", "aceptado"))
        var consultasEstado = 0
        var consultasComprobar = 0
        var llamadasSesion = 0
        var errorEmpleados: ErrorComandera? = null
        var errorPedir: ErrorComandera? = null
        var errorSesion: ErrorComandera? = null
        var errorComprobar: ErrorComandera? = null
        var olvidado = false
        val empleadosDto = EmpleadosDto(listOf(EmpleadoDto("emp-encargado", "Encargado"), EmpleadoDto("emp-paco", "Paco")), "emp-paco")
        override fun emparejada() = emparejado
        var ultimoQr: DatosQr? = null
        var llamadasPedir = 0
        override suspend fun huellaDe(host: String, puerto: Int): String = "3f9a21c7" + "0".repeat(56)
        override suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String): String {
            ultimoQr = qr
            llamadasPedir++
            errorPedir?.let { throw it }
            return "sol-1"
        }
        override suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String): String {
            consultasEstado++
            if (estados.first() == "error") {
                estados.removeFirst()
                throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
            }
            return estados.removeFirst().also { if (it == "aceptado") emparejado = true }
        }
        override suspend fun empleados(): EmpleadosDto {
            errorEmpleados?.let { throw it }
            return empleadosDto
        }
        override suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto {
            llamadasSesion++
            errorSesion?.let { throw it }
            return SesionDto("ses-1", empleadoId, "Paco", 0L)
        }
        override suspend fun cerrarSesion(sesion: SesionDto) {}
        override suspend fun comprobar(sesion: SesionDto): YoDto {
            consultasComprobar++
            errorComprobar?.let { throw it }
            return YoDto("dev-1", "Móvil", sesion.empleadoId, "Paco")
        }
        override fun dispositivoId(): String? = "dev-1"
        override fun eventos(s: SesionDto): kotlinx.coroutines.flow.Flow<es.laterraza.tpv.data.lan.EventoLan> = kotlinx.coroutines.flow.emptyFlow()
        override suspend fun impresoras(s: SesionDto): es.laterraza.tpv.data.lan.ImpresorasDto = TODO("no se usa en esta prueba")
        override suspend fun sala(s: SesionDto): SalaDto = TODO("no se usa en esta prueba")
        override suspend fun carta(s: SesionDto, etag: String?): CartaRespuesta = TODO("no se usa en esta prueba")
        override suspend fun abrirMesa(s: SesionDto, mesaId: String, comensales: Int?): CuentaDto = TODO("no se usa en esta prueba")
        override suspend fun cuenta(s: SesionDto, id: String): CuentaDto = TODO("no se usa en esta prueba")
        override suspend fun enviar(s: SesionDto, id: String, lineas: List<LineaBorradorDto>): CuentaDto = TODO("no se usa en esta prueba")
        override suspend fun abrirBarra(s: SesionDto, nombre: String, id: String?): CuentaDto = error("no usado")
        override suspend fun marchar(s: SesionDto, id: String, version: Long, paseId: String): CuentaDto = error("no usado")
        override suspend fun precuenta(s: SesionDto, id: String, version: Long): CuentaDto = error("no usado")
        override suspend fun servir(s: SesionDto, id: String, version: Long, lineaId: String): CuentaDto = error("no usado")
        override suspend fun anularLinea(s: SesionDto, id: String, version: Long, lineaId: String, motivoId: String, nota: String?, pin: String?): CuentaDto = error("no usado")
        override suspend fun invitar(s: SesionDto, id: String, version: Long, lineaId: String, motivo: String, pin: String?): CuentaDto = error("no usado")
        override suspend fun anularCuenta(s: SesionDto, id: String, version: Long, motivoId: String, nota: String?, pin: String?): CuentaDto = error("no usado")
        override suspend fun agotado(s: SesionDto, productoId: String, agotado: Boolean): Unit = error("no usado")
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
    fun `un corte de red esperando la aceptación no manda a escanear y sigue hasta aceptar`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.estados = ArrayDeque(listOf("error", "aceptado"))
        vm.leido(qrTexto)
        advanceTimeBy(2_001); runCurrent()
        assertTrue((vm.paso.value as PasoComandera.Esperando).reintentando)
        advanceTimeBy(2_000); runCurrent()
        assertTrue(vm.paso.value is PasoComandera.QuienEres)
    }

    @Test
    fun `sin red pasada la vigencia vuelve a emparejar con un aviso claro`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.estados = ArrayDeque(List(10) { "error" })
        val corto = ComanderaViewModel(servicio, "Xiaomi", esperaMs = 2_000L, vigenciaMs = 6_000L, io = UnconfinedTestDispatcher(programador))
        corto.leido(qrTexto)
        advanceTimeBy(4_001); runCurrent()
        assertTrue(corto.paso.value is PasoComandera.Esperando)
        advanceTimeBy(2_000); runCurrent()
        assertEquals(PasoComandera.Emparejar, corto.paso.value)
        assertEquals("No ha habido conexión con la caja: escanea el QR de nuevo", corto.mensaje.value)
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
    fun `entrar con el PIN, seguir comprobando sin red y cerrar sesión`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        "1234".forEach { vm.teclear(it) }
        vm.entrar()
        val inicio = vm.paso.value as PasoComandera.Inicio
        assertEquals("Paco", inicio.sesion.nombre)

        // La conexión ya no sale de aquí: un corte no cambia el paso, y se sigue comprobando la sesión.
        servicio.errorComprobar = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        advanceTimeBy(30_001); runCurrent()
        assertEquals(inicio, vm.paso.value)
        servicio.errorComprobar = null
        advanceTimeBy(30_000); runCurrent()
        assertEquals(inicio, vm.paso.value)
        assertEquals(2, servicio.consultasComprobar)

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

    private fun entrarComoPaco() {
        servicio.emparejado = true
        "1234".forEach { vm.teclear(it) }
        vm.entrar()
        assertTrue(vm.paso.value is PasoComandera.Inicio)
    }

    @Test
    fun `un PIN de menos de 4 cifras no se envía`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        "123".forEach { vm.teclear(it) }
        vm.entrar()
        assertEquals(0, servicio.llamadasSesion)
        assertEquals("123", (vm.paso.value as PasoComandera.QuienEres).pin)
        vm.teclear('4')
        vm.entrar()
        assertEquals(1, servicio.llamadasSesion)
        vm.cerrarSesion() // para la vigilancia: runTest no acaba con un bucle de delay vivo
    }

    @Test
    fun `el PIN no pasa de 6 cifras ni admite letras`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        "12a3456789".forEach { vm.teclear(it) }
        assertEquals("123456", (vm.paso.value as PasoComandera.QuienEres).pin)
    }

    @Test
    fun `emparejar de nuevo olvida y vuelve al QR`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        servicio.errorEmpleados = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        vm.reintentar()
        assertEquals(PasoComandera.Cargando, vm.paso.value)
        assertEquals("Sin conexión con la caja", vm.mensaje.value)
        vm.emparejarDeNuevo()
        assertTrue(servicio.olvidado)
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
    }

    @Test
    fun `un fallo al cargar los empleados se queda en cargando con el aviso`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        servicio.errorEmpleados = ErrorComandera(TipoErrorComandera.CAJA_DISTINTA, "La caja no es la del QR: no se conecta")
        assertEquals(PasoComandera.Cargando, vm.paso.value)
        assertEquals("La caja no es la del QR: no se conecta", vm.mensaje.value)
        servicio.errorEmpleados = null
        vm.reintentar()
        assertTrue(vm.paso.value is PasoComandera.QuienEres)
    }

    @Test
    fun `sesión caducada al vigilar avisa y recarga la lista`() = runTest(UnconfinedTestDispatcher(programador)) {
        entrarComoPaco()
        servicio.errorComprobar = ErrorComandera(TipoErrorComandera.SESION, "La sesión ha caducado")
        advanceTimeBy(30_001); runCurrent()
        assertTrue(vm.paso.value is PasoComandera.QuienEres)
        assertEquals("La sesión ha caducado", vm.mensaje.value)
        val n = servicio.consultasComprobar
        advanceTimeBy(90_000); runCurrent()
        assertEquals(n, servicio.consultasComprobar)
    }

    @Test
    fun `caja distinta al vigilar no saca de Inicio y sigue comprobando`() = runTest(UnconfinedTestDispatcher(programador)) {
        entrarComoPaco()
        servicio.errorComprobar = ErrorComandera(TipoErrorComandera.CAJA_DISTINTA, "La caja no es la del QR: no se conecta")
        advanceTimeBy(30_001); runCurrent()
        assertTrue(vm.paso.value is PasoComandera.Inicio)
        advanceTimeBy(30_000); runCurrent()
        assertEquals(2, servicio.consultasComprobar)
        vm.cerrarSesion()
    }

    @Test
    fun `tras cerrar sesión se deja de comprobar`() = runTest(UnconfinedTestDispatcher(programador)) {
        entrarComoPaco()
        advanceTimeBy(30_001); runCurrent()
        assertEquals(1, servicio.consultasComprobar)
        vm.cerrarSesion()
        advanceTimeBy(120_000); runCurrent()
        assertEquals(1, servicio.consultasComprobar)
    }

    @Test
    fun `tras aceptar no se vuelve a preguntar`() = runTest(UnconfinedTestDispatcher(programador)) {
        vm.leido(qrTexto)
        advanceTimeBy(4_001); runCurrent()
        assertTrue(vm.paso.value is PasoComandera.QuienEres)
        assertEquals(2, servicio.consultasEstado)
        advanceTimeBy(20_000); runCurrent()
        assertEquals(2, servicio.consultasEstado)
    }

    @Test
    fun `reintentar durante la espera no deja sondeos duplicados`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.estados = ArrayDeque(List(20) { "pendiente" })
        vm.leido(qrTexto)
        vm.reintentar()
        vm.reintentar()
        advanceTimeBy(6_001); runCurrent()
        assertEquals(0, servicio.consultasEstado)
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
    }

    @Test
    fun `caducado vuelve a emparejar con su aviso`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.estados = ArrayDeque(listOf("caducado"))
        vm.leido(qrTexto)
        advanceTimeBy(2_001); runCurrent()
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        assertEquals("El código ha caducado: genera otro en la caja", vm.mensaje.value)
    }

    @Test
    fun `revocado al entrar borra el emparejamiento y vuelve al QR`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        servicio.errorSesion = ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil se ha dado de baja: hay que emparejarlo otra vez")
        "1234".forEach { vm.teclear(it) }
        vm.entrar()
        assertTrue(servicio.olvidado)
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
    }

    @Test
    fun `sin conexión al pedir el emparejamiento se queda en emparejar con el aviso`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.errorPedir = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        vm.leido(qrTexto)
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        assertEquals("Sin conexión con la caja", vm.mensaje.value)
    }

    @Test
    fun `el fallo del escáner avisa`() = runTest(UnconfinedTestDispatcher(programador)) {
        vm.falloEscaner()
        assertEquals("No se ha podido abrir el escáner", vm.mensaje.value)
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

    /** Un ViewModel ya emparejado, con la sesión de Paco abierta, que cuenta lo que se olvida. */
    private fun enInicio(alOlvidar: suspend () -> Unit): ComanderaViewModel {
        servicio.emparejado = true
        val v = ComanderaViewModel(
            servicio, "Xiaomi", esperaMs = 2_000L, comprobarMs = 30_000L,
            io = UnconfinedTestDispatcher(programador), alOlvidar = alOlvidar,
        )
        "1234".forEach { v.teclear(it) }
        v.entrar()
        assertTrue(v.paso.value is PasoComandera.Inicio)
        return v
    }

    @Test
    fun `sesión caducada desde la Sala vuelve a quién eres sin olvidar nada`() = runTest(UnconfinedTestDispatcher(programador)) {
        var olvidados = 0
        val v = enInicio { olvidados++ }
        v.sesionPerdida(ErrorComandera(TipoErrorComandera.SESION, "La sesión ha caducado"))
        assertTrue(v.paso.value is PasoComandera.QuienEres)
        assertEquals("La sesión ha caducado", v.mensaje.value)
        assertEquals(0, olvidados)
        assertFalse(servicio.olvidado)
        // La vigilancia ya no corre: no hay más comprobaciones.
        val n = servicio.consultasComprobar
        advanceTimeBy(90_000); runCurrent()
        assertEquals(n, servicio.consultasComprobar)
    }

    @Test
    fun `revocado desde la Sala olvida el emparejamiento y los borradores`() = runTest(UnconfinedTestDispatcher(programador)) {
        var olvidados = 0
        val v = enInicio { olvidados++ }
        v.sesionPerdida(ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil se ha dado de baja"))
        assertEquals(PasoComandera.Emparejar, v.paso.value)
        assertEquals(1, olvidados)
        assertTrue(servicio.olvidado)
        assertEquals("Este móvil se ha dado de baja", v.mensaje.value)
    }

    @Test
    fun `revocado desde la Sala saca de Inicio al instante aunque olvidar tarde`() = runTest(UnconfinedTestDispatcher(programador)) {
        val puerta = CompletableDeferred<Unit>()
        val v = enInicio { puerta.await() }
        v.sesionPerdida(ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil se ha dado de baja"))
        // La Cuenta deja de componerse (y de observar) antes de que acabe de borrarse el disco.
        assertFalse(v.paso.value is PasoComandera.Inicio)
        puerta.complete(Unit)
        runCurrent()
        assertEquals(PasoComandera.Emparejar, v.paso.value)
    }

    @Test
    fun `dos avisos seguidos de sesión perdida olvidan una sola vez`() = runTest(UnconfinedTestDispatcher(programador)) {
        var olvidados = 0
        val v = enInicio { olvidados++ }
        val e = ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil se ha dado de baja")
        v.sesionPerdida(e)
        v.sesionPerdida(e)
        assertEquals(1, olvidados)
    }

    @Test
    fun `una sesión perdida fuera de Inicio no hace nada`() = runTest(UnconfinedTestDispatcher(programador)) {
        var olvidados = 0
        servicio.emparejado = true
        val v = ComanderaViewModel(servicio, "Xiaomi", io = UnconfinedTestDispatcher(programador), alOlvidar = { olvidados++ })
        val antes = v.paso.value
        v.sesionPerdida(ErrorComandera(TipoErrorComandera.REVOCADO, "x"))
        assertEquals(antes, v.paso.value)
        assertEquals(0, olvidados)
    }

    @Test
    fun `un móvil revocado fuera de la Sala (pantalla de actualizar) vuelve a emparejar y olvida`() = runTest(UnconfinedTestDispatcher(programador)) {
        var olvidados = 0
        servicio.emparejado = true
        val v = ComanderaViewModel(servicio, "Xiaomi", io = UnconfinedTestDispatcher(programador), alOlvidar = { olvidados++ })
        v.movilRevocado(ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil se ha dado de baja"))
        assertEquals(PasoComandera.Emparejar, v.paso.value)
        assertEquals(1, olvidados)
        assertTrue(servicio.olvidado)
        assertEquals("Este móvil se ha dado de baja", v.mensaje.value)
    }

    @Test
    fun `movilRevocado desde Inicio vuelve a emparejar`() = runTest(UnconfinedTestDispatcher(programador)) {
        var olvidados = 0
        val v = enInicio { olvidados++ }
        v.movilRevocado(ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil se ha dado de baja"))
        assertEquals(PasoComandera.Emparejar, v.paso.value)
        assertEquals(1, olvidados)
    }

    @Test
    fun `movilRevocado sin emparejar no hace nada`() = runTest(UnconfinedTestDispatcher(programador)) {
        var olvidados = 0
        val v = ComanderaViewModel(servicio, "Xiaomi", io = UnconfinedTestDispatcher(programador), alOlvidar = { olvidados++ })
        v.movilRevocado(ErrorComandera(TipoErrorComandera.REVOCADO, "x"))
        assertEquals(0, olvidados)
    }

    @Test
    fun `emparejar de nuevo también olvida los borradores`() = runTest(UnconfinedTestDispatcher(programador)) {
        var olvidados = 0
        servicio.emparejado = true
        val v = ComanderaViewModel(servicio, "Xiaomi", io = UnconfinedTestDispatcher(programador), alOlvidar = { olvidados++ })
        v.emparejarDeNuevo()
        assertEquals(1, olvidados)
        assertEquals(PasoComandera.Emparejar, v.paso.value)
    }

    @Test
    fun `revocado al vigilar olvida los borradores`() = runTest(UnconfinedTestDispatcher(programador)) {
        var olvidados = 0
        enInicio { olvidados++ }
        servicio.errorComprobar = ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil se ha dado de baja")
        advanceTimeBy(30_001); runCurrent()
        assertEquals(1, olvidados)
    }

    @Test
    fun `con código - dirección y código, se enseña la huella y al confirmar se pide el emparejamiento`() = runTest(UnconfinedTestDispatcher(programador)) {
        vm.abrirCodigo()
        vm.comprobarCodigo("192.168.1.20", "k7m4-q2xp")
        val p = vm.paso.value as PasoComandera.ConfirmarHuella
        assertEquals("192.168.1.20", p.host)
        assertEquals(PUERTO_LAN, p.puerto)
        assertEquals("K7M4Q2XP", p.codigo)
        vm.confirmarHuella()
        assertEquals("K7M4Q2XP", servicio.ultimoQr!!.codigo)
        assertEquals(p.huella, servicio.ultimoQr!!.huella)
        assertTrue(vm.paso.value is PasoComandera.Esperando)
        vm.cancelarEspera()
    }

    @Test
    fun `si la huella no coincide no se envía nada`() = runTest(UnconfinedTestDispatcher(programador)) {
        vm.abrirCodigo()
        vm.comprobarCodigo("192.168.1.20:8443", "K7M4Q2XP")
        vm.huellaNoCoincide()
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        assertNull(servicio.ultimoQr)
    }

    @Test
    fun `dirección o código mal escritos se dicen sin conectar`() = runTest(UnconfinedTestDispatcher(programador)) {
        vm.abrirCodigo()
        vm.comprobarCodigo("caja", "K7M4Q2XP")
        assertEquals("Revisa la dirección: 192.168.1.20 o 192.168.1.20:8443", (vm.paso.value as PasoComandera.Codigo).error)
        vm.comprobarCodigo("192.168.1.20", "K7M")
        assertEquals("El código son 8 letras y números", (vm.paso.value as PasoComandera.Codigo).error)
    }

    @Test
    fun `el código no sale en el texto del estado`() = runTest(UnconfinedTestDispatcher(programador)) {
        val p = PasoComandera.ConfirmarHuella("192.168.1.20", 8443, "ab".repeat(32), "K7M4Q2XP")
        assertFalse(p.toString().contains("K7M4"))
    }

    @Test
    fun `un código rechazado al confirmar vuelve a pedir el código con el mensaje y no reenvía`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.errorPedir = ErrorComandera(TipoErrorComandera.RECHAZO, "El código ha caducado: genera otro en la caja")
        vm.abrirCodigo()
        vm.comprobarCodigo("192.168.1.20", "K7M4Q2XP")
        vm.confirmarHuella()
        assertEquals(PasoComandera.Codigo("El código ha caducado: genera otro en la caja"), vm.paso.value)
        vm.confirmarHuella()
        assertEquals(1, servicio.llamadasPedir)
    }

    private val sinConexion = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
    private var busquedas = 0

    /** Un ViewModel ya emparejado que busca la caja con [buscar] y cuenta las búsquedas. */
    private fun conBusqueda(buscar: suspend () -> Boolean): ComanderaViewModel {
        servicio.emparejado = true
        return ComanderaViewModel(
            servicio, "Xiaomi", io = UnconfinedTestDispatcher(programador),
            buscar = {
                busquedas++
                buscar()
            },
        )
    }

    @Test
    fun `sin conexión al cargar los empleados busca la caja y, si la encuentra, carga enseguida`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.errorEmpleados = sinConexion
        val v = conBusqueda {
            servicio.errorEmpleados = null
            true
        }
        assertTrue(v.paso.value is PasoComandera.QuienEres)
        assertEquals(1, busquedas)
        assertNull("no hay nada que avisar", v.mensaje.value)
    }

    @Test
    fun `si la búsqueda no encuentra la caja se queda el error de siempre`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.errorEmpleados = sinConexion
        val v = conBusqueda { false }
        assertEquals(1, busquedas)
        assertEquals(PasoComandera.Cargando, v.paso.value)
        assertEquals("Sin conexión con la caja", v.mensaje.value)
    }

    @Test
    fun `un fallo de la búsqueda es silencioso`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.errorEmpleados = sinConexion
        val v = conBusqueda { error("Keystore") }
        assertEquals(PasoComandera.Cargando, v.paso.value)
        assertEquals("Sin conexión con la caja", v.mensaje.value)
    }

    @Test
    fun `si la caja sigue sin responder tras encontrarla avisa y no busca otra vez`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.errorEmpleados = sinConexion
        val v = conBusqueda { true }
        assertEquals(1, busquedas)
        assertEquals(PasoComandera.Cargando, v.paso.value)
        assertEquals("Sin conexión con la caja", v.mensaje.value)
    }

    @Test
    fun `otros errores al cargar no buscan`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.errorEmpleados = ErrorComandera(TipoErrorComandera.CAJA_DISTINTA, "La caja no es la del QR: no se conecta")
        val v = conBusqueda { true }
        assertEquals(0, busquedas)
        assertEquals("La caja no es la del QR: no se conecta", v.mensaje.value)
    }

    @Test
    fun `reintentar mientras busca cancela esa búsqueda y lanza otra, nunca dos a la vez`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.errorEmpleados = sinConexion
        var activas = 0
        var maximo = 0
        val v = conBusqueda {
            maximo = maxOf(maximo, ++activas)
            try {
                awaitCancellation()
            } finally {
                activas--
            }
        }
        v.reintentar()
        assertEquals(2, busquedas)
        assertEquals(1, activas)
        assertEquals(1, maximo)
        v.emparejarDeNuevo()
        assertEquals(0, activas)
    }

    @Test
    fun `sin conexión al entrar enseña el error en el acto, busca y nunca reenvía el PIN`() = runTest(UnconfinedTestDispatcher(programador)) {
        val puerta = CompletableDeferred<Boolean>()
        val v = conBusqueda { puerta.await() }
        servicio.errorSesion = sinConexion
        "1234".forEach { v.teclear(it) }
        v.entrar()
        assertEquals(1, busquedas)
        val mientras = v.paso.value as PasoComandera.QuienEres
        assertEquals("Sin conexión con la caja", mientras.error)
        assertFalse("se puede seguir tecleando", mientras.entrando)
        assertEquals("", mientras.pin)

        servicio.errorSesion = null
        puerta.complete(true)
        runCurrent()
        val q = v.paso.value as PasoComandera.QuienEres
        assertEquals("Caja encontrada: vuelve a escribir el PIN", q.error)
        assertEquals("", q.pin)
        assertEquals("el PIN solo se envía si el camarero lo vuelve a escribir", 1, servicio.llamadasSesion)
    }

    @Test
    fun `si al entrar no encuentra la caja se queda el error de conexión`() = runTest(UnconfinedTestDispatcher(programador)) {
        val v = conBusqueda { false }
        servicio.errorSesion = sinConexion
        "1234".forEach { v.teclear(it) }
        v.entrar()
        assertEquals("Sin conexión con la caja", (v.paso.value as PasoComandera.QuienEres).error)
        assertEquals(1, servicio.llamadasSesion)
    }

    @Test
    fun `encontrar la caja no pisa lo que el camarero ya está tecleando`() = runTest(UnconfinedTestDispatcher(programador)) {
        val puerta = CompletableDeferred<Boolean>()
        val v = conBusqueda { puerta.await() }
        servicio.errorSesion = sinConexion
        "1234".forEach { v.teclear(it) }
        v.entrar()
        v.teclear('5')
        puerta.complete(true)
        runCurrent()
        val q = v.paso.value as PasoComandera.QuienEres
        assertEquals("5", q.pin)
        assertNull(q.error)
    }

    @Test
    fun `volver a entrar mientras busca cancela la búsqueda`() = runTest(UnconfinedTestDispatcher(programador)) {
        var activas = 0
        val v = conBusqueda {
            activas++
            try {
                awaitCancellation()
            } finally {
                activas--
            }
        }
        servicio.errorSesion = sinConexion
        "1234".forEach { v.teclear(it) }
        v.entrar()
        assertEquals(1, activas)
        servicio.errorSesion = null
        "1234".forEach { v.teclear(it) }
        v.entrar()
        assertEquals(0, activas)
        assertTrue(v.paso.value is PasoComandera.Inicio)
        v.cerrarSesion()
    }

    @Test
    fun `un PIN incorrecto no busca la caja`() = runTest(UnconfinedTestDispatcher(programador)) {
        val v = conBusqueda { true }
        servicio.errorSesion = ErrorComandera(TipoErrorComandera.PIN, "PIN incorrecto")
        "9999".forEach { v.teclear(it) }
        v.entrar()
        assertEquals(0, busquedas)
        assertEquals("PIN incorrecto", (v.paso.value as PasoComandera.QuienEres).error)
    }
}
