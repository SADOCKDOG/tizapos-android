package es.laterraza.tpv.application.fiscal

import android.app.Application
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.cargarFixture
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.fiscal.aeat.AeatXmlBuilder
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.data.repo.RoomFiscalDeliveryRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.EncadenamientoFiscal
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.EstadoEnAeat
import es.laterraza.tpv.domain.fiscal.EstadoGlobalAeat
import es.laterraza.tpv.domain.fiscal.EstadoRegistroAeat
import es.laterraza.tpv.domain.fiscal.IdentidadSif
import es.laterraza.tpv.domain.fiscal.InstantaneaFiscal
import es.laterraza.tpv.domain.fiscal.QrFiscal
import es.laterraza.tpv.domain.fiscal.ReferenciaFacturaAnterior
import es.laterraza.tpv.domain.fiscal.TipoRemision
import es.laterraza.tpv.domain.fiscal.construirUrlVerificacion
import es.laterraza.tpv.domain.fiscal.registroAltaDe
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import java.net.URI
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El envío a la AEAT con la cola de verdad y una AEAT programada: qué se manda, cuándo se repite y qué queda. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ProcesadorFiscalTest {

    /** Contesta lo programado, en orden; sin nada programado, todo correcto. */
    private inner class FakeAeat : AeatPort {
        val respuestas = ArrayDeque<(LoteFiscal) -> ResultadoEnvio<RespuestaRemision>>()
        var consulta: ResultadoEnvio<RespuestaConsulta> = ResultadoEnvio.Fallo(ErrorEnvioFiscal.Red)
        val enviados = mutableListOf<LoteFiscal>()
        val consultadas = mutableListOf<FacturaEnAeat>()
        var demora = 0L

        override suspend fun registrar(lote: LoteFiscal): ResultadoEnvio<RespuestaRemision> {
            enviados += lote
            assertEquals("la petición se guarda antes de salir", lote.requestXml, db.aeatSubmissions().findById(lote.id)!!.requestXml)
            delay(demora)
            return (respuestas.removeFirstOrNull() ?: { correcta(it) })(lote)
        }

        override suspend fun consultar(obligado: DatosObligadoAeat, factura: FacturaEnAeat): ResultadoEnvio<RespuestaConsulta> {
            consultadas += factura
            return consulta
        }

        fun falla(error: ErrorEnvioFiscal, veces: Int = 1) = repeat(veces) { respuestas += { ResultadoEnvio.Fallo(error) } }
    }

    private lateinit var db: PosDatabase
    private val reloj = FakeReloj(Ejemplos.T0 + 600_000)
    private var modo = ModoFiscal.PRUEBAS
    private val aeat = FakeAeat()
    private val minuto = 60_000L

    /** Uno nuevo cada vez, como tras reiniciar la app: lo que cuenta está en la base. */
    private val procesador
        get() = ProcesadorFiscal(RoomFiscalDeliveryRepository(db), aeat, AeatXmlBuilder::construirPeticionRemision, { modo }, reloj)

    @Before
    fun abrir() = runBlocking<Unit> {
        db = baseEnMemoria()
        cargarFixture(db)
        RoomEmisorRepository(db).insertar(Ejemplos.EMISOR)
    }

    @After
    fun cerrar() = db.close()

    private fun resultado(lote: LoteFiscal, estado: EstadoRegistroAeat, duplicado: EstadoEnAeat? = null) =
        lote.registros.map { ResultadoRegistroAeat(it.id, estado, emptyList(), emptyList(), duplicado) }

    private fun correcta(lote: LoteFiscal) = ResultadoEnvio.Recibida(
        RespuestaRemision(null, "CSV-1", 60, EstadoGlobalAeat.CORRECTO, resultado(lote, EstadoRegistroAeat.CORRECTO)),
    )

    private fun duplicada(lote: LoteFiscal) = ResultadoEnvio.Recibida(
        RespuestaRemision(
            null, null, 60, EstadoGlobalAeat.INCORRECTO, resultado(lote, EstadoRegistroAeat.INCORRECTO, EstadoEnAeat.CORRECTO),
        ),
    )

    private suspend fun emitir(numero: Long): String {
        val cuenta = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(Ejemplos.CANA))
        var n = 0
        val v = Venta.deCuenta(
            cuenta, "v-$numero", "T", numero, Ejemplos.T0 + numero, Ejemplos.ACTOR, Pago.efectivo(cuenta.total(), Cents.of(20)),
        ) { "v-$numero-${n++}" }.copy(emisorId = Ejemplos.EMISOR.id)
        val ultimo = db.fiscalRecords().lastInFiscalChain("rehearsal")
        val anterior = ultimo?.let { ReferenciaFacturaAnterior(Ejemplos.EMISOR.nif, "T-00000${numero - 1}", "09-10-2025", it.ownHuella) }
        val foto = InstantaneaFiscal(
            v, Ejemplos.EMISOR, IdentidadSif("Productor", "X0000000T", "TPV", "T", "1", "T", true, false, false),
            CabeceraRemision(DatosObligadoAeat(Ejemplos.EMISOR.titular, Ejemplos.EMISOR.nif), TipoRemision.VOLUNTARIA),
            EncadenamientoFiscal(anterior), registroAltaDe(v, Ejemplos.EMISOR.nif, anterior?.huella.orEmpty(), v.ts), v.ts,
        )
        val qr = construirUrlVerificacion(QrFiscal.desde(foto), URI("https://prewww2.aeat.es/wlpl/TIKE-CONT/ValidarQR")).toASCIIString()
        RoomSaleRepository(db, reloj).registrarFiscal(v, EmisionFiscalPreparada(foto, AeatXmlBuilder.construirRegistroFactura(foto), qr))
        return db.fiscalRecords().findByInvoiceId(v.id)!!.id
    }

    private suspend fun estado(recordId: String) = db.fiscalRecords().findById(recordId)!!.aeatStatus
    private suspend fun transporte() = db.aeatSubmissions().findById(aeat.enviados.last().id)!!.estadoTransporte

    @Test
    fun `envia lo pendiente en el orden de la cadena y guarda el resultado`() = runBlocking<Unit> {
        val a = emitir(1)
        val b = emitir(2)

        assertEquals(2, procesador.procesarPendientes())

        assertEquals(listOf(a, b), aeat.enviados.single().registros.map { it.id })
        assertTrue(aeat.enviados.single().requestXml!!.contains("T-000001"))
        assertEquals("accepted", estado(a))
        assertEquals("CSV-1", db.aeatSubmissions().findById(aeat.enviados.single().id)!!.csv)
        assertEquals("no queda nada", 0, procesador.procesarPendientes())
        assertEquals(1, aeat.enviados.size)
    }

    @Test
    fun `sin respuesta reenvia el mismo mensaje cada vez mas tarde y no emite otra factura`() = runBlocking<Unit> {
        emitir(1)
        aeat.falla(ErrorEnvioFiscal.Timeout, veces = 2)

        procesador.procesarPendientes()
        assertEquals("TIMEOUT_INDETERMINADO", transporte())
        reloj.ts += minuto - 1
        procesador.procesarPendientes()
        assertEquals("aún no toca", 1, aeat.enviados.size)
        reloj.ts += 1
        procesador.procesarPendientes()
        assertEquals(2, aeat.enviados.size)
        reloj.ts += 2 * minuto - 1
        procesador.procesarPendientes()
        assertEquals("la segunda espera es el doble", 2, aeat.enviados.size)
        reloj.ts += 1
        procesador.procesarPendientes()

        assertEquals(3, aeat.enviados.size)
        assertEquals(1, aeat.enviados.map { it.id to it.requestXml }.distinct().size)
        assertEquals(1, db.fiscalRecords().count())
        assertEquals("RESPUESTA_RECIBIDA", transporte())
    }

    @Test
    fun `la espera crece hasta una hora`() {
        assertEquals(listOf(1L, 2L, 4L, 32L, 60L, 60L), listOf(0, 1, 2, 5, 6, 500).map { ProcesadorFiscal.esperaTras(it) / minuto })
    }

    @Test
    fun `sin red se prueba cada minuto`() = runBlocking<Unit> {
        emitir(1)
        aeat.falla(ErrorEnvioFiscal.Red, veces = 5)
        repeat(6) {
            procesador.procesarPendientes()
            reloj.ts += minuto
        }
        assertEquals(6, aeat.enviados.size)
        assertEquals("RESPUESTA_RECIBIDA", transporte())
    }

    @Test
    fun `un reenvio que vuelve como duplicado de la misma factura queda aceptado`() = runBlocking<Unit> {
        val id = emitir(1)
        aeat.falla(ErrorEnvioFiscal.Timeout)
        procesador.procesarPendientes()
        aeat.respuestas += ::duplicada
        aeat.consulta = ResultadoEnvio.Recibida(RespuestaConsulta(EstadoEnAeat.CORRECTO, db.fiscalRecords().findById(id)!!.ownHuella))
        reloj.ts += minuto

        assertEquals(1, procesador.procesarPendientes())

        assertEquals("accepted", estado(id))
        assertEquals(listOf(FacturaEnAeat(Ejemplos.EMISOR.nif, "T-000001", "09-10-2025")), aeat.consultadas)
    }

    @Test
    fun `un duplicado que es otra factura con el mismo numero pide atencion`() = runBlocking<Unit> {
        val id = emitir(1)
        aeat.respuestas += ::duplicada
        aeat.consulta = ResultadoEnvio.Recibida(RespuestaConsulta(EstadoEnAeat.CORRECTO, "F".repeat(64)))

        procesador.procesarPendientes()

        assertEquals("incorrect", estado(id))
        assertEquals(1, db.fiscalOutbox().countByState("attention"))
    }

    @Test
    fun `si no se puede aclarar un duplicado se vuelve a intentar todo`() = runBlocking<Unit> {
        val id = emitir(1)
        aeat.respuestas += ::duplicada
        aeat.consulta = ResultadoEnvio.Fallo(ErrorEnvioFiscal.Timeout)

        assertEquals(0, procesador.procesarPendientes())

        assertEquals("pending", estado(id))
        assertEquals("TIMEOUT_INDETERMINADO", transporte())
    }

    @Test
    fun `una peticion mal hecha detiene la cola hasta que se reanude`() = runBlocking<Unit> {
        emitir(1)
        aeat.falla(ErrorEnvioFiscal.SoapClient(4102))
        procesador.procesarPendientes()
        emitir(2)
        val entrega = RoomFiscalDeliveryRepository(db)
        reloj.ts += 24 * 60 * minuto
        procesador.procesarPendientes()

        assertEquals("ni se repite ni la adelanta otra", 1, aeat.enviados.size)
        assertNull(entrega.proximoEnvioTs())
        assertEquals("SOAP_CLIENT:4102", estadoDeLaCola(entrega).detenidaPor)

        entrega.reanudar(reloj.ts)
        procesador.procesarPendientes()
        assertEquals(2, aeat.enviados.size)
        assertEquals(aeat.enviados[0].requestXml, aeat.enviados[1].requestXml)
        assertNull(estadoDeLaCola(entrega).detenidaPor)
    }

    private suspend fun estadoDeLaCola(e: FiscalDeliveryRepository): EstadoEnvioFiscal = e.observarEstado().first()

    @Test
    fun `tras un corte a medias se reenvia la peticion guardada`() = runBlocking<Unit> {
        emitir(1)
        val entrega = RoomFiscalDeliveryRepository(db)
        val lote = entrega.reservarLote(reloj.ts, 1000)!!
        entrega.guardarPeticion(lote.id, lote.leaseToken, "<PeticionGuardada/>")
        // Aquí muere el proceso: nadie guarda respuesta ni reprograma.
        procesador.procesarPendientes()
        assertTrue("la reserva aún no ha vencido", aeat.enviados.isEmpty())
        reloj.ts += 5 * minuto
        procesador.procesarPendientes()
        assertEquals("<PeticionGuardada/>", aeat.enviados.single().requestXml)
    }

    @Test
    fun `dos llamadas a la vez hacen un solo envio`() = runBlocking<Unit> {
        emitir(1)
        aeat.demora = 50
        val p = procesador
        coroutineScope { listOf(async { p.procesarPendientes() }, async { p.procesarPendientes() }).awaitAll() }
        assertEquals(1, aeat.enviados.size)
    }

    @Test
    fun `en ENSAYO no se envia nada aunque la cola tenga pendientes`() = runBlocking<Unit> {
        emitir(1)
        modo = ModoFiscal.ENSAYO
        assertEquals(0, procesador.procesarPendientes())
        assertTrue(aeat.enviados.isEmpty())
    }

    /** Una cola de mentira, para mirar solo cuándo despierta el bucle. */
    private class FakeEntrega : FiscalDeliveryRepository {
        val estado = MutableStateFlow(EstadoEnvioFiscal(0, null, null, null))
        val reservas = mutableListOf<Long>()
        var fallar = false
        override suspend fun reservarLote(ahora: Long, limite: Int): LoteFiscal? {
            reservas += ahora
            if (fallar) error("base bloqueada")
            return null
        }
        override suspend fun guardarPeticion(idPeticionLocal: String, leaseToken: String, requestXml: String) = Unit
        override suspend fun guardarRespuesta(idPeticionLocal: String, leaseToken: String, respuesta: RespuestaRemision, recibidaTs: Long) = Unit
        override suspend fun reprogramar(
            idPeticionLocal: String, leaseToken: String, registroIds: List<String>, proximoIntentoTs: Long, error: ErrorEnvioFiscal,
        ) = Unit
        override suspend fun detener(idPeticionLocal: String, leaseToken: String, error: ErrorEnvioFiscal) = Unit
        override suspend fun reanudar(ahora: Long) = Unit
        override suspend fun proximoEnvioTs(): Long? = null
        override fun observarEstado() = estado
        override fun observarAvisos() = MutableStateFlow(emptyList<FacturaConAviso>())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `el bucle despierta con cada factura nueva y un fallo no lo para`() = runTest {
        val entrega = FakeEntrega()
        val fallos = mutableListOf<Exception>()
        val p = ProcesadorFiscal(
            entrega, aeat, AeatXmlBuilder::construirPeticionRemision, { modo },
            object : Clock by reloj { override fun ahora() = testScheduler.currentTime },
        )
        backgroundScope.launch { p.atender { fallos += it } }
        runCurrent()
        assertEquals(listOf(0L), entrega.reservas)
        advanceTimeBy(10_000)
        entrega.estado.value = entrega.estado.value.copy(pendientes = 1)
        runCurrent()
        assertEquals("sin esperar a la revisión", listOf(0L, 10_000L), entrega.reservas)

        entrega.fallar = true
        entrega.estado.value = entrega.estado.value.copy(pendientes = 2)
        runCurrent()
        assertEquals(1, fallos.size)
        entrega.fallar = false
        advanceTimeBy(minuto + 1)
        assertEquals(4, entrega.reservas.size)
        assertEquals(1, fallos.size)
    }
}
