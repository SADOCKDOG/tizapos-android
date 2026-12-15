package es.laterraza.tpv.data.fiscal

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.fiscal.AeatPort
import es.laterraza.tpv.application.fiscal.ModoFiscal
import es.laterraza.tpv.application.fiscal.ResultadoEnvio
import es.laterraza.tpv.data.fiscal.aeat.AndroidKeyChainCertificateProvider
import es.laterraza.tpv.data.fiscal.aeat.RespuestasAeat
import es.laterraza.tpv.di.FiscalEnvironmentModule
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.X509Certificate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PerfilPruebasTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun prefs(nombre: String) = app.getSharedPreferences(nombre, Context.MODE_PRIVATE)

    @Test
    fun `recien instalada esta en ENSAYO y el perfil sintetico se conserva al reiniciar`() {
        assertEquals(ModoFiscal.ENSAYO, FiscalEnvironmentModule.modoDePruebas(app).modo())
        FiscalEnvironmentModule.modoDePruebas(app).perfilSintetico = true
        assertEquals(ModoFiscal.PRUEBAS, FiscalEnvironmentModule.modoDePruebas(app).modo())
        FiscalEnvironmentModule.modoDePruebas(app).perfilSintetico = false
        assertEquals(ModoFiscal.ENSAYO, FiscalEnvironmentModule.modoDePruebas(app).modo())
    }

    @Test
    fun `solo con la sesion abierta se usa el cliente real`() = runBlocking<Unit> {
        val sesion = SesionAeatPruebas()
        var reales = 0
        val puerto: AeatPort = AeatPortDePruebas(sesion, AeatPortFalso()) { reales++; AeatPortFalso() }
        val lote = RespuestasAeat.lote("T-000001", "F-000001")

        val r = (puerto.registrar(lote) as ResultadoEnvio.Recibida).respuesta
        assertEquals(lote.registros.map { it.id }, r.registros.map { it.recordId })
        assertEquals(0, reales)
        sesion.abrir()
        puerto.registrar(lote)
        assertEquals(1, reales)
        sesion.cerrar()
        puerto.registrar(lote)
        assertEquals(1, reales)
        assertFalse("Al reiniciar la app se empieza cerrada", FiscalEnvironmentModule.sesion().abierta)
    }

    private val clave: PrivateKey = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair().private

    @Test
    fun `el certificado se pide al almacen de Android por su alias y solo se guarda el alias`() {
        val prefs = prefs("prueba_certificado")
        val pedidos = mutableListOf<String>()
        val proveedor = AndroidKeyChainCertificateProvider(prefs, { pedidos += it; clave }, { arrayOf(certificadoFalso) })

        assertNull("sin alias no se pide nada", proveedor.obtenerMaterialTls())
        assertEquals(emptyList<String>(), pedidos)
        proveedor.alias = "pruebas-aeat"
        val material = proveedor.obtenerMaterialTls()
        assertNotNull(material)
        assertSame(clave, material!!.clavePrivada)
        assertEquals(listOf("pruebas-aeat"), pedidos)
        assertEquals(mapOf<String, Any?>("alias_certificado" to "pruebas-aeat"), prefs.all)
        assertEquals("MaterialCertificadoAeat", material.toString())
    }

    @Test
    fun `sin permiso o con el certificado desinstalado es como no tenerlo`() {
        val prefs = prefs("prueba_sin_permiso")
        fun con(clave: (String) -> PrivateKey?, cadena: (String) -> Array<X509Certificate>?) =
            AndroidKeyChainCertificateProvider(prefs, clave, cadena).also { it.alias = "pruebas-aeat" }.obtenerMaterialTls()
        assertNull(con({ throw SecurityException("sin permiso") }, { arrayOf(certificadoFalso) }))
        assertNull(con({ null }, { arrayOf(certificadoFalso) }))
        assertNull(con({ clave }, { null }))
        assertNull(con({ clave }, { emptyArray() }))
    }

    private val certificadoFalso: X509Certificate by lazy {
        val par = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val nombre = org.bouncycastle.asn1.x500.X500Name("CN=Sintetico")
        val ahora = System.currentTimeMillis()
        org.bouncycastle.cert.jcajce.JcaX509CertificateConverter().getCertificate(
            org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder(
                nombre, java.math.BigInteger.ONE, java.util.Date(ahora), java.util.Date(ahora + 60_000), nombre, par.public,
            ).build(org.bouncycastle.operator.jcajce.JcaContentSignerBuilder("SHA256withRSA").build(par.private)),
        )
    }
}
