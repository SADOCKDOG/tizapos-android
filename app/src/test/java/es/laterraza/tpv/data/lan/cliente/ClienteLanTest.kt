package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.CrearInvitacion
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.application.pantalla.CartaActual
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.data.lan.AlmacenClaveCertificado
import es.laterraza.tpv.data.lan.CasosComanda
import es.laterraza.tpv.data.lan.CasosLan
import es.laterraza.tpv.data.lan.CertificadoLan
import es.laterraza.tpv.data.lan.ServidorLan
import es.laterraza.tpv.data.lan.moduloLan
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.personal.Dispositivo
import java.io.File
import java.net.ServerSocket
import io.ktor.http.ContentType
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ClienteLanTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private val e = Escenario().also { it.sesion.abrir() }
    private val puerto = ServerSocket(0).use { it.localPort }
    private lateinit var servidor: ServidorLan
    private lateinit var huella: String
    private lateinit var certificados: CertificadoLan

    @Before
    fun arrancar() {
        val claves = object : AlmacenClaveCertificado {
            var c: CharArray? = null
            override fun leer() = c
            override fun guardar(clave: CharArray) { c = clave }
        }
        certificados = CertificadoLan(File(carpeta.root, "core.p12"), claves)
        huella = certificados.obtener().huella
        val casos = CasosLan(
            PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj),
            ConsultarEmparejamiento(e.emparejamientos, e.reloj),
            AutenticarDispositivo(e.dispositivos, e.reloj),
            AbrirSesionEmpleado(e.empleados, e.codificadorPin, e.autorizar, e.sesionesLan, e.secretos, e.auditoria, e.reloj, e.ids),
            ValidarSesion(e.sesionesLan, e.empleados, e.reloj),
            CerrarSesionEmpleado(e.sesionesLan),
            ConsultarEmpleados(e.empleados),
            e.empleados,
            CasosComanda(e.catalogo, e.cuentas, e.abrirMesa, e.enviarDesdeComandera, CartaActual(e.catalogo, e.calendario, e.agotados, e.reloj, e.zona), e.abrirBarra, e.marchar, e.precuenta, e.servir, e.anularLinea, e.invitar, e.anularCuenta, e.marcarAgotado, e.quitarAgotado),
        )
        servidor = ServidorLan(certificados)
        servidor.arrancar(puerto) { moduloLan(casos) }
    }

    @After
    fun parar() = servidor.detener()

    private fun cliente(h: String = huella) = ClienteLan("127.0.0.1", puerto, h)

    @Test
    fun `emparejar, entrar con PIN y preguntar quién soy`() = runTest {
        val inv = CrearInvitacion(e.emparejamientos, e.empleados, e.secretos, e.sesion, e.reloj)("Móvil", "emp-encargado")
        val c = cliente()
        val id = c.pedirEmparejamiento(inv.codigo, "Xiaomi")
        assertEquals("pendiente", c.estadoEmparejamiento(id, inv.codigo).estado)

        e.dispositivos.insertar(Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0), sha256("token-1"))
        val paco = e.personal.alta("Paco", "1234", "1234")
        assertEquals(listOf("Encargado", "Paco"), c.empleados("token-1").empleados.map { it.nombre })
        val s = c.abrirSesion("token-1", paco, "1234")
        assertEquals("Paco", c.yo("token-1", s.token).empleado)
        c.cerrarSesion("token-1", s.token)
        val err = runCatching { c.yo("token-1", s.token) }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.SESION, err.tipo)
        c.close()
    }

    @Test
    fun `con otra huella no se conecta`() = runTest {
        val err = runCatching { cliente("0".repeat(64)).empleados("token-1") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.CAJA_DISTINTA, err.tipo)
        assertEquals("La caja no es la del QR: no se conecta", err.message)
    }

    @Test
    fun `revocado y sin conexión`() = runTest {
        val revocado = runCatching { cliente().empleados("nadie") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.REVOCADO, revocado.tipo)
        assertEquals("Este móvil se ha dado de baja: hay que emparejarlo otra vez", revocado.message)
        servidor.detener()
        val caida = runCatching { cliente().empleados("token-1") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.SIN_CONEXION, caida.tipo)
        assertEquals("Sin conexión con la caja", caida.message)
    }

    @Test
    fun `PIN malo llega con el texto del Core`() = runTest {
        e.dispositivos.insertar(Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0), sha256("token-1"))
        val paco = e.personal.alta("Paco", "1234", "1234")
        val err = runCatching { cliente().abrirSesion("token-1", paco, "9999") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.RECHAZO, err.tipo)
        assertEquals("PIN incorrecto", err.message)
    }

    @Test
    fun `toString no deja ver token, PIN ni código`() {
        val textos = listOf(
            DatosCore("192.168.1.5", 8443, "a".repeat(64), "dev-1", "secreto-token").toString(),
            es.laterraza.tpv.data.lan.SesionDto("secreto-token", "e1", "Paco", 1L).toString(),
            es.laterraza.tpv.data.lan.EstadoEmparejamientoDto("aceptado", "dev-1", "secreto-token").toString(),
            es.laterraza.tpv.data.lan.PedirSesionDto("e1", "secreto-pin").toString(),
            es.laterraza.tpv.data.lan.PedirEmparejamientoDto("secreto-codigo", "Xiaomi").toString(),
        )
        textos.forEach { assertEquals(textos.toString(), false, it.contains("secreto")) }
    }

    @Test
    fun `un corte durante el handshake es sin conexión y no caja distinta`() = runTest {
        val tcp = ServerSocket(0)
        val hilo = Thread { runCatching { while (true) tcp.accept().close() } }.also { it.isDaemon = true; it.start() }
        try {
            val err = runCatching { ClienteLan("127.0.0.1", tcp.localPort, huella).empleados("token-1") }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.SIN_CONEXION, err.tipo)
        } finally {
            tcp.close()
            hilo.join(1_000)
        }
    }

    @Test
    fun `una respuesta que no encaja llega como ErrorComandera`() = runTest {
        val otro = ServerSocket(0).use { it.localPort }
        val raro = ServidorLan(certificados)
        raro.arrancar(otro) {
            routing { get("/lan/v1/employees") { call.respondText("{}", ContentType.Application.Json) } }
        }
        try {
            val err = runCatching { ClienteLan("127.0.0.1", otro, huella).empleados("token-1") }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.RECHAZO, err.tipo)
        } finally {
            raro.detener()
        }
    }
}
