package es.laterraza.tpv.di

import es.laterraza.tpv.application.fiscal.FacturaEnAeat
import es.laterraza.tpv.application.fiscal.LoteFiscal
import es.laterraza.tpv.application.fiscal.ModoFiscal
import es.laterraza.tpv.application.fiscal.ResultadoEnvio
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.TipoRemision
import es.laterraza.tpv.ui.core.gestion.SeccionEnvios
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** La release no puede emitir facturas fiscales ni hablar con la AEAT. */
class FiscalEnvironmentReleaseTest {

    @Test
    fun `el modo es ENSAYO`() {
        assertEquals(ModoFiscal.ENSAYO, FiscalEnvironmentModule.modo().modo())
    }

    @Test
    fun `Gestion no tiene nada de envios`() {
        assertSame(SeccionEnvios.Ninguna, FiscalEnvironmentModule.seccionEnvios())
    }

    @Test
    fun `el puerto no envia ni consulta`() = runBlocking<Unit> {
        val obligado = DatosObligadoAeat("Obligado test", "X0000000T")
        val lote = LoteFiscal("l", "t", CabeceraRemision(obligado, TipoRemision.VOLUNTARIA), emptyList(), "<x/>")
        val nada = ResultadoEnvio.Fallo(ErrorEnvioFiscal.Configuracion)
        assertEquals(nada, FiscalEnvironmentModule.aeat().registrar(lote))
        assertEquals(nada, FiscalEnvironmentModule.aeat().consultar(obligado, FacturaEnAeat("X0000000T", "T-1", "01-01-2026")))
    }

    @Test
    fun `no lleva el cliente ni el perfil de pruebas`() {
        listOf("data.fiscal.aeat.AeatSoapClient", "data.fiscal.aeat.AndroidKeyChainCertificateProvider", "data.fiscal.ModoFiscalDePruebas", "data.fiscal.VentasFiscales", "data.fiscal.EnviosDePruebas")
            .forEach { assertFalse(it, runCatching { Class.forName("es.laterraza.tpv.$it") }.isSuccess) }
    }

    /** El WSDL con las direcciones de producción es documentación: ninguna está en el código de la app. */
    @Test
    fun `ningun codigo de la app nombra un servicio de envio de la AEAT fuera de debug`() {
        val servicio = Regex("""(?:www1|www10)\.agenciatributaria|prewww1\.|prewww10\.|VerifactuSOAP|RequerimientoSOAP""")
        val fuentes = listOf("src/main/java", "src/release/java").flatMap { File(it).walkTopDown().filter(File::isFile) }
        assertTrue(fuentes.size > 100)
        assertEquals(emptyList<String>(), fuentes.filter { servicio.containsMatchIn(it.readText()) }.map { it.name })
    }
}
