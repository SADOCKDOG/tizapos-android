package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.application.pantalla.CartaActual
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.data.lan.AlmacenClaveCertificado
import es.laterraza.tpv.data.lan.CasosComanda
import es.laterraza.tpv.data.lan.CasosLan
import es.laterraza.tpv.data.lan.CertificadoLan
import es.laterraza.tpv.data.lan.LineaBorradorDto
import es.laterraza.tpv.data.lan.ServidorLan
import es.laterraza.tpv.data.lan.moduloLan
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import java.io.File
import java.net.ServerSocket
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ClienteComandaTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private val e = Escenario().also { it.sesion.abrir() }
    private val puerto = ServerSocket(0).use { it.localPort }
    private lateinit var servidor: ServidorLan
    private lateinit var huella: String
    private lateinit var paco: String

    @Before
    fun arrancar() {
        val claves = object : AlmacenClaveCertificado {
            var c: CharArray? = null
            override fun leer() = c
            override fun guardar(clave: CharArray) { c = clave }
        }
        val certificados = CertificadoLan(File(carpeta.root, "core.p12"), claves)
        huella = certificados.obtener().huella
        paco = runBlocking { e.personal.alta("Paco", "1234", "1234") }
        runBlocking { e.dispositivos.insertar(Dispositivo("dev-1", "Móvil", paco, Ejemplos.T0), sha256("token-1")) }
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

    private fun cliente() = ClienteLan("127.0.0.1", puerto, huella)

    @Test
    fun `sala, carta con ETag, abrir mesa, enviar y leer la cuenta`() = runBlocking {
        cliente().use { c ->
            val s = c.abrirSesion("token-1", paco, "1234")
            val sala = c.sala("token-1", s.token)
            assertTrue(sala.mesas.isNotEmpty())
            val carta = c.carta("token-1", s.token, null)
            assertNotNull(carta.carta)
            assertNull(c.carta("token-1", s.token, carta.etag).carta)
            val cuenta = c.abrirMesa("token-1", s.token, Ejemplos.I1.id, 2)
            val enviada = c.enviar("token-1", s.token, cuenta.id, listOf(LineaBorradorDto("l-1", Ejemplos.CANA.id, "fmt-cana", 1)))
            assertEquals(listOf("l-1"), enviada.lineas.map { it.id })
            assertEquals(enviada.version, c.cuenta("token-1", s.token, cuenta.id).version)
        }
    }

    @Test
    fun `mesa ocupada trae la cuenta, plato agotado trae la línea, cuenta cerrada se distingue`() = runBlocking {
        cliente().use { c ->
            val s = c.abrirSesion("token-1", paco, "1234")
            val cuenta = c.abrirMesa("token-1", s.token, Ejemplos.I1.id, 2)
            val ocupada = runCatching { c.abrirMesa("token-1", s.token, Ejemplos.I1.id, null) }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.MESA_OCUPADA, ocupada.tipo)
            assertEquals(cuenta.id, ocupada.ref)

            e.agotados.marcar(Agotado("ag-1", Ejemplos.CANA.id, e.reloj.ts, Long.MAX_VALUE, "emp-encargado"))
            val agotado = runCatching {
                c.enviar("token-1", s.token, cuenta.id, listOf(LineaBorradorDto("l-9", Ejemplos.CANA.id, "fmt-cana", 1)))
            }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.NO_DISPONIBLE, agotado.tipo)
            assertEquals("l-9", agotado.ref)

            e.cuentas.cuentas.value = e.cuentas.cuentas.value + (cuenta.id to e.cuenta(cuenta.id).copy(estado = EstadoCuenta.COBRADA))
            val cerrada = runCatching { c.enviar("token-1", s.token, cuenta.id, emptyList()) }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.CUENTA_CERRADA, cerrada.tipo)
            assertEquals("Esta mesa ya se ha cobrado o anulado", cerrada.message)
        }
    }
}
