package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.pantalla.CartaActual
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import java.io.File
import java.net.ServerSocket
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ServidorTlsTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private class ClavesEnMemoria : AlmacenClaveCertificado {
        var clave: CharArray? = null
        override fun leer(): CharArray? = clave
        override fun guardar(clave: CharArray) { this.clave = clave }
    }

    private lateinit var claves: ClavesEnMemoria
    private lateinit var certificados: CertificadoLan
    private lateinit var servidor: ServidorLan
    private val puerto = ServerSocket(0).use { it.localPort }

    @Before
    fun preparar() {
        claves = ClavesEnMemoria()
        certificados = CertificadoLan(File(carpeta.root, "core.p12"), claves)
        servidor = ServidorLan(certificados)
        servidor.arrancar(puerto) { moduloLan(casosVacios()) }
    }

    private fun casosVacios(): CasosLan {
        val e = Escenario()
        return CasosLan(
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
    }

    @After
    fun parar() = servidor.detener()

    private fun pedir(huella: String): Pair<Int, String> {
        val conexion = URL("https://127.0.0.1:$puerto/lan/v1/ping").openConnection() as HttpsURLConnection
        conexion.sslSocketFactory = ConfianzaFijada(huella).contexto().socketFactory
        conexion.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
        return conexion.responseCode to conexion.inputStream.bufferedReader().readText()
    }

    @Test
    fun `con la huella del certificado responde por TLS`() {
        val (codigo, cuerpo) = pedir(certificados.obtener().huella)
        assertEquals(200, codigo)
        assertEquals("{\"ok\":true}", cuerpo)
    }

    @Test(expected = SSLHandshakeException::class)
    fun `con otra huella no se conecta`() {
        pedir("0".repeat(64))
    }

    @Test
    fun `el certificado se guarda y se reutiliza`() {
        val primero = certificados.obtener().huella
        val otraVez = CertificadoLan(File(carpeta.root, "core.p12"), claves).obtener().huella
        assertEquals(primero, otraVez)
        assertEquals(64, primero.length)
        assertTrue(primero.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `sin la clave guardada se genera otro certificado`() {
        val primero = certificados.obtener().huella
        val otro = CertificadoLan(File(carpeta.root, "core.p12"), ClavesEnMemoria()).obtener().huella
        assertTrue(primero != otro)
    }

    @Test
    fun `un fallo al arrancar no deja estado y se puede reintentar`() {
        val ocupado = ServidorLan(certificados)
        try {
            ocupado.arrancar(puerto) { moduloLan(casosVacios()) } // El puerto ya lo tiene el servidor de @Before.
            org.junit.Assert.fail("Debía fallar: el puerto está ocupado")
        } catch (e: Throwable) {
            if (e is AssertionError) throw e
        }
        servidor.detener()
        // La misma instancia que falló sirve para arrancar de nuevo, ahora con el puerto libre.
        ocupado.arrancar(puerto) { moduloLan(casosVacios()) }
        try {
            assertEquals(200, pedir(certificados.obtener().huella).first)
        } finally {
            ocupado.detener()
        }
        val otro = ServidorLan(certificados)
        val otroPuerto = ServerSocket(0).use { it.localPort }
        otro.arrancar(otroPuerto) { moduloLan(casosVacios()) }
        otro.detener()
    }
}
