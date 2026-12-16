package es.laterraza.tpv.data.repo

import android.app.Application
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.fiscal.EmisionFiscalPreparada
import es.laterraza.tpv.application.fiscal.FacturaConAviso
import es.laterraza.tpv.application.fiscal.RespuestaRemision
import es.laterraza.tpv.application.fiscal.ResultadoRegistroAeat
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.cargarFixture
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.CashShiftEntity
import es.laterraza.tpv.data.fiscal.aeat.AeatXmlBuilder
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.EncadenamientoFiscal
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.EstadoGlobalAeat
import es.laterraza.tpv.domain.fiscal.EstadoRegistroAeat
import es.laterraza.tpv.domain.fiscal.EstadoTransporteFiscal
import es.laterraza.tpv.domain.fiscal.IdentidadSif
import es.laterraza.tpv.domain.fiscal.InstantaneaFiscal
import es.laterraza.tpv.domain.fiscal.QrFiscal
import es.laterraza.tpv.domain.fiscal.ReferenciaFacturaAnterior
import es.laterraza.tpv.domain.fiscal.RegistroAlta
import es.laterraza.tpv.domain.fiscal.TipoRemision
import es.laterraza.tpv.domain.fiscal.construirUrlVerificacion
import es.laterraza.tpv.domain.fiscal.huella
import es.laterraza.tpv.domain.fiscal.registroAltaDe
import es.laterraza.tpv.domain.fiscal.urlVerificacionCorresponde
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.venta.ClasificacionFiscalAeat
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.net.URI
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EnvioFiscalRoomTest {
    private lateinit var db: PosDatabase
    private lateinit var repo: RoomSaleRepository

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        cargarFixture(db)
        RoomEmisorRepository(db).insertar(Ejemplos.EMISOR)
        repo = RoomSaleRepository(db, FakeReloj(Ejemplos.T0))
    }

    @After
    fun cerrar() = db.close()

    private fun venta(numero: Long, id: String = "fiscal-$numero"): Venta {
        val cuenta = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(Ejemplos.CANA, cantidad = 2))
        var linea = 0
        return Venta.deCuenta(
            cuenta, id, "T", numero, Ejemplos.T0 + numero * 60_000, Ejemplos.ACTOR,
            Pago.efectivo(cuenta.total(), Cents.of(20)),
        ) { "fiscal-$numero-line-${linea++}" }.copy(emisorId = Ejemplos.EMISOR.id)
    }

    private fun preparada(v: Venta, anterior: String = ""): EmisionFiscalPreparada {
        val registro = registroAltaDe(v, Ejemplos.EMISOR.nif, anterior, v.ts + 1_000)
        val encadenamiento = EncadenamientoFiscal(
            anterior.takeIf(String::isNotEmpty)?.let {
                ReferenciaFacturaAnterior(Ejemplos.EMISOR.nif, "T-000001", "01-01-2026", it)
            },
        )
        val instantanea = InstantaneaFiscal(
            venta = v,
            emisor = Ejemplos.EMISOR,
            sistema = IdentidadSif("Productor test", "X0000000T", "TPV test", "T", "1", "TEST", true, false, false),
            cabeceraRemision = CabeceraRemision(DatosObligadoAeat("Obligado test", "X0000000T"), TipoRemision.VOLUNTARIA),
            encadenamiento = encadenamiento,
            registroAlta = registro,
            generadoTs = v.ts + 1_000,
        )
        return EmisionFiscalPreparada(
            instantanea = instantanea,
            xmlPayload = AeatXmlBuilder.construirRegistroFactura(instantanea),
            qrPayload = construirUrlVerificacion(
                QrFiscal.desde(instantanea),
                URI("https://prewww2.aeat.es/wlpl/TIKE-CONT/ValidarQR"),
            ).toASCIIString(),
        )
    }

    @Test
    fun `registro fiscal preparado persiste instantanea versionada XML QR y outbox en conjunto`() = runBlocking<Unit> {
        val v = venta(1)
        val emision = preparada(v)
        repo.registrarFiscal(v, emision)

        val record = db.fiscalRecords().findByInvoiceId(v.id)!!
        assertTrue(record.payloadJson.contains("\"version\":2"))
        assertTrue(record.payloadJson.contains("\"clasificacionFiscal\":\"S1\""))
        assertEquals(emision.xmlPayload, record.xmlPayload)
        assertTrue(urlVerificacionCorresponde(record.qrPayload, QrFiscal.desde(emision.instantanea)))
        assertEquals(1, db.fiscalOutbox().count())
        assertEquals("pending", record.aeatStatus)
        assertEquals(v.datosFactura, repo.venta(v.id)!!.datosFactura)
    }

    @Test
    fun `instantanea congela clasificacion fiscal explicitada independiente del porcentaje`() {
        val base = venta(2)
        val ventaExenta = base.copy(
            lineas = base.lineas.map {
                it.copy(iva = VatRate(0), clasificacionFiscal = ClasificacionFiscalAeat.EXENTA_E2)
            },
        )
        val payload = instantaneaFiscalJson(preparada(ventaExenta).instantanea)

        assertTrue(payload.contains("\"version\":2"))
        assertTrue(payload.contains("\"iva\":0"))
        assertTrue(payload.contains("\"clasificacionFiscal\":\"E2\""))
    }

    @Test
    fun `XML valido de otra instantanea se rechaza sin persistir venta ni registros y con error generico`() = runBlocking<Unit> {
        val v = venta(1, "sensible-venta-uno")
        val otraInstantanea = preparada(venta(2, "sensible-venta-dos"))
        val emisionIncoherente = preparada(v).copy(xmlPayload = otraInstantanea.xmlPayload)

        val error = runCatching { repo.registrarFiscal(v, emisionIncoherente) }.exceptionOrNull()

        assertTrue("El rechazo debe indicar un error genérico", error is IllegalArgumentException)
        assertEquals("El XML fiscal no coincide con la instantánea.", error?.message)
        assertFalse(error?.message.orEmpty().contains("sensible-"))
        assertFalse(error?.message.orEmpty().contains("X0000000T"))
        assertFalse(error?.message.orEmpty().contains("<lr:"))
        assertNull(db.sales().findById(v.id))
        assertNull(db.fiscalRecords().findByInvoiceId(v.id))
        assertEquals(0, db.sales().countSales())
        assertEquals(0, db.fiscalRecords().count())
        assertEquals(0, db.outbox().countByType("sale"))
        assertEquals(0, db.fiscalOutbox().count())
    }

    @Test
    fun `QR con datos de otra factura o destino ajeno se rechaza antes de persistir`() = runBlocking<Unit> {
        val v = venta(1, "qr-sensible")
        val preparada = preparada(v)
        val qrDeOtraFactura = preparada(venta(2, "otra-factura")).qrPayload
        val casos = listOf(
            preparada.copy(qrPayload = qrDeOtraFactura),
            preparada.copy(qrPayload = preparada.qrPayload.replace("prewww2.aeat.es", "example.test")),
        )

        casos.forEach { incoherente ->
            val error = runCatching { repo.registrarFiscal(v, incoherente) }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
            assertEquals("El QR fiscal no coincide con la instantánea.", error?.message)
            assertFalse(error?.message.orEmpty().contains("qr-sensible"))
            assertNull(db.sales().findById(v.id))
            assertNull(db.fiscalRecords().findByInvoiceId(v.id))
            assertEquals(0, db.fiscalOutbox().count())
        }
    }

    @Test
    fun `fallo en cada insercion fiscal revierte venta y colas completas`() = runBlocking<Unit> {
        val puntos = listOf("sales", "outbox", "fiscal_records", "fiscal_outbox")
        for (tabla in puntos) {
            val v = venta((puntos.indexOf(tabla) + 1).toLong(), "fallo-$tabla")
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fallo_${tabla} BEFORE INSERT ON `$tabla` " +
                    "BEGIN SELECT RAISE(ABORT, 'fallo inyectado'); END",
            )

            val resultado = runCatching { repo.registrarFiscal(v, preparada(v)) }

            assertTrue("Debe fallar inserción en $tabla", resultado.isFailure)
            assertNull(db.sales().findById(v.id))
            assertNull(db.fiscalRecords().findByInvoiceId(v.id))
            assertEquals(0, db.outbox().countByType("sale"))
            assertEquals(0, db.fiscalOutbox().count())
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fallo_${tabla}")
        }
    }

    @Test
    fun `registro fiscal rechaza una instantanea que no corresponde a la venta`() = runBlocking<Unit> {
        val v = venta(1)
        val incoherente = preparada(v.copy(numero = 2))
        assertTrue(runCatching { repo.registrarFiscal(v, incoherente) }.isFailure)
        assertEquals(0, db.sales().countSales())
    }

    @Test
    fun `una referencia anterior obsoleta aborta la emision sin escribir`() = runBlocking<Unit> {
        val primera = venta(1)
        repo.registrarFiscal(primera, preparada(primera))
        val segunda = venta(2)
        val obsoleta = preparada(segunda, "F".repeat(64))

        assertTrue(runCatching { repo.registrarFiscal(segunda, obsoleta) }.isFailure)
        assertNull(db.sales().findById(segunda.id))
        assertEquals(1, db.fiscalOutbox().count())
    }

    @Test
    fun `la API legacy conserva rehearsal y no genera fiscal outbox`() = runBlocking<Unit> {
        val v = venta(1)
        repo.registrar(v)
        assertEquals("rehearsal", db.fiscalRecords().findByInvoiceId(v.id)!!.aeatStatus)
        assertEquals(0, db.fiscalOutbox().count())
    }

    @Test
    fun `la cadena VERIFACTU comienza separada del historico rehearsal`() = runBlocking<Unit> {
        val historica = venta(1, "legacy-rehearsal")
        repo.registrar(historica)
        val fiscal = venta(2, "fiscal-pruebas")

        repo.registrarFiscal(fiscal, preparada(fiscal))

        val registroFiscal = db.fiscalRecords().findByInvoiceId(fiscal.id)!!
        assertEquals("", registroFiscal.prevHuella)
        assertEquals(listOf(fiscal.ticket), RoomCadenaFiscal(db).registros().map { it.ticket })
    }

    @Test
    fun `guardarPeticion fija XML byte a byte idempotente y reservar tras reinicio lo recupera`() = runBlocking<Unit> {
        val v = venta(1)
        repo.registrarFiscal(v, preparada(v))
        val entrega = RoomFiscalDeliveryRepository(db)
        val ahora = Ejemplos.T0 + 120_000
        val lote = entrega.reservarLote(ahora, 10)!!
        assertNull(lote.requestXml)
        val xmlExacto = "<Peticion lote=\"sintetico\"><Registro id=\"${v.id}\"/></Peticion>"

        entrega.guardarPeticion(lote.id, lote.leaseToken, xmlExacto)
        entrega.guardarPeticion(lote.id, lote.leaseToken, xmlExacto)
        assertTrue(runCatching { entrega.guardarPeticion(lote.id, lote.leaseToken, "$xmlExacto ") }.isFailure)

        val trasReinicio = RoomFiscalDeliveryRepository(db).reservarLote(ahora + 6 * 60_000, 10)!!
        assertEquals(lote.id, trasReinicio.id)
        assertTrue(lote.leaseToken != trasReinicio.leaseToken)
        assertEquals(xmlExacto, trasReinicio.requestXml)
        assertTrue(runCatching { entrega.guardarPeticion(lote.id, lote.leaseToken, xmlExacto) }.isFailure)
        entrega.guardarPeticion(trasReinicio.id, trasReinicio.leaseToken, xmlExacto)
    }

    @Test
    fun `guardarRespuesta exige que el XML de solicitud ya esté fijado`() = runBlocking<Unit> {
        val v = venta(1)
        repo.registrarFiscal(v, preparada(v))
        val entrega = RoomFiscalDeliveryRepository(db)
        val lote = entrega.reservarLote(Ejemplos.T0 + 120_000, 10)!!
        val respuesta = RespuestaRemision(
            idPeticion = "peticion-sintetica",
            csv = "CSV-SINTETICO",
            tiempoEsperaEnvio = 60,
            resultadoGlobal = EstadoGlobalAeat.CORRECTO,
            registros = emptyList(),
        )

        assertTrue(runCatching { entrega.guardarRespuesta(lote.id, lote.leaseToken, respuesta, Ejemplos.T0 + 121_000) }.isFailure)
    }

    @Test
    fun `la respuesta conserva id CSV espera transporte y resultado por linea`() = runBlocking<Unit> {
        val v = venta(1)
        repo.registrarFiscal(v, preparada(v))
        val record = db.fiscalRecords().findByInvoiceId(v.id)!!
        val entrega = RoomFiscalDeliveryRepository(db)
        val lote = entrega.reservarLote(Ejemplos.T0 + 120_000, 10)!!
        val submission = lote.id
        entrega.guardarPeticion(submission, lote.leaseToken, "<Peticion id=\"${v.id}\"/>")
        val incompleta = RespuestaRemision(
            idPeticion = "peticion-sintetica",
            csv = "CSV-SINTETICO",
            tiempoEsperaEnvio = 60,
            resultadoGlobal = EstadoGlobalAeat.CORRECTO,
            registros = emptyList(),
        )
        assertTrue(runCatching {
            entrega.guardarRespuesta(submission, lote.leaseToken, incompleta, Ejemplos.T0 + 121_000)
        }.isFailure)
        assertEquals(1, db.fiscalOutbox().countByState("reserved"))
        entrega.guardarRespuesta(
            submission,
            lote.leaseToken,
            RespuestaRemision(
                idPeticion = "peticion-sintetica",
                csv = "CSV-SINTETICO",
                tiempoEsperaEnvio = 60,
                resultadoGlobal = EstadoGlobalAeat.PARCIALMENTE_CORRECTO,
                registros = listOf(
                    ResultadoRegistroAeat(record.id, EstadoRegistroAeat.ACEPTADO_CON_ERRORES, listOf("1150"), listOf("Aviso sintético")),
                ),
            ),
            Ejemplos.T0 + 121_000,
        )

        val guardada = db.aeatSubmissions().findById(submission)!!
        assertEquals("peticion-sintetica", guardada.idPeticion)
        assertEquals("CSV-SINTETICO", guardada.csv)
        assertEquals(60, guardada.tiempoEsperaEnvio)
        assertEquals(EstadoTransporteFiscal.RESPUESTA_RECIBIDA.name, guardada.estadoTransporte)
        assertEquals("[\"1150\"]", db.aeatSubmissions().records(submission).single().codigosError)
        assertFalse(db.fiscalOutbox().hasReservados(Ejemplos.T0 + 130_000))
    }

    @Test
    fun `lecturas de ventas en lote rehidratan los datos de factura desde la instantanea`() = runBlocking<Unit> {
        db.cashShifts().insert(
            CashShiftEntity(
                id = "turno-sintetico",
                openedTs = Ejemplos.T0,
                closedTs = null,
                initialCents = 0,
                countedCents = null,
                discrepancyCents = null,
                notes = null,
            ),
        )
        val v = venta(1).copy(serieId = "F", turnoId = "turno-sintetico").copy(
            datosFactura = DatosFactura(
                tipoDocumento = TipoDocumentoFactura.COMPLETA_ART_6,
                destinatario = DestinatarioFiscal(
                    "Cliente de prueba",
                    "Calle de prueba 1",
                    IdentificacionDestinatario(nif = "12345678Z"),
                ),
            ),
        )
        val emision = preparada(v)
        assertEquals(v.datosFactura, emision.instantanea.venta.datosFactura)
        val payload = instantaneaFiscalJson(emision.instantanea)
        assertTrue(payload, payload.contains("Cliente de prueba"))
        repo.registrarFiscal(v, emision)

        assertEquals(v.datosFactura, repo.ventasEntre(0, Long.MAX_VALUE).single().datosFactura)
        assertEquals(v.datosFactura, repo.completadasEntre(0, Long.MAX_VALUE).single().datosFactura)
        assertEquals(v.datosFactura, repo.ventasDelTurno(requireNotNull(v.turnoId)).single().datosFactura)
    }

    // --- Orden, esperas y resultado por línea de la cola ---

    private val ahora = Ejemplos.T0 + 600_000

    /** Emite [cuantas] ventas encadenadas y devuelve los ids de sus registros, en orden de cadena. */
    private suspend fun emitir(cuantas: Int, desde: Long = 1): List<String> = (desde until desde + cuantas).map { n ->
        val anterior = db.fiscalRecords().lastInFiscalChain("rehearsal")?.ownHuella.orEmpty()
        val v = venta(n)
        repo.registrarFiscal(v, preparada(v, anterior))
        db.fiscalRecords().findByInvoiceId(v.id)!!.id
    }

    private fun respuesta(global: EstadoGlobalAeat, espera: Int?, lineas: List<Pair<String, EstadoRegistroAeat>>) = RespuestaRemision(
        idPeticion = "peticion", csv = "CSV", tiempoEsperaEnvio = espera, resultadoGlobal = global,
        registros = lineas.map { (id, estado) -> ResultadoRegistroAeat(id, estado, emptyList(), emptyList()) },
    )

    /** Reserva, fija la petición y contesta todo correcto a las [recibida]. */
    private suspend fun enviarBien(entrega: RoomFiscalDeliveryRepository, espera: Int?, recibida: Long = ahora) {
        val lote = entrega.reservarLote(recibida, 1000)!!
        entrega.guardarPeticion(lote.id, lote.leaseToken, "<Peticion/>")
        entrega.guardarRespuesta(
            lote.id, lote.leaseToken,
            respuesta(EstadoGlobalAeat.CORRECTO, espera, lote.registros.map { it.id to EstadoRegistroAeat.CORRECTO }), recibida,
        )
    }

    @Test
    fun `un lote reprogramado no se recupera antes de su hora y luego vuelve con el mismo XML`() = runBlocking<Unit> {
        val entrega = RoomFiscalDeliveryRepository(db)
        val ids = emitir(1)
        val lote = entrega.reservarLote(ahora, 1000)!!
        entrega.guardarPeticion(lote.id, lote.leaseToken, "<Peticion/>")
        entrega.reprogramar(lote.id, lote.leaseToken, ids, ahora + 300_000, ErrorEnvioFiscal.SoapServer())

        assertNull(entrega.reservarLote(ahora + 299_999, 1000))
        assertEquals(ahora + 300_000, entrega.proximoEnvioTs())
        assertEquals("SOAP_SERVER", entrega.observarEstado().first().ultimoError)
        val otraVez = entrega.reservarLote(ahora + 300_000, 1000)!!
        assertEquals(lote.id, otraVez.id)
        assertEquals("<Peticion/>", otraVez.requestXml)
    }

    @Test
    fun `un registro posterior no adelanta al lote que espera su reintento`() = runBlocking<Unit> {
        val entrega = RoomFiscalDeliveryRepository(db)
        val ids = emitir(1)
        val lote = entrega.reservarLote(ahora, 1000)!!
        entrega.reprogramar(lote.id, lote.leaseToken, ids, ahora + 300_000, ErrorEnvioFiscal.SoapServer())
        emitir(1, desde = 2)

        assertNull(entrega.reservarLote(ahora + 1_000, 1000))
    }

    @Test
    fun `con un lote en vuelo no se reserva otro`() = runBlocking<Unit> {
        val entrega = RoomFiscalDeliveryRepository(db)
        emitir(1)
        entrega.reservarLote(ahora, 1000)!!
        emitir(1, desde = 2)

        assertNull(entrega.reservarLote(ahora + 1_000, 1000))
    }

    @Test
    fun `la espera que indica la AEAT retrasa el lote siguiente`() = runBlocking<Unit> {
        val entrega = RoomFiscalDeliveryRepository(db)
        emitir(1)
        enviarBien(entrega, espera = 120)
        emitir(1, desde = 2)

        val trasReinicio = RoomFiscalDeliveryRepository(db)
        assertNull(trasReinicio.reservarLote(ahora + 119_999, 1000))
        assertEquals(ahora + 120_000, trasReinicio.proximoEnvioTs())
        assertEquals(1, trasReinicio.reservarLote(ahora + 120_000, 1000)!!.registros.size)
    }

    @Test
    fun `si la respuesta no trae espera se aplican 60 segundos`() = runBlocking<Unit> {
        val entrega = RoomFiscalDeliveryRepository(db)
        emitir(1)
        enviarBien(entrega, espera = null)
        emitir(1, desde = 2)

        assertNull(entrega.reservarLote(ahora + 59_999, 1000))
        assertEquals(1, entrega.reservarLote(ahora + 60_000, 1000)!!.registros.size)
    }

    @Test
    fun `con un lote lleno se envía sin agotar la espera`() = runBlocking<Unit> {
        val entrega = RoomFiscalDeliveryRepository(db).also { it.registrosPorLote = 2 }
        emitir(1)
        enviarBien(entrega, espera = 120)
        emitir(1, desde = 2)
        assertNull(entrega.reservarLote(ahora + 1_000, 2))
        emitir(1, desde = 3)

        assertEquals(2, entrega.reservarLote(ahora + 1_000, 2)!!.registros.size)
    }

    @Test
    fun `una linea incorrecta en un lote parcialmente correcto pide atencion`() = runBlocking<Unit> {
        val entrega = RoomFiscalDeliveryRepository(db)
        val (buena, mala) = emitir(2)
        val lote = entrega.reservarLote(ahora, 1000)!!
        entrega.guardarPeticion(lote.id, lote.leaseToken, "<Peticion/>")
        entrega.guardarRespuesta(
            lote.id, lote.leaseToken,
            respuesta(
                EstadoGlobalAeat.PARCIALMENTE_CORRECTO, 60,
                listOf(buena to EstadoRegistroAeat.CORRECTO, mala to EstadoRegistroAeat.INCORRECTO),
            ),
            ahora,
        )

        assertEquals("sent", estadoEnCola(buena))
        assertEquals("attention", estadoEnCola(mala))
        assertEquals("ya no están por enviar", 0, entrega.observarEstado().first().pendientes)
        assertEquals(listOf(FacturaConAviso("T-000002", aceptada = false, codigos = emptyList())), entrega.observarAvisos().first())
    }

    @Test
    fun `una linea aceptada con errores pide atencion y no se reenvia`() = runBlocking<Unit> {
        val entrega = RoomFiscalDeliveryRepository(db)
        val id = emitir(1).single()
        val lote = entrega.reservarLote(ahora, 1000)!!
        entrega.guardarPeticion(lote.id, lote.leaseToken, "<Peticion/>")
        entrega.guardarRespuesta(
            lote.id, lote.leaseToken,
            respuesta(EstadoGlobalAeat.PARCIALMENTE_CORRECTO, 60, listOf(id to EstadoRegistroAeat.ACEPTADO_CON_ERRORES)), ahora,
        )

        assertEquals("attention", estadoEnCola(id))
        assertNull(entrega.reservarLote(ahora + 3_600_000, 1000))
    }

    private fun estadoEnCola(recordId: String): String =
        db.openHelper.readableDatabase.query("SELECT state FROM fiscal_outbox WHERE record_id = ?", arrayOf(recordId)).use {
            check(it.moveToFirst())
            it.getString(0)
        }
}