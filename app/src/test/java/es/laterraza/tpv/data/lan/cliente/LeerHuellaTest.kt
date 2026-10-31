package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.pantalla.CartaActual
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.data.lan.AlmacenClaveCertificado
import es.laterraza.tpv.data.lan.CasosComanda
import es.laterraza.tpv.data.lan.CasosLan
import es.laterraza.tpv.data.lan.CertificadoLan
import es.laterraza.tpv.data.lan.ServidorLan
import es.laterraza.tpv.data.lan.moduloLan
import java.io.File
import java.net.ServerSocket
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LeerHuellaTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private val e = Escenario().also { it.sesion.abrir() }
    private val puerto = ServerSocket(0).use { it.localPort }
    private lateinit var servidor: ServidorLan
    private lateinit var huella: String

    @Before
    fun arrancar() {
        val claves = object : AlmacenClaveCertificado {
            var c: CharArray? = null
            override fun leer() = c
            override fun guardar(clave: CharArray) { c = clave }
        }
        val certificados = CertificadoLan(File(carpeta.root, "core.p12"), claves)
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

    @Test
    fun `lee la huella del certificado de la caja sin fijarla antes`() = runBlocking {
        assertEquals(huella, leerHuella("127.0.0.1", puerto))
    }

    @Test
    fun `sin nadie escuchando es SIN_CONEXION`() = runBlocking {
        val libre = ServerSocket(0).use { it.localPort }
        val err = runCatching { leerHuella("127.0.0.1", libre) }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.SIN_CONEXION, err.tipo)
    }
}
