package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.pantalla.cartaVigente
import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.data.lan.CartaVigenteDto
import es.laterraza.tpv.data.lan.CuentaDto
import es.laterraza.tpv.data.lan.EmpleadosDto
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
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
    private val sesion = SesionDto("tok-s", "emp-paco", "Paco", Long.MAX_VALUE)
    private var perdida: ErrorComandera? = null

    /** El Core simulado: usa los casos de uso del Escenario y el mismo mapeo que la red. */
    private inner class CoreFalso : ServicioComandera {
        var fallo: ErrorComandera? = null
        var fallosDeCarta = 0
        var cartasPedidas = 0
        var sinProductoId: String? = null
        var perderRespuestaDelEnvio = false
        var estadoRaro = false
        val envios = mutableListOf<List<LineaBorradorDto>>()
        override fun emparejada() = true
        override fun dispositivoId() = "dev-1"
        override suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String) = TODO()
        override suspend fun huellaDe(host: String, puerto: Int): String = TODO()
        override suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String) = TODO()
        override suspend fun empleados(): EmpleadosDto = TODO()
        override suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto = TODO()
        override suspend fun cerrarSesion(sesion: SesionDto) = Unit
        override suspend fun comprobar(sesion: SesionDto): YoDto = TODO()
        override suspend fun abrirBarra(s: SesionDto, nombre: String): CuentaDto = error("no usado")
        override suspend fun marchar(s: SesionDto, id: String, version: Long, paseId: String): CuentaDto = error("no usado")
        override suspend fun precuenta(s: SesionDto, id: String, version: Long): CuentaDto = error("no usado")
        override suspend fun servir(s: SesionDto, id: String, version: Long, lineaId: String): CuentaDto = error("no usado")
        override suspend fun anularLinea(s: SesionDto, id: String, version: Long, lineaId: String, motivoId: String, nota: String?, pin: String?): CuentaDto = error("no usado")
        override suspend fun invitar(s: SesionDto, id: String, version: Long, lineaId: String, motivo: String, pin: String?): CuentaDto = error("no usado")
        override suspend fun anularCuenta(s: SesionDto, id: String, version: Long, motivoId: String, nota: String?, pin: String?): CuentaDto = error("no usado")
        override suspend fun agotado(s: SesionDto, productoId: String, agotado: Boolean): Unit = error("no usado")
        override fun olvidar() = Unit
        override suspend fun sala(s: SesionDto): SalaDto {
            fallo?.let { throw it }
            return e.catalogo.observarSala().first().aDto(e.cuentas.abiertas(), e.catalogo.pases())
        }
        override suspend fun carta(s: SesionDto, etag: String?): CartaRespuesta {
            val v = cartaVigente(e.catalogo.observarCarta().first(), Franja.FUERA_DE_SERVICIO.copy(conCocina = true), e.catalogo.puestos(), emptySet(), false)
            cartasPedidas++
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
            fallo?.let { throw it }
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
        override fun descifrar(datos: ByteArray) = datos
    }
    private val borradores by lazy { AlmacenBorradores(carpeta.root, cifrador) { e.reloj.ts } }
    private var n = 0

    private fun kotlinx.coroutines.test.TestScope.puertoCuenta() = PuertoCuentaRemoto(
        SesionRemota(core, { sesion }, UnconfinedTestDispatcher(testScheduler)) { perdida = it }, borradores, backgroundScope,
        { e.reloj.ts }, { "b-${++n}" }, UnconfinedTestDispatcher(testScheduler),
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
            assertEquals("No se ha podido enviar: el pedido sigue guardado en el móvil", x.message)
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
}
