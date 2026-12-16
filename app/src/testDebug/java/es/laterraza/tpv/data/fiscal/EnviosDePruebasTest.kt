package es.laterraza.tpv.data.fiscal

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.fiscal.EstadoEnvioFiscal
import es.laterraza.tpv.application.fiscal.FacturaConAviso
import es.laterraza.tpv.application.fiscal.FiscalDeliveryRepository
import es.laterraza.tpv.application.fiscal.LoteFiscal
import es.laterraza.tpv.application.fiscal.RespuestaRemision
import es.laterraza.tpv.application.gestion.GuardarEmisor
import es.laterraza.tpv.data.fiscal.aeat.AndroidKeyChainCertificateProvider
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import es.laterraza.tpv.ui.core.gestion.FiscalPantalla
import es.laterraza.tpv.ui.core.gestion.FiscalViewModel
import es.laterraza.tpv.ui.core.gestion.casosGestion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gestión › Fiscal de la app de pruebas: facturar con datos inventados, certificado, conexión y estado de la cola. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1280dp-h1600dp")
class EnviosDePruebasTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private class FakeEntrega : FiscalDeliveryRepository {
        val estado = MutableStateFlow(EstadoEnvioFiscal(0, null, null, null))
        val avisos = MutableStateFlow<List<FacturaConAviso>>(emptyList())
        val reanudadas = mutableListOf<Long>()
        override suspend fun reservarLote(ahora: Long, limite: Int): LoteFiscal? = null
        override suspend fun guardarPeticion(idPeticionLocal: String, leaseToken: String, requestXml: String) = Unit
        override suspend fun guardarRespuesta(idPeticionLocal: String, leaseToken: String, respuesta: RespuestaRemision, recibidaTs: Long) = Unit
        override suspend fun reprogramar(
            idPeticionLocal: String, leaseToken: String, registroIds: List<String>, proximoIntentoTs: Long, error: ErrorEnvioFiscal,
        ) = Unit
        override suspend fun detener(idPeticionLocal: String, leaseToken: String, error: ErrorEnvioFiscal) = Unit
        override suspend fun reanudar(ahora: Long) { reanudadas += ahora }
        override suspend fun proximoEnvioTs(): Long? = null
        override fun observarEstado() = estado
        override fun observarAvisos() = avisos
    }

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun prefs(nombre: String) = app.getSharedPreferences(nombre, Context.MODE_PRIVATE)

    private val e = Escenario().also {
        it.sesion.abrir()
        runBlocking { it.emisores.insertar(Ejemplos.EMISOR) }
    }
    private val modo = ModoFiscalDePruebas(prefs("modo"))
    private val sesion = SesionAeatPruebas()
    private val certificado = AndroidKeyChainCertificateProvider(prefs("certificado"), { null }, { null })
    private val entrega = FakeEntrega()
    private var aliasElegido: String? = "pruebas-aeat"
    private val envios = EnviosDePruebas(
        modo, sesion, certificado, entrega, GuardarEmisor(e.tx, e.emisores, e.sesion, e.auditoria, e.reloj, e.ids), e.reloj, e.zona,
    ) { _, alElegir -> alElegir(aliasElegido) }

    private fun pantalla() {
        compose.setContent { FiscalPantalla(FiscalViewModel(casosGestion(e, seccionEnvios = envios))) }
        compose.waitForIdle()
    }

    private fun pulsar(texto: String) {
        compose.onNodeWithText(texto).performClick()
        compose.waitForIdle()
    }

    private fun interruptor(tag: String) = compose.onNodeWithTag(tag)
    private fun tocar(tag: String) {
        interruptor(tag).performClick()
        compose.waitForIdle()
    }

    private fun activada() {
        modo.perfilSintetico = true
        pantalla()
    }

    @Test
    fun `apagado la pestaña es la de ensayo y no enseña nada de envios`() {
        pantalla()
        compose.onNodeWithText("Cadena fiscal (ensayo)").assertExists()
        interruptor(EnviosDePruebas.TAG_FACTURAR).assertIsOff()
        compose.onNodeWithText("Elegir certificado de pruebas").assertDoesNotExist()
        compose.onNodeWithText("Pendientes de enviar", substring = true).assertDoesNotExist()
    }

    @Test
    fun `activarlo se confirma, pone los datos inventados y lo apunta`() {
        pantalla()
        tocar(EnviosDePruebas.TAG_FACTURAR)
        assertFalse("sin confirmar no cambia nada", modo.perfilSintetico)
        pulsar("Cancelar")
        assertEquals(Ejemplos.EMISOR.nif, runBlocking { e.emisores.vigente() }!!.nif)

        tocar(EnviosDePruebas.TAG_FACTURAR)
        pulsar("Facturar en pruebas")

        assertTrue(modo.perfilSintetico)
        assertEquals(PerfilFiscal.SINTETICO.nif, runBlocking { e.emisores.vigente() }!!.nif)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.EMISOR_CAMBIADO })
        compose.onNodeWithText("Cadena fiscal (pruebas)").assertExists()
        compose.onNodeWithText("Es un ensayo: no se envía a la AEAT ni sale en el ticket.").assertDoesNotExist()
    }

    @Test
    fun `sin sesion del encargado no se activa y lo dice`() {
        pantalla()
        tocar(EnviosDePruebas.TAG_FACTURAR)
        e.sesion.cerrar()
        pulsar("Facturar en pruebas")
        assertFalse(modo.perfilSintetico)
        compose.onNodeWithText("cambiar los datos del bar", substring = true).assertExists()
    }

    @Test
    fun `sin certificado no se puede conectar, y conectar se confirma`() {
        activada()
        compose.onNodeWithText("Sin conectar: contesta una AEAT de mentira.").assertExists()
        interruptor(EnviosDePruebas.TAG_CONECTAR).assertIsNotEnabled()
        pulsar("Elegir certificado de pruebas")
        compose.onNodeWithText("Certificado de pruebas: elegido").assertExists()
        interruptor(EnviosDePruebas.TAG_CONECTAR).assertIsEnabled()

        tocar(EnviosDePruebas.TAG_CONECTAR)
        assertFalse("sin confirmar no se conecta", sesion.abierta)
        pulsar("Conectar")
        assertTrue(sesion.abierta)
        interruptor(EnviosDePruebas.TAG_CONECTAR).assertIsOn()

        tocar(EnviosDePruebas.TAG_FACTURAR)
        assertFalse("al dejar de facturar se desconecta", sesion.abierta)
        assertFalse(modo.perfilSintetico)
    }

    @Test
    fun `cancelar el selector de Android deja el certificado como estaba`() {
        aliasElegido = null
        activada()
        pulsar("Elegir certificado de pruebas")
        assertNull(certificado.alias)
        compose.onNodeWithText("Certificado de pruebas: sin elegir").assertExists()
    }

    @Test
    fun `la cola dice lo pendiente, el proximo envio, el ultimo fallo y el justificante`() {
        entrega.estado.value = EstadoEnvioFiscal(3, e.reloj.ts + 120_000, null, "CSV-9", ultimoError = "TIMEOUT")
        activada()
        compose.onNodeWithText("Pendientes de enviar: 3").assertExists()
        // Ejemplos.T0 son las 10:53 en Madrid.
        compose.onNodeWithText("Próximo envío: 10:55").assertExists()
        compose.onNodeWithText("La AEAT no contestó: se reenviará lo mismo.").assertExists()
        compose.onNodeWithText("Último justificante (CSV): CSV-9").assertExists()
        compose.onNodeWithText("Volver a enviar").assertDoesNotExist()
    }

    @Test
    fun `detenida dice el codigo y volver a enviar la reanuda`() {
        entrega.estado.value = EstadoEnvioFiscal(0, null, null, null, detenidaPor = "SOAP_CLIENT:4102")
        activada()
        compose.onNodeWithText("La AEAT no admite la petición (código 4102)", substring = true).assertExists()
        pulsar("Volver a enviar")
        assertEquals(listOf(e.reloj.ts), entrega.reanudadas)
    }

    @Test
    fun `las facturas que piden atencion salen con su numero y sin datos personales`() {
        entrega.avisos.value = listOf(
            FacturaConAviso("T-000003", aceptada = false, codigos = listOf("1100")),
            FacturaConAviso("F-000001", aceptada = true, codigos = emptyList()),
        )
        activada()
        compose.onNodeWithText("T-000003: rechazada por la AEAT (código 1100)").assertExists()
        compose.onNodeWithText("F-000001: aceptada con errores").assertExists()
        for (nif in listOf(Ejemplos.EMISOR.nif, PerfilFiscal.SINTETICO.nif)) {
            compose.onAllNodesWithText(nif, substring = true).assertCountEquals(0)
        }
    }

    @Test
    fun `cada fallo tiene su texto`() {
        val claves = listOf(
            ErrorEnvioFiscal.Configuracion, ErrorEnvioFiscal.Red, ErrorEnvioFiscal.Timeout, ErrorEnvioFiscal.RespuestaInvalida,
            ErrorEnvioFiscal.SoapServer(), ErrorEnvioFiscal.SoapClient(),
        ).map { it.clave }
        assertEquals(claves.size, claves.map(::textoDelError).toSet().size)
        assertFalse(claves.map(::textoDelError).contains("Fallo al enviar"))
    }
}
