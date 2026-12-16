package es.laterraza.tpv.data.fiscal.aeat

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import es.laterraza.tpv.application.fiscal.ResultadoEnvio
import es.laterraza.tpv.data.fiscal.AeatXmlValidator
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.EncadenamientoFiscal
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.IdentidadSif
import es.laterraza.tpv.domain.fiscal.InstantaneaFiscal
import es.laterraza.tpv.domain.fiscal.TipoRemision
import es.laterraza.tpv.domain.fiscal.registroAltaDe
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.Venta
import java.net.ServerSocket
import java.net.URL
import java.security.cert.X509Certificate
import javax.net.ssl.SSLSocket
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lo que el PC no puede probar: el TLS de Android (Conscrypt) clasifica los cortes con otras excepciones, y los
 * esquemas se compilan con el lector XML de Android. Solo emulador, con un servidor propio. Nunca sale a la red.
 */
class AeatEnAndroidTest {
    private val titular = Identidad.nueva("Titular sintetico")
    private val sede = Identidad.nueva("Sede sintetica", dns = "localhost")
    private var servidor: ServidorAeatLocal? = null

    private val buena = RespuestasAeat.sobre(RespuestasAeat.registro("Correcto", RespuestasAeat.linea("T-000001", "Correcto")))
    private val lote = RespuestasAeat.lote("T-000001")

    private fun servir(identidad: Identidad = sede, contestar: (SSLSocket) -> Unit) =
        ServidorAeatLocal(titular, identidad, contestar).also { servidor = it }

    private fun enviar(url: URL, con: Identidad = titular, confianza: X509Certificate = sede.cert, lecturaMs: Int = 5_000) = runBlocking {
        AeatSoapClient(url, { con.material }, confiarEn(confianza), conexionMs = 5_000, lecturaMs = lecturaMs).registrar(lote)
    }

    private fun fallo(e: ErrorEnvioFiscal) = ResultadoEnvio.Fallo(e)

    @After
    fun cerrar() {
        servidor?.close()
    }

    @Test
    fun envia_y_lee_la_respuesta() {
        val s = servir { it.responder(buena) }
        val r = enviar(s.url)
        assertTrue(r.toString(), r is ResultadoEnvio.Recibida)
        assertEquals(1, s.peticiones.size)
    }

    @Test
    fun certificado_rechazado_es_configuracion_y_no_timeout() {
        val s = servir { it.responder(buena) }
        assertEquals(fallo(ErrorEnvioFiscal.Configuracion), enviar(s.url, con = Identidad.nueva("Otro titular")))
        assertTrue(s.peticiones.isEmpty())
    }

    @Test
    fun servidor_en_el_que_no_se_confia_no_recibe_nada() {
        val s = servir { it.responder(buena) }
        assertEquals(fallo(ErrorEnvioFiscal.Configuracion), enviar(s.url, confianza = titular.cert))
        assertTrue(s.peticiones.isEmpty())
    }

    @Test
    fun servidor_con_el_nombre_cambiado_no_recibe_nada() {
        val impostor = Identidad.nueva("Impostor", dns = "otra.sede.test")
        val s = servir(impostor) { it.responder(buena) }
        assertEquals(fallo(ErrorEnvioFiscal.Configuracion), enviar(s.url, confianza = impostor.cert))
        assertTrue(s.peticiones.isEmpty())
    }

    @Test
    fun sin_respuesta_es_timeout_y_no_se_repite_solo() {
        val s = servir { Thread.sleep(1_500) }
        assertEquals(fallo(ErrorEnvioFiscal.Timeout), enviar(s.url, lecturaMs = 300))
        assertEquals(1, s.peticiones.size)
    }

    @Test
    fun corte_tras_enviar_es_timeout_y_no_se_repite_solo() {
        val s = servir { }
        assertEquals(fallo(ErrorEnvioFiscal.Timeout), enviar(s.url))
        assertEquals(1, s.peticiones.size)
    }

    @Test
    fun sin_conexion_es_red() {
        val libre = ServerSocket(0).use { it.localPort }
        assertEquals(fallo(ErrorEnvioFiscal.Red), enviar(URL("https://localhost:$libre/")))
    }

    @Test
    fun los_esquemas_se_compilan_y_validan_en_android() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        val xml = peticionSintetica()
        lateinit var validador: AeatXmlValidator
        val compilar = measureTimeMillis { validador = AeatXmlValidator(assets) }
        val validar = measureTimeMillis { assertTrue(validador.validar(xml).valido) }
        // La primera factura paga las dos cosas; las demás, solo la segunda.
        Log.i("AeatEnAndroid", "compilar=$compilar ms validar=$validar ms")
        assertFalse(validador.validar(xml.replace("<sf:TipoHuella>01", "<sf:TipoHuella>99")).valido)
    }

    private fun peticionSintetica(): String {
        val ts = 1_796_803_200_000
        val venta = Venta(
            id = "v", serieId = "T", numero = 1, cuentaId = "c", ts = ts, empleadoId = "e", dispositivoId = "d",
            lineas = listOf(LineaVenta("l1", "p1", "f1", "Plato", "Ración", 1, Cents(1100), null, VatRate(10), false)),
            pago = Pago.efectivo(Cents(1100), Cents(1100)),
            datosFactura = DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA),
        )
        val emisor = Emisor("e", null, "Bar Sintético", "B12345678", null, null, null, 0, "e")
        val cabecera = CabeceraRemision(DatosObligadoAeat("Bar Sintético", "B12345678"), TipoRemision.VOLUNTARIA)
        val instantanea = InstantaneaFiscal(
            venta = venta,
            emisor = emisor,
            sistema = IdentidadSif("Productor sintético", "X0000000T", "TPV", "01", "1.0", "fixture-1", true, false, false),
            cabeceraRemision = cabecera,
            encadenamiento = EncadenamientoFiscal(null),
            registroAlta = registroAltaDe(venta, emisor.nif, "", ts),
            generadoTs = ts,
        )
        return AeatXmlBuilder.construirPeticionRemision(cabecera, listOf(AeatXmlBuilder.construirRegistroFactura(instantanea)))
    }
}
