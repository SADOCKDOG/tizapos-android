package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.pantalla.EstadoConexion
import es.laterraza.tpv.application.pantalla.cartaVigente
import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.data.lan.CartaVigenteDto
import es.laterraza.tpv.data.lan.CuentaDto
import es.laterraza.tpv.data.lan.EmpleadosDto
import es.laterraza.tpv.data.lan.EventoLan
import es.laterraza.tpv.data.lan.ImpresoraLanDto
import es.laterraza.tpv.data.lan.ImpresorasDto
import es.laterraza.tpv.data.lan.LineaBorradorDto
import es.laterraza.tpv.data.lan.SalaDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.YoDto
import es.laterraza.tpv.data.lan.aDominio
import es.laterraza.tpv.data.lan.aDto
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.application.pantalla.CartaVigente
import es.laterraza.tpv.domain.cuenta.Cuenta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class PuertosRemotosTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private val e = Escenario()
    private val paco = Actor("emp-paco", "dev-1")
    private var sesion = SesionDto("tok-s", "emp-paco", "Paco", Long.MAX_VALUE)
    private var perdida: ErrorComandera? = null

    /** El Core simulado: usa los casos de uso del Escenario y el mismo mapeo que la red. */
    private inner class CoreFalso : ServicioComandera {
        override fun huellaGuardada(): String? = null
        override fun direccionGuardada(): Pair<String, Int>? = null
        override suspend fun probarDireccion(host: String, puerto: Int) = false
        override suspend fun cambiarDireccion(host: String, puerto: Int) = Unit
        var fallo: ErrorComandera? = null
        var fallosDeCarta = 0
        var cartasPedidas = 0
        var sinProductoId: String? = null
        var perderRespuestaDelEnvio = false
        var estadoRaro = false
        val envios = mutableListOf<List<LineaBorradorDto>>()
        var salasPedidas = 0
        var salaSinCuentas = false
        var cancelarSala = false
        val idsDeBarra = mutableListOf<String?>()
        val etagsPedidos = mutableListOf<String?>()
        var cuentasPedidas = 0

        /** Lo que manda la caja por el canal; `EventoLan("corte")` lo corta como una caída de la red. */
        val canalCaja = MutableSharedFlow<EventoLan>(extraBufferCapacity = 64)
        override fun eventos(s: SesionDto): Flow<EventoLan> = canalCaja.map {
            if (it.tipo == "corte") throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
            it
        }
        override fun emparejada() = true
        override fun dispositivoId() = "dev-1"
        override suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String) = TODO()
        override suspend fun huellaDe(host: String, puerto: Int): String = TODO()
        override suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String) = TODO()
        override suspend fun empleados(): EmpleadosDto = TODO()
        override suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto = TODO()
        override suspend fun cerrarSesion(sesion: SesionDto) = Unit
        override suspend fun comprobar(sesion: SesionDto): YoDto = TODO()
        /** Error que lanza la orden de ese nombre ("marchar", "anularLinea"...). */
        val errorEn = mutableMapOf<String, ErrorComandera>()
        var sinRed = false
        var noModificada = false
        var sinMotivos = false
        var pasesExtra: Map<String, Pase> = emptyMap()
        val ordenes = mutableListOf<String>()
        val agotadosPedidos = mutableListOf<Pair<String, Boolean>>()

        /** Una orden directa simulada: la cuenta sube de versión en la caja y se devuelve. */
        private suspend fun orden(nombre: String, id: String): CuentaDto {
            errorEn[nombre]?.let { throw it }
            if (sinRed) throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
            ordenes += nombre
            val nueva = e.cuenta(id).let { it.copy(version = it.version + 1) }
            e.cuentas.cuentas.value = e.cuentas.cuentas.value + (id to nueva)
            return nueva.aDto()
        }
        override suspend fun abrirBarra(s: SesionDto, nombre: String, id: String?): CuentaDto {
            idsDeBarra += id
            errorEn["abrirBarra"]?.let { throw it }
            return e.abrirBarra(nombre, por = paco, id = id).aDto()
        }
        override suspend fun marchar(s: SesionDto, id: String, version: Long, paseId: String) = orden("marchar", id)
        override suspend fun precuenta(s: SesionDto, id: String, version: Long) = orden("precuenta", id)
        override suspend fun servir(s: SesionDto, id: String, version: Long, lineaId: String) = orden("servir", id)
        override suspend fun anularLinea(s: SesionDto, id: String, version: Long, lineaId: String, motivoId: String, nota: String?, pin: String?) =
            orden("anularLinea", id)
        override suspend fun invitar(s: SesionDto, id: String, version: Long, lineaId: String, motivo: String, pin: String?) =
            orden("invitar", id)
        override suspend fun anularCuenta(s: SesionDto, id: String, version: Long, motivoId: String, nota: String?, pin: String?) =
            orden("anularCuenta", id)
        override suspend fun agotado(s: SesionDto, productoId: String, agotado: Boolean) {
            errorEn["agotado"]?.let { throw it }
            if (sinRed) throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
            agotadosPedidos += productoId to agotado
        }
        override fun olvidar() = Unit
        var impresorasCaja = ImpresorasDto(emptyList())
        var impresorasPedidas = 0
        override suspend fun impresoras(s: SesionDto): ImpresorasDto {
            impresorasPedidas++
            fallo?.let { throw it }
            return impresorasCaja
        }
        override suspend fun sala(s: SesionDto): SalaDto {
            salasPedidas++
            fallo?.let { throw it }
            if (cancelarSala) {
                cancelarSala = false
                throw CancellationException("El cliente HTTP se ha cerrado")
            }
            return e.catalogo.observarSala().first().aDto(if (salaSinCuentas) emptyList() else e.cuentas.abiertas(), e.catalogo.pases() + pasesExtra, if (sinMotivos) emptyList() else e.catalogo.motivosAnulacion())
        }
        override suspend fun carta(s: SesionDto, etag: String?): CartaRespuesta {
            val v = cartaVigente(e.catalogo.observarCarta().first(), Franja.FUERA_DE_SERVICIO.copy(conCocina = true), e.catalogo.puestos(), emptySet(), emptySet(), false)
            cartasPedidas++
            etagsPedidos += etag
            // La caja contesta 304: la carta no ha cambiado desde ese etag.
            if (noModificada && etag != null) return CartaRespuesta(etag, null)
            if (fallosDeCarta > 0) {
                fallosDeCarta--
                throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
            }
            val sin = sinProductoId
            val servida = if (sin == null) v else v.copy(
                carta = v.carta.copy(productos = v.carta.productos.filter { it.id != sin }),
                completa = v.completa.copy(productos = v.completa.productos.filter { it.id != sin }),
            )
            return CartaRespuesta("e1", servida.aDto())
        }
        override suspend fun abrirMesa(s: SesionDto, mesaId: String, comensales: Int?): CuentaDto = try {
            e.abrirMesa(mesaId, comensales, por = paco).aDto()
        } catch (x: ErrorCuenta.MesaOcupada) {
            throw ErrorComandera(TipoErrorComandera.MESA_OCUPADA, x.message.orEmpty(), e.cuentas.abiertaDeMesa(mesaId)!!.id)
        }
        override suspend fun cuenta(s: SesionDto, id: String): CuentaDto {
            cuentasPedidas++
            fallo?.let { throw it }
            errorEn["cuenta"]?.let { throw it }
            return e.cuenta(id).aDto().let { if (estadoRaro) it.copy(estado = "DESCONOCIDO") else it }
        }
        override suspend fun enviar(s: SesionDto, id: String, lineas: List<LineaBorradorDto>): CuentaDto {
            fallo?.let { throw it }
            envios += lineas
            return try {
                val dto = e.enviarDesdeComandera(id, lineas.map { it.aDominio() }, paco).aDto()
                if (perderRespuestaDelEnvio) throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
                if (estadoRaro) dto.copy(estado = "DESCONOCIDO") else dto
            } catch (x: ErrorCuenta.LineaNoDisponible) {
                throw ErrorComandera(TipoErrorComandera.NO_DISPONIBLE, x.message.orEmpty(), x.lineaId)
            }
        }
    }

    private val core = CoreFalso()
    private val cifrador = object : Cifrador {
        override fun cifrar(datos: ByteArray) = datos
        override fun descifrar(datos: ByteArray): ByteArray {
            if (fallaElKeystore) throw IllegalStateException("Keystore")
            return datos
        }
    }
    private var fallaElKeystore = false
    private val borradores by lazy { AlmacenBorradores(carpeta.root, cifrador) { e.reloj.ts } }
    private var n = 0

    private fun kotlinx.coroutines.test.TestScope.sesionRemota() =
        SesionRemota(core, { sesion }, UnconfinedTestDispatcher(testScheduler)) { perdida = it }

    private fun kotlinx.coroutines.test.TestScope.puertoCuenta(canal: CanalEventos? = null, sr: SesionRemota = sesionRemota()) = PuertoCuentaRemoto(
        sr, borradores, backgroundScope,
        { e.reloj.ts }, { "b-${++n}" }, UnconfinedTestDispatcher(testScheduler), canal = canal,
    )

    @Test
    fun `añadir va al borrador, se ve como sin enviar y se guarda en disco`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val vista = p.observarCuenta(c.id).first { it != null }!!
        val con = p.anadir(vista, Ejemplos.CANA.id, "fmt-cana", 1)
        val otra = p.anadir(con, Ejemplos.CANA.id, "fmt-cana", 1)
        val l = otra.lineas.single()
        assertEquals(2, l.cantidad)
        assertEquals(EstadoLinea.PENDIENTE, l.estado)
        assertEquals(c.version, otra.version)
        assertEquals(1, borradores.leer(c.id)!!.lineas.size)
        assertTrue("la caja no sabe nada aún", e.cuenta(c.id).lineas.isEmpty())
    }

    @Test
    fun `enviar manda el borrador con sus UUID y lo borra`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val con = p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 2)
        val enviada = p.enviar(con)
        assertEquals(listOf("b-1"), core.envios.single().map { it.id })
        assertTrue(enviada.lineas.none { it.estado == EstadoLinea.PENDIENTE })
        assertEquals(null, borradores.leer(c.id))
    }

    @Test
    fun `sin conexión al enviar el borrador se queda`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val con = p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        core.fallo = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        try {
            p.enviar(con)
            fail()
        } catch (x: ErrorCuenta.TransicionInvalida) {
            assertEquals("Sin conexión con la caja. El pedido sigue guardado en el móvil", x.message)
        }
        assertEquals(1, borradores.leer(c.id)!!.lineas.size)
    }

    @Test
    fun `un plato no disponible queda marcado y no se envía nada`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.agotados.marcar(es.laterraza.tpv.domain.carta.Agotado("ag-1", Ejemplos.CANA.id, e.reloj.ts, Long.MAX_VALUE, "emp-encargado"))
        val p = puertoCuenta()
        val con = p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        runCatching { p.enviar(con) }
        assertEquals(setOf("b-1"), p.observarRechazos().first().keys)
        assertEquals(1, borradores.leer(c.id)!!.lineas.size)
    }

    @Test
    fun `quitar y cambiar cantidad solo valen para el borrador`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val enCaja = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val p = puertoCuenta()
        val vista = p.observarCuenta(c.id).first { it != null && it.lineas.isNotEmpty() }!!
        try {
            p.quitar(vista, enCaja.lineas.single().id)
            fail()
        } catch (x: ErrorCuenta.TransicionInvalida) {
            assertEquals("Esa línea se pidió en la caja: cámbiala allí", x.message)
        }
        val con = p.anadir(vista, Ejemplos.SECRETO.id, "fmt-secreto-racion", 1)
        val mia = con.lineas.last()
        val mas = p.cambiarCantidad(con, mia.id, 3)
        assertEquals(3, mas.lineas.last().cantidad)
        val sin = p.quitar(mas, mia.id)
        assertEquals(1, sin.lineas.size)
    }

    @Test
    fun `sesión caducada avisa para volver a quién eres`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val con = p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        core.fallo = ErrorComandera(TipoErrorComandera.SESION, "La sesión ha caducado")
        runCatching { p.enviar(con) }
        assertEquals(TipoErrorComandera.SESION, perdida?.tipo)
        assertEquals("el borrador no se pierde", 1, borradores.leer(c.id)!!.lineas.size)
    }

    @Test
    fun `abrir una mesa ya abierta entra en su cuenta`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val sala = PuertoSalaRemoto(SesionRemota(core, { sesion }) { perdida = it }, backgroundScope)
        assertEquals(c.id, sala.abrirMesa(Ejemplos.I1.id, null).id)
    }

    @Test
    fun `la sala trae las cuentas abiertas`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val sala = PuertoSalaRemoto(SesionRemota(core, { sesion }) { perdida = it }, backgroundScope)
        assertEquals(listOf(c.id), sala.observarAbiertas().first { it.isNotEmpty() }.map { it.id })
    }

    @Test
    fun `tras enviar la cuenta ya muestra lo enviado sin hueco`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val vistas = mutableListOf<es.laterraza.tpv.domain.cuenta.Cuenta?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { p.observarCuenta(c.id).collect { vistas += it } }
        testScheduler.runCurrent()
        val con = p.anadir(vistas.last { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        val desde = vistas.size
        p.enviar(con)
        val despues = vistas.drop(desde)
        assertTrue("ninguna emisión pierde la línea", despues.all { it != null && it.lineas.size == 1 })
        assertTrue(despues.last()!!.lineas.single().estado != EstadoLinea.PENDIENTE)
        // Y al volver a entrar, la primera emisión ya la trae.
        val primera = p.observarCuenta(c.id).first()!!
        assertEquals(1, primera.lineas.size)
        assertTrue(primera.lineas.single().estado != EstadoLinea.PENDIENTE)
    }

    @Test
    fun `una línea cuyo plato ya no está en la carta se ve y se puede quitar`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        core.sinProductoId = Ejemplos.CANA.id
        val vista = p.observarCuenta(c.id).first { it != null }!!
        val l = vista.lineas.single()
        assertEquals("Caña", l.nombre)
        val sin = p.quitar(vista, l.id)
        assertTrue(sin.lineas.isEmpty())
        assertEquals(null, borradores.leer(c.id))
    }

    @Test
    fun `olvidar los borradores los quita de memoria y de disco`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        p.olvidarBorradores()
        assertTrue(p.observarCuenta(c.id).first { it != null }!!.lineas.isEmpty())
        assertEquals(null, borradores.leer(c.id))
    }

    @Test
    fun `si falla la primera carta se reintenta a los 5 s y no a los 60`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        core.fallosDeCarta = 1
        val p = puertoCuenta()
        val vista = p.observarCuenta(c.id).first { it != null }
        assertTrue(vista != null)
        assertEquals(2, core.cartasPedidas)
        assertTrue("fue ${testScheduler.currentTime} ms", testScheduler.currentTime in 5_000L until 60_000L)
    }

    @Test
    fun `la referencia reintenta tras un corte de red y llega cuando vuelve la caja`() = runTest {
        core.fallo = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        val p = puertoCuenta()
        val pedida = async { p.referencia() }
        runCurrent()
        assertFalse("no debe fallar ni acabar sin red", pedida.isCompleted)
        advanceTimeBy(5_001); runCurrent()
        assertFalse(pedida.isCompleted)
        core.fallo = null
        advanceTimeBy(5_000); runCurrent()
        assertTrue(pedida.isCompleted)
        assertTrue(pedida.await().pases.isNotEmpty())
    }

    @Test
    fun `la referencia trae los motivos de anulación que manda la caja`() = runTest {
        val r = puertoCuenta().referencia()
        assertEquals(Ejemplos.MOTIVOS, r.motivos)
        assertTrue(r.pases.isNotEmpty())
    }

    @Test
    fun `una referencia sin motivos no se guarda y la siguiente vuelve a leer la caja`() = runTest {
        core.sinMotivos = true
        val p = puertoCuenta()
        assertTrue(p.referencia().motivos.isEmpty())
        core.sinMotivos = false
        assertEquals(Ejemplos.MOTIVOS, p.referencia().motivos)
    }

    @Test
    fun `con una referencia ya guardada, sin red devuelve la guardada al momento`() = runTest {
        val p = puertoCuenta()
        val buena = p.referencia()
        core.fallo = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        val antes = testScheduler.currentTime
        val otra = p.referencia()
        assertEquals(buena.pases, otra.pases)
        assertEquals(antes, testScheduler.currentTime)
    }

    @Test
    fun `un valor desconocido de la caja no corta el sondeo y se queda la última cuenta buena`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val vistas = mutableListOf<es.laterraza.tpv.domain.cuenta.Cuenta?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { p.observarCuenta(c.id).collect { vistas += it } }
        testScheduler.runCurrent()
        val buena = vistas.last()
        assertTrue(buena != null)
        core.estadoRaro = true
        advanceTimeBy(5_001); runCurrent()
        assertEquals(buena, vistas.last())
        core.estadoRaro = false
        e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        advanceTimeBy(5_001); runCurrent()
        assertEquals("el sondeo sigue vivo", 1, vistas.last()!!.lineas.size)
    }

    @Test
    fun `una respuesta rara al enviar es un error de la cuenta y no un cierre`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val con = p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        core.estadoRaro = true
        try {
            p.enviar(con)
            fail()
        } catch (x: ErrorCuenta.TransicionInvalida) {
            assertEquals("Respuesta no válida de la caja: inténtalo de nuevo", x.message)
        }
    }

    @Test
    fun `tras perder la respuesta del envío el sondeo limpia el borrador y pedir lo mismo crea una línea nueva`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val vistas = mutableListOf<es.laterraza.tpv.domain.cuenta.Cuenta?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { p.observarCuenta(c.id).collect { vistas += it } }
        testScheduler.runCurrent()
        val con = p.anadir(vistas.last()!!, Ejemplos.CANA.id, "fmt-cana", 1)
        core.perderRespuestaDelEnvio = true
        runCatching { p.enviar(con) }
        core.perderRespuestaDelEnvio = false
        assertEquals("el móvil aún cree que no se envió", 1, borradores.leer(c.id)!!.lineas.size)
        advanceTimeBy(5_001); runCurrent()
        assertEquals("la caja ya la tiene", null, borradores.leer(c.id))
        val vista = vistas.last()!!
        assertEquals(1, vista.lineas.size)
        val otra = p.anadir(vista, Ejemplos.CANA.id, "fmt-cana", 1)
        assertEquals(1, otra.lineas.count { it.estado == EstadoLinea.PENDIENTE })
        assertEquals(2, otra.lineas.size)
        assertEquals(1, borradores.leer(c.id)!!.lineas.size)
    }

    @Test
    fun `la referencia sin sesión no lanza y se puede cancelar`() = runTest {
        val sin = PuertoCuentaRemoto(
            SesionRemota(core, { null }, UnconfinedTestDispatcher(testScheduler)) { perdida = it }, borradores, backgroundScope,
            { e.reloj.ts }, { "b-${++n}" }, UnconfinedTestDispatcher(testScheduler),
        )
        val pedida = async { sin.referencia() }
        advanceTimeBy(12_000); runCurrent()
        assertFalse(pedida.isCompleted)
        pedida.cancel()
        runCurrent()
        assertTrue(pedida.isCancelled)
    }

    // --- Las órdenes directas por la red ---

    /** Observa la cuenta en segundo plano; la lista guarda cada emisión. */
    private fun kotlinx.coroutines.test.TestScope.vigilar(p: PuertoCuentaRemoto, id: String): MutableList<Cuenta?> {
        val vistas = mutableListOf<Cuenta?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { p.observarCuenta(id).collect { vistas += it } }
        testScheduler.runCurrent()
        return vistas
    }

    /** Ejecuta [bloque] y devuelve el error de cuenta del tipo pedido; falla si lanza otro o nada. */
    private suspend inline fun <reified T : ErrorCuenta> lanza(bloque: () -> Unit): T {
        try {
            bloque()
        } catch (x: ErrorCuenta) {
            if (x is T) return x
            throw AssertionError("se esperaba ${T::class.simpleName} y llegó ${x::class.simpleName}: ${x.message}")
        }
        throw AssertionError("se esperaba ${T::class.simpleName} y no lanzó nada")
    }

    @Test
    fun `marchar publica la cuenta devuelta al momento`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val vistas = vigilar(p, abierta.id)
        val c = vistas.last()!!
        val r = p.marchar(c, Ejemplos.SEGUNDOS.id)
        assertEquals(c.version + 1, r.version)
        assertEquals(listOf("marchar"), core.ordenes)
        assertEquals("sin esperar al sondeo", r.version, vistas.last()!!.version)
    }

    @Test
    fun `el resto de órdenes llegan a la caja y devuelven la cuenta`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        var c = p.observarCuenta(abierta.id).first { it != null }!!
        c = p.servir(c, "l1")
        c = p.precuenta(c)
        c = p.anularLinea(c, "l1", "m", null, null)
        c = p.invitar(c, "l1", "cortesía", "1234")
        c = p.anularCuenta(c, "m", "nota", null)
        assertEquals(listOf("servir", "precuenta", "anularLinea", "invitar", "anularCuenta"), core.ordenes)
        assertEquals(abierta.version + 5, c.version)
    }

    @Test
    fun `cuenta_cambiada trae la cuenta de ahora y lanza CuentaModificada`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val vistas = vigilar(p, abierta.id)
        val c = vistas.last()!!
        // Otro la ha cambiado en la caja: ahora va por la versión 9.
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (c.id to e.cuenta(c.id).copy(version = 9))
        core.errorEn["marchar"] = ErrorComandera(TipoErrorComandera.CUENTA_CAMBIADA, "cambió")
        val x = lanza<ErrorCuenta.CuentaModificada> { p.marchar(c, "p") }
        assertEquals(c.version, x.esperada)
        assertEquals(9L, x.actual)
        assertEquals("se ve la de ahora sin esperar al sondeo", 9L, vistas.last()!!.version)
    }

    @Test
    fun `los errores del PIN llegan como los de la tablet`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val c = p.observarCuenta(abierta.id).first { it != null }!!
        core.errorEn["anularLinea"] = ErrorComandera(TipoErrorComandera.PIN_NECESARIO, "x")
        lanza<ErrorCuenta.PinNecesario> { p.anularLinea(c, "l1", "m", null, null) }
        core.errorEn["anularLinea"] = ErrorComandera(TipoErrorComandera.PIN, "x")
        lanza<ErrorCuenta.PinIncorrecto> { p.anularLinea(c, "l1", "m", null, "1") }
        core.errorEn["anularLinea"] = ErrorComandera(TipoErrorComandera.BLOQUEADO, "x", esperaMs = 120_000)
        assertEquals(120_000L, lanza<ErrorCuenta.PinBloqueado> { p.anularLinea(c, "l1", "m", null, "1") }.esperaMs)
        core.errorEn["invitar"] = ErrorComandera(TipoErrorComandera.PIN_SIN_CREAR, "x")
        lanza<ErrorCuenta.PinSinCrear> { p.invitar(c, "l1", "m", "1") }
        core.errorEn["anularCuenta"] = ErrorComandera(TipoErrorComandera.CUENTA_CERRADA, "x")
        lanza<ErrorCuenta.CuentaCerrada> { p.anularCuenta(c, "m", null, null) }
        core.errorEn["servir"] = ErrorComandera(TipoErrorComandera.SIN_PERMISO, "Solo el encargado")
        assertEquals("Solo el encargado", lanza<ErrorCuenta.TransicionInvalida> { p.servir(c, "l1") }.message)
    }

    @Test
    fun `sin red se busca a los 3 s, se pierde a los 15 s y vuelve con la siguiente llamada buena`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val c = p.observarCuenta(abierta.id).first { it != null }!!
        runCurrent()
        assertEquals(EstadoConexion.CONECTADO, p.conexion.value)
        core.sinRed = true
        val x = lanza<ErrorCuenta.TransicionInvalida> { p.precuenta(c) }
        assertEquals("Sin conexión con la caja: inténtalo cuando vuelva", x.message)
        advanceTimeBy(2_999); runCurrent()
        assertEquals(EstadoConexion.CONECTADO, p.conexion.value)
        advanceTimeBy(2); runCurrent()
        assertEquals(EstadoConexion.BUSCANDO, p.conexion.value)
        advanceTimeBy(12_000); runCurrent()
        assertEquals(EstadoConexion.SIN_CONEXION, p.conexion.value)
        core.sinRed = false
        p.precuenta(c)
        runCurrent()
        assertEquals(EstadoConexion.CONECTADO, p.conexion.value)
    }

    @Test
    fun `con un canal muerto que parece abierto, la primera llamada que falla lo corta y la banda sale a los 3 s`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val sr = sesionRemota()
        val p = puertoCuenta(canal(sr = sr), sr)
        val c = p.observarCuenta(abierta.id).first { it != null }!!
        runCurrent()
        core.sinRed = true
        lanza<ErrorCuenta.TransicionInvalida> { p.precuenta(c) }
        advanceTimeBy(2_999); runCurrent()
        assertEquals(EstadoConexion.CONECTADO, p.conexion.value)
        advanceTimeBy(2); runCurrent()
        assertEquals(EstadoConexion.BUSCANDO, p.conexion.value)
        advanceTimeBy(12_000); runCurrent()
        assertEquals(EstadoConexion.SIN_CONEXION, p.conexion.value)
    }

    @Test
    fun `si la caja sigue viva, el canal reabre dentro del margen y no se ve nada`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val sr = sesionRemota()
        val p = puertoCuenta(canal(sr = sr), sr)
        val c = p.observarCuenta(abierta.id).first { it != null }!!
        runCurrent()
        val vistos = mutableListOf<EstadoConexion>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { p.conexion.collect { vistos += it } }
        core.sinRed = true
        lanza<ErrorCuenta.TransicionInvalida> { p.precuenta(c) }
        advanceTimeBy(1_001); runCurrent()
        cajaManda(EventoLan("abierto"))
        advanceTimeBy(20_000); runCurrent()
        assertTrue(vistos.all { it == EstadoConexion.CONECTADO })
    }

    @Test
    fun `una caja distinta en la dirección guardada no cuenta como conexión`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val c = p.observarCuenta(abierta.id).first { it != null }!!
        runCurrent()
        core.errorEn["precuenta"] = ErrorComandera(TipoErrorComandera.CAJA_DISTINTA, "La caja no es la del QR: no se conecta")
        lanza<ErrorCuenta.TransicionInvalida> { p.precuenta(c) }
        advanceTimeBy(3_001); runCurrent()
        assertEquals(EstadoConexion.BUSCANDO, p.conexion.value)
        advanceTimeBy(12_000); runCurrent()
        assertEquals(EstadoConexion.SIN_CONEXION, p.conexion.value)
    }

    @Test
    fun `cualquier otro error es una respuesta de la caja y hay conexión`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val c = p.observarCuenta(abierta.id).first { it != null }!!
        core.errorEn["precuenta"] = ErrorComandera(TipoErrorComandera.SIN_PERMISO, "Solo el encargado")
        lanza<ErrorCuenta.TransicionInvalida> { p.precuenta(c) }
        advanceTimeBy(20_000); runCurrent()
        assertEquals(EstadoConexion.CONECTADO, p.conexion.value)
    }

    @Test
    fun `con el canal cortado y las lecturas bien sigue conectado, como con el sondeo de siempre`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta(canal(abrir = false))
        p.observarCuenta(abierta.id).first { it != null }
        advanceTimeBy(20_000); runCurrent()
        assertEquals(EstadoConexion.CONECTADO, p.conexion.value)
    }

    // --- Las impresoras en el móvil ---

    private val cocinaSinPapel = ImpresoraLanDto("Cocina", "Sin papel", "AVISO", pendientes = 1, fallidos = 0)

    /** Unas impresoras observadas con [c], ya pasada la primera lectura y su ventana de agrupar. */
    private fun kotlinx.coroutines.test.TestScope.impresorasCon(c: CanalEventos): ImpresorasRemotas {
        val sr = SesionRemota(core, { sesion }, UnconfinedTestDispatcher(testScheduler)) { perdida = it }
        val i = ImpresorasRemotas(sr, c, backgroundScope)
        backgroundScope.launch { i.lista.collect { } }
        runCurrent()
        assertEquals(1, core.impresorasPedidas)
        advanceTimeBy(1_000); runCurrent()
        return i
    }

    @Test
    fun `con el canal abierto las impresoras se releen a los 30 s y no a los 5 s`() = runTest {
        impresorasCon(canal())
        advanceTimeBy(28_000); runCurrent()
        assertEquals("a los 29 s aún no", 1, core.impresorasPedidas)
        advanceTimeBy(1_001); runCurrent()
        assertEquals(2, core.impresorasPedidas)
    }

    @Test
    fun `con el canal cerrado las impresoras se releen a los 5 s`() = runTest {
        impresorasCon(canal(abrir = false))
        advanceTimeBy(3_000); runCurrent()
        assertEquals("a los 4 s aún no", 1, core.impresorasPedidas)
        advanceTimeBy(1_001); runCurrent()
        assertEquals(2, core.impresorasPedidas)
    }

    @Test
    fun `un evento impresoras las relee sin esperar y uno de sala no`() = runTest {
        val i = impresorasCon(canal())
        assertEquals(emptyList<ImpresoraLanDto>(), i.lista.value)
        core.impresorasCaja = ImpresorasDto(listOf(cocinaSinPapel))
        cajaManda(EventoLan(EventoLan.SALA))
        assertEquals(1, core.impresorasPedidas)
        cajaManda(EventoLan(EventoLan.IMPRESORAS))
        assertEquals(2, core.impresorasPedidas)
        assertEquals(listOf(cocinaSinPapel), i.lista.value)
    }

    @Test
    fun `al abrir el canal las impresoras se releen`() = runTest {
        impresorasCon(canal(abrir = false))
        cajaManda(EventoLan("abierto"))
        assertEquals(2, core.impresorasPedidas)
    }

    @Test
    fun `un fallo se salta y se queda la última lista`() = runTest {
        core.impresorasCaja = ImpresorasDto(listOf(cocinaSinPapel))
        val i = impresorasCon(canal(abrir = false))
        assertEquals(listOf(cocinaSinPapel), i.lista.value)
        core.fallo = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        advanceTimeBy(5_001); runCurrent()
        assertEquals(2, core.impresorasPedidas)
        assertEquals(listOf(cocinaSinPapel), i.lista.value)
        core.fallo = null
        core.impresorasCaja = ImpresorasDto(emptyList())
        advanceTimeBy(5_001); runCurrent()
        assertEquals(emptyList<ImpresoraLanDto>(), i.lista.value)
    }

    @Test
    fun `con sesión de camarero pide PIN y no marca agotados`() = runTest {
        val p = puertoCuenta()
        assertFalse(p.autorizaSinPin())
        assertFalse(p.observarCarta().first { it != CartaVigente.VACIA }.puedeMarcarAgotado)
    }

    @Test
    fun `con sesión de encargado autoriza sin PIN y puede marcar agotados`() = runTest {
        sesion = sesion.copy(rol = "ENCARGADO")
        val p = puertoCuenta()
        assertTrue(p.autorizaSinPin())
        assertTrue(p.observarCarta().first { it != CartaVigente.VACIA }.puedeMarcarAgotado)
    }

    /** Recibe la carta con el rol [antes], cambia la sesión a [despues] y la siguiente vuelta del sondeo es un 304. */
    private fun kotlinx.coroutines.test.TestScope.cartaTrasCambioDeRol(antes: String, despues: String): Pair<CartaVigente, CartaVigente> {
        sesion = sesion.copy(rol = antes)
        val p = puertoCuenta()
        val vistas = mutableListOf<CartaVigente>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { p.observarCarta().collect { vistas += it } }
        runCurrent()
        val primera = vistas.last { it != CartaVigente.VACIA }
        val pedidas = core.cartasPedidas
        sesion = sesion.copy(rol = despues)
        core.noModificada = true
        advanceTimeBy(60_001); runCurrent()
        assertTrue("hubo otra vuelta del sondeo", core.cartasPedidas > pedidas)
        return primera to vistas.last()
    }

    @Test
    fun `un camarero que entra tras el encargado no hereda el permiso de agotados aunque la carta sea 304`() = runTest {
        val (antes, ahora) = cartaTrasCambioDeRol("ENCARGADO", "CAMARERO")
        assertTrue(antes.puedeMarcarAgotado)
        assertFalse(ahora.puedeMarcarAgotado)
    }

    @Test
    fun `un encargado que entra tras un camarero gana el permiso de agotados aunque la carta sea 304`() = runTest {
        val (antes, ahora) = cartaTrasCambioDeRol("CAMARERO", "ENCARGADO")
        assertFalse(antes.puedeMarcarAgotado)
        assertTrue(ahora.puedeMarcarAgotado)
    }

    @Test
    fun `marcar agotado se ve al momento en este móvil`() = runTest {
        sesion = sesion.copy(rol = "ENCARGADO")
        val p = puertoCuenta()
        val vistas = mutableListOf<CartaVigente>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { p.observarCarta().collect { vistas += it } }
        runCurrent()
        val prod = vistas.last { it != CartaVigente.VACIA }.carta.productos.first()
        p.marcarAgotado(prod)
        runCurrent()
        assertEquals(listOf(prod.id to true), core.agotadosPedidos)
        assertTrue(prod.id in vistas.last().agotados)
        // Quien entra ahora también lo ve tachado.
        assertTrue(prod.id in p.observarCarta().first().agotados)
        p.quitarAgotado(prod)
        runCurrent()
        assertFalse(prod.id in vistas.last().agotados)
    }

    @Test
    fun `sin red marcar agotado avisa y no cambia la carta`() = runTest {
        sesion = sesion.copy(rol = "ENCARGADO")
        val p = puertoCuenta()
        val carta = p.observarCarta().first { it != CartaVigente.VACIA }
        core.sinRed = true
        val x = lanza<ErrorCuenta.TransicionInvalida> { p.marcarAgotado(carta.carta.productos.first()) }
        assertEquals("Sin conexión con la caja: inténtalo cuando vuelva", x.message)
        assertTrue(p.observarCarta().first().agotados.isEmpty())
    }

    @Test
    fun `revocar olvida también la referencia`() = runTest {
        val p = puertoCuenta()
        p.referencia()
        p.olvidarBorradores()
        core.pasesExtra = mapOf("pase-nuevo" to Pase("pase-nuevo", "Postres", 9, marchaAlEnviar = false))
        assertTrue("pase-nuevo" in p.referencia().pases)
    }

    @Test
    fun `abrir una barra desde el móvil la abre en la caja`() = runTest {
        val sala = PuertoSalaRemoto(SesionRemota(core, { sesion }) { perdida = it }, backgroundScope)
        val c = sala.abrirBarra("Juan")
        assertEquals(c.id, e.cuenta(c.id).id)
        core.errorEn["abrirBarra"] = ErrorComandera(TipoErrorComandera.SIN_PERMISO, "No")
        assertEquals("No", lanza<ErrorCuenta.TransicionInvalida> { sala.abrirBarra("Ana") }.message)
    }

    @Test
    fun `reintentar la barra tras un fallo de red usa el mismo id`() = runTest {
        val sala = PuertoSalaRemoto(SesionRemota(core, { sesion }) { perdida = it }, backgroundScope, nuevoId = { "barra-${++n}" })
        core.errorEn["abrirBarra"] = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        lanza<ErrorCuenta.TransicionInvalida> { sala.abrirBarra("Juan") }
        core.errorEn.remove("abrirBarra")
        val c = sala.abrirBarra("Juan")
        assertEquals(listOf<String?>("barra-1", "barra-1"), core.idsDeBarra)
        assertEquals("barra-1", c.id)
        // Ya abierta: la siguiente barra, aunque se llame igual, es otra.
        assertEquals("barra-2", sala.abrirBarra("Juan").id)
    }

    @Test
    fun `un nombre distinto tras un fallo de red usa otro id`() = runTest {
        val sala = PuertoSalaRemoto(SesionRemota(core, { sesion }) { perdida = it }, backgroundScope, nuevoId = { "barra-${++n}" })
        core.errorEn["abrirBarra"] = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        lanza<ErrorCuenta.TransicionInvalida> { sala.abrirBarra("Juan") }
        core.errorEn.remove("abrirBarra")
        sala.abrirBarra("Ana")
        assertEquals(listOf<String?>("barra-1", "barra-2"), core.idsDeBarra)
    }

    @Test
    fun `una respuesta de la caja olvida el id de la barra`() = runTest {
        val sala = PuertoSalaRemoto(SesionRemota(core, { sesion }) { perdida = it }, backgroundScope, nuevoId = { "barra-${++n}" })
        core.errorEn["abrirBarra"] = ErrorComandera(TipoErrorComandera.SIN_PERMISO, "No")
        lanza<ErrorCuenta.TransicionInvalida> { sala.abrirBarra("Juan") }
        core.errorEn.remove("abrirBarra")
        sala.abrirBarra("Juan")
        assertEquals(listOf<String?>("barra-1", "barra-2"), core.idsDeBarra)
    }

    @Test
    fun `una cuenta cerrada borra el borrador y avisa`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val avisos = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { p.avisos.collect { avisos += it } }
        p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        assertEquals(1, borradores.leer(c.id)!!.lineas.size)
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (c.id to e.cuenta(c.id).copy(estado = es.laterraza.tpv.domain.cuenta.EstadoCuenta.COBRADA))
        // Dos lecturas más del Core: el aviso sale una sola vez.
        p.observarCuenta(c.id).first { it?.estado == es.laterraza.tpv.domain.cuenta.EstadoCuenta.COBRADA }
        p.observarCuenta(c.id).first { it?.estado == es.laterraza.tpv.domain.cuenta.EstadoCuenta.COBRADA }
        assertEquals(null, borradores.leer(c.id))
        assertTrue(p.observarCuenta(c.id).first { it != null }!!.lineas.isEmpty())
        assertEquals(listOf("Esta mesa ya se ha cobrado o anulado: lo que no se envió se ha descartado"), avisos)
    }

    @Test
    fun `una cuenta cerrada sin borrador no avisa`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (c.id to e.cuenta(c.id).copy(estado = es.laterraza.tpv.domain.cuenta.EstadoCuenta.COBRADA))
        val p = puertoCuenta()
        val avisos = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { p.avisos.collect { avisos += it } }
        p.observarCuenta(c.id).first { it != null }
        assertTrue(avisos.isEmpty())
    }

    @Test
    fun `revocar olvida la carta y su etag`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        p.observarCuenta(c.id).first { it != null }
        p.olvidarBorradores()
        core.etagsPedidos.clear()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { p.observarCuenta(c.id).collect { } }
        advanceTimeBy(6_000)
        assertEquals(null, core.etagsPedidos.first())
    }

    // --- Los borradores de las cuentas que ya no se miran: cada lectura de la sala los comprueba ---

    private val avisoCerrada = "Esta mesa ya se ha cobrado o anulado: lo que no se envió se ha descartado"
    private val sinRed = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")

    private fun kotlinx.coroutines.test.TestScope.avisosDe(p: PuertoCuentaRemoto): MutableList<String> {
        val avisos = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { p.avisos.collect { avisos += it } }
        return avisos
    }

    /** Mesa abierta con una línea sin enviar y el camarero ya fuera de su Cuenta: nadie la observa. */
    private suspend fun borradorEnMesa(p: PuertoCuentaRemoto, mesaId: String = Ejemplos.I1.id): Cuenta {
        val c = e.abrirMesa(mesaId, 2)
        p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        return c
    }

    /** La Sala en pantalla, como la deja armada `MainActivity`. */
    private fun kotlinx.coroutines.test.TestScope.salaEnPantalla(p: PuertoCuentaRemoto) {
        val sala = PuertoSalaRemoto(sesionRemota(), backgroundScope, alLeerAbiertas = p::conciliarBorradores)
        backgroundScope.launch { sala.observarSala().collect { } }
        runCurrent()
    }

    private fun cobrar(c: Cuenta) {
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (c.id to e.cuentas.cuentas.value.getValue(c.id).copy(estado = es.laterraza.tpv.domain.cuenta.EstadoCuenta.COBRADA))
    }

    @Test
    fun `cobrar la mesa con el camarero en la Sala borra el borrador y avisa una vez`() = runTest {
        val p = puertoCuenta()
        val avisos = avisosDe(p)
        val c = borradorEnMesa(p)
        salaEnPantalla(p)
        val pedidas = core.cuentasPedidas
        advanceTimeBy(5_001); runCurrent()
        assertEquals("sigue en la sala: ni se pregunta por ella", pedidas, core.cuentasPedidas)
        assertEquals(1, borradores.leer(c.id)!!.lineas.size)

        cobrar(c)
        advanceTimeBy(5_001); runCurrent()
        assertEquals(null, borradores.leer(c.id))
        assertEquals(emptyList<String>(), carpeta.root.list()!!.toList())
        assertEquals(listOf(avisoCerrada), avisos)

        val tras = core.cuentasPedidas
        advanceTimeBy(20_000); runCurrent()
        assertEquals("sin borrador no se vuelve a preguntar", tras, core.cuentasPedidas)
        assertEquals(listOf(avisoCerrada), avisos)
    }

    @Test
    fun `el borrador de una cuenta cerrada se descarta aunque solo esté en disco`() = runTest {
        val c = borradorEnMesa(puertoCuenta())
        cobrar(c)
        val trasReiniciar = puertoCuenta()
        val avisos = avisosDe(trasReiniciar)
        salaEnPantalla(trasReiniciar)
        assertEquals(emptyList<String>(), carpeta.root.list()!!.toList())
        assertEquals(listOf(avisoCerrada), avisos)
    }

    @Test
    fun `una lectura de la sala que falla no toca el borrador`() = runTest {
        val p = puertoCuenta()
        val avisos = avisosDe(p)
        val c = borradorEnMesa(p)
        cobrar(c)
        core.fallo = sinRed
        val pedidas = core.cuentasPedidas
        salaEnPantalla(p)
        advanceTimeBy(5_001); runCurrent()
        assertEquals(pedidas, core.cuentasPedidas)
        assertEquals(1, borradores.leer(c.id)!!.lineas.size)
        assertTrue(avisos.isEmpty())
        core.fallo = null
        advanceTimeBy(5_001); runCurrent()
        assertEquals("la siguiente buena lo resuelve", null, borradores.leer(c.id))
        assertEquals(listOf(avisoCerrada), avisos)
    }

    @Test
    fun `una cuenta viva que aún no sale en la sala conserva su borrador`() = runTest {
        val p = puertoCuenta()
        val avisos = avisosDe(p)
        val c = borradorEnMesa(p)
        core.salaSinCuentas = true
        val pedidas = core.cuentasPedidas
        salaEnPantalla(p)
        advanceTimeBy(5_001); runCurrent()
        assertTrue("la caja decide, no la lista", core.cuentasPedidas > pedidas)
        assertEquals(1, borradores.leer(c.id)!!.lineas.size)
        assertTrue(avisos.isEmpty())
        assertEquals("también en memoria", 1, p.observarCuenta(c.id).first { it != null }!!.lineas.size)
    }

    @Test
    fun `si la caja no sabe decir cómo está la cuenta el borrador se queda`() = runTest {
        val p = puertoCuenta()
        val avisos = avisosDe(p)
        val c = borradorEnMesa(p)
        core.salaSinCuentas = true
        salaEnPantalla(p)
        for (fallo in listOf(sinRed, ErrorComandera(TipoErrorComandera.RECHAZO, "Error en la caja (500)"), ErrorComandera(TipoErrorComandera.CAJA_DISTINTA, "No es la caja"))) {
            core.errorEn["cuenta"] = fallo
            advanceTimeBy(5_001); runCurrent()
            assertEquals(fallo.tipo.name, 1, borradores.leer(c.id)!!.lineas.size)
        }
        core.errorEn.remove("cuenta")
        core.estadoRaro = true
        advanceTimeBy(5_001); runCurrent()
        assertEquals("respuesta que no se entiende", 1, borradores.leer(c.id)!!.lineas.size)
        assertTrue(avisos.isEmpty())
    }

    @Test
    fun `una cuenta que la caja ya no tiene se lleva el borrador y avisa`() = runTest {
        val p = puertoCuenta()
        val avisos = avisosDe(p)
        val c = borradorEnMesa(p)
        core.salaSinCuentas = true
        core.errorEn["cuenta"] = ErrorComandera(TipoErrorComandera.NO_ENCONTRADO, "No existe la cuenta ${c.id}")
        salaEnPantalla(p)
        assertEquals(emptyList<String>(), carpeta.root.list()!!.toList())
        assertEquals(listOf(avisoCerrada), avisos)
    }

    @Test
    fun `un borrador que no se puede leer de una cuenta cerrada se borra sin avisar`() = runTest {
        val c = borradorEnMesa(puertoCuenta())
        cobrar(c)
        fallaElKeystore = true
        val p = puertoCuenta()
        val avisos = avisosDe(p)
        salaEnPantalla(p)
        assertEquals(emptyList<String>(), carpeta.root.list()!!.toList())
        assertTrue(avisos.isEmpty())
    }

    @Test
    fun `al cerrarse la cuenta se van sus rechazos y no los de otra`() = runTest {
        e.agotados.marcar(es.laterraza.tpv.domain.carta.Agotado("ag-1", Ejemplos.CANA.id, e.reloj.ts, Long.MAX_VALUE, "emp-encargado"))
        val p = puertoCuenta()
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val otra = e.abrirBarra("Juan", por = paco, id = "barra-1")
        runCatching { p.enviar(p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)) }
        runCatching { p.enviar(p.anadir(p.observarCuenta(otra.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)) }
        assertEquals(setOf("b-1", "b-2"), p.observarRechazos().first().keys)
        cobrar(c)
        salaEnPantalla(p)
        assertEquals(setOf("b-2"), p.observarRechazos().first().keys)
    }

    // --- Un cliente que se cierra por debajo no para el sondeo ---

    @Test
    fun `un cliente cerrado a media lectura cuenta como un fallo y el sondeo sigue`() = runTest {
        salaCon(canal(abrir = false))
        core.cancelarSala = true
        advanceTimeBy(5_001); runCurrent()
        assertEquals("la lectura que se corta", 2, core.salasPedidas)
        advanceTimeBy(5_001); runCurrent()
        assertEquals("y la siguiente", 3, core.salasPedidas)
    }

    @Test
    fun `sin nadie mirando el sondeo sí se para`() = runTest {
        val sala = PuertoSalaRemoto(sesionRemota(), backgroundScope)
        val mirando = backgroundScope.launch { sala.observarSala().collect { } }
        runCurrent()
        assertEquals(1, core.salasPedidas)
        mirando.cancel()
        advanceTimeBy(20_000); runCurrent()
        assertEquals(1, core.salasPedidas)
    }

    // --- El canal de eventos: el sondeo despierta y se relaja ---

    /** Un canal en marcha contra [core]; con [abrir], la caja ya ha dicho que está conectado. */
    private fun kotlinx.coroutines.test.TestScope.canal(abrir: Boolean = true, sr: SesionRemota = sesionRemota()): CanalEventos {
        val c = CanalEventos(sr)
        backgroundScope.launch { c.ejecutar() }
        runCurrent()
        if (abrir) {
            core.canalCaja.tryEmit(EventoLan("abierto"))
            runCurrent()
        }
        return c
    }

    /** Una sala observada con [c], ya pasada la primera lectura y su ventana de agrupar. */
    private fun kotlinx.coroutines.test.TestScope.salaCon(c: CanalEventos) {
        val sala = PuertoSalaRemoto(SesionRemota(core, { sesion }, UnconfinedTestDispatcher(testScheduler)) { perdida = it }, backgroundScope, canal = c)
        backgroundScope.launch { sala.observarSala().collect { } }
        runCurrent()
        assertEquals(1, core.salasPedidas)
        advanceTimeBy(1_000); runCurrent()
    }

    private fun kotlinx.coroutines.test.TestScope.cajaManda(evento: EventoLan) {
        core.canalCaja.tryEmit(evento)
        runCurrent()
    }

    @Test
    fun `con el canal abierto la sala se relee a los 30 s y no a los 5 s`() = runTest {
        salaCon(canal())
        advanceTimeBy(28_000); runCurrent()
        assertEquals("a los 29 s aún no", 1, core.salasPedidas)
        advanceTimeBy(1_001); runCurrent()
        assertEquals(2, core.salasPedidas)
    }

    @Test
    fun `con el canal cerrado la sala se relee a los 5 s`() = runTest {
        salaCon(canal(abrir = false))
        advanceTimeBy(3_000); runCurrent()
        assertEquals("a los 4 s aún no", 1, core.salasPedidas)
        advanceTimeBy(1_001); runCurrent()
        assertEquals(2, core.salasPedidas)
    }

    @Test
    fun `un evento sala la relee sin esperar y uno de carta no`() = runTest {
        salaCon(canal())
        cajaManda(EventoLan(EventoLan.CARTA))
        assertEquals(1, core.salasPedidas)
        cajaManda(EventoLan(EventoLan.SALA))
        assertEquals(2, core.salasPedidas)
    }

    @Test
    fun `al abrir el canal la sala se relee una vez`() = runTest {
        salaCon(canal(abrir = false))
        cajaManda(EventoLan("abierto"))
        assertEquals(2, core.salasPedidas)
    }

    @Test
    fun `si el canal se corta la sala no se queda en los 30 s`() = runTest {
        salaCon(canal())
        cajaManda(EventoLan("corte"))
        assertEquals("el corte despierta la espera larga", 2, core.salasPedidas)
        advanceTimeBy(5_001); runCurrent()
        assertEquals("y sigue a los 5 s", 3, core.salasPedidas)
    }

    @Test
    fun `cinco eventos seguidos dan una lectura y no cinco`() = runTest {
        salaCon(canal())
        repeat(5) { core.canalCaja.tryEmit(EventoLan(EventoLan.SALA)) }
        runCurrent()
        assertEquals(2, core.salasPedidas)
        advanceTimeBy(1_000); runCurrent()
        assertEquals("nada queda pendiente", 2, core.salasPedidas)
    }

    @Test
    fun `un evento que llega al agrupar no se pierde y se relee al acabar la ventana`() = runTest {
        salaCon(canal())
        cajaManda(EventoLan(EventoLan.SALA))
        assertEquals(2, core.salasPedidas)
        advanceTimeBy(100); runCurrent()
        cajaManda(EventoLan(EventoLan.SALA))
        cajaManda(EventoLan(EventoLan.SALA))
        assertEquals("dentro de la ventana no se lee", 2, core.salasPedidas)
        advanceTimeBy(101); runCurrent()
        assertEquals("sin esperar los 30 s", 3, core.salasPedidas)
    }

    @Test
    fun `un evento de otra cuenta no relee esta y uno de esta sí`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val c = canal()
        vigilar(puertoCuenta(c), abierta.id)
        advanceTimeBy(1_000); runCurrent()
        val antes = core.cuentasPedidas
        cajaManda(EventoLan(EventoLan.CUENTA, "otra"))
        assertEquals(antes, core.cuentasPedidas)
        cajaManda(EventoLan(EventoLan.SALA))
        assertEquals(antes, core.cuentasPedidas)
        cajaManda(EventoLan(EventoLan.CUENTA, abierta.id))
        assertEquals(antes + 1, core.cuentasPedidas)
    }

    @Test
    fun `con el canal abierto la cuenta se relee a los 30 s y con él cortado a los 5 s`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val c = canal()
        vigilar(puertoCuenta(c), abierta.id)
        val antes = core.cuentasPedidas
        advanceTimeBy(29_000); runCurrent()
        assertEquals(antes, core.cuentasPedidas)
        advanceTimeBy(1_001); runCurrent()
        assertEquals(antes + 1, core.cuentasPedidas)
        advanceTimeBy(1_000); runCurrent()
        cajaManda(EventoLan("corte"))
        assertEquals("el corte despierta la espera larga", antes + 2, core.cuentasPedidas)
        advanceTimeBy(5_001); runCurrent()
        assertEquals(antes + 3, core.cuentasPedidas)
    }

    @Test
    fun `la carta sigue a los 60 s y despierta con un evento de carta`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val c = canal()
        vigilar(puertoCuenta(c), abierta.id)
        advanceTimeBy(1_000); runCurrent()
        val antes = core.cartasPedidas
        advanceTimeBy(58_000); runCurrent()
        assertEquals("a los 59 s aún no", antes, core.cartasPedidas)
        cajaManda(EventoLan(EventoLan.CUENTA, abierta.id))
        assertEquals(antes, core.cartasPedidas)
        cajaManda(EventoLan(EventoLan.CARTA))
        assertEquals(antes + 1, core.cartasPedidas)
    }

    @Test
    fun `al abrir el canal la cuenta y la carta se releen`() = runTest {
        val abierta = e.abrirMesa(Ejemplos.I1.id, 2)
        val c = canal(abrir = false)
        vigilar(puertoCuenta(c), abierta.id)
        advanceTimeBy(1_000); runCurrent()
        val cuentas = core.cuentasPedidas
        val cartas = core.cartasPedidas
        cajaManda(EventoLan("abierto"))
        assertEquals(cuentas + 1, core.cuentasPedidas)
        assertEquals(cartas + 1, core.cartasPedidas)
    }
}
