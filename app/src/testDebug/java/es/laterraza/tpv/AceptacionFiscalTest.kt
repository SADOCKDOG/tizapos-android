package es.laterraza.tpv

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.FakeAlmacenPin
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.caja.AbrirTurno
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.cuenta.CobrarConTarjetaManual
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.fiscal.AeatPort
import es.laterraza.tpv.application.fiscal.FacturaConAviso
import es.laterraza.tpv.application.fiscal.FacturaEnAeat
import es.laterraza.tpv.application.fiscal.LoteFiscal
import es.laterraza.tpv.application.fiscal.ModoFiscal
import es.laterraza.tpv.application.fiscal.ProcesadorFiscal
import es.laterraza.tpv.application.fiscal.RespuestaConsulta
import es.laterraza.tpv.application.fiscal.RespuestaRemision
import es.laterraza.tpv.application.fiscal.ResultadoEnvio
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.data.cargarFixture
import es.laterraza.tpv.data.copias.escribirImportacion
import es.laterraza.tpv.data.copias.numeracionDe
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.fiscal.AeatXmlValidator
import es.laterraza.tpv.data.fiscal.PerfilFiscal
import es.laterraza.tpv.data.fiscal.VentasFiscales
import es.laterraza.tpv.data.fiscal.aeat.AeatResponseParser
import es.laterraza.tpv.data.fiscal.aeat.AeatXmlBuilder
import es.laterraza.tpv.data.fiscal.aeat.RespuestasAeat
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCadenaFiscal
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomFiscalDeliveryRepository
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.data.repo.RoomNumerosOperacionRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomPrintJobRepository
import es.laterraza.tpv.data.repo.RoomPrinterRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.repo.RoomTurnosRepository
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.copias.Numeracion
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.ResultadoCadena
import es.laterraza.tpv.domain.fiscal.comprobarCadena
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

/**
 * La factura de punta a punta con datos inventados: se cobra, queda con su QR y en la cola, la AEAT (de mentira) no
 * contesta, la app se reinicia, se reenvía lo mismo y se guarda lo que responde. La base está en un fichero para poder
 * cerrarla y volver a abrirla.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AceptacionFiscalTest {

    private val contexto = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: PosDatabase
    private var modo = ModoFiscal.ENSAYO

    private val reloj = FakeReloj(Ejemplos.T0)
    private val ids = FakeIds("t")
    private val actor = Ejemplos.ACTOR
    private val quien = QuienOpera { actor }
    private val zona = RelojDelSistema.ZONA_BAR

    private val tx get() = RoomTransaccion(db)
    private val cuentas get() = RoomOrderRepository(db, reloj)
    private val emisores get() = RoomEmisorRepository(db)
    private val turnos get() = RoomTurnosRepository(db)
    private val ajustes get() = RoomAjustesRepository(db)
    private val auditoria get() = RoomAuditLog(db)
    private val trabajos get() = RoomPrintJobRepository(db)
    private val entrega get() = RoomFiscalDeliveryRepository(db)
    private val descontar get() = DescontarVenta(RoomStockRepository(db), RoomEscandallosRepository(db), ids)
    private val exigir get() = ExigirTurno(turnos, ajustes, reloj, zona)
    private val sinTarjeta get() = ExigirSinCobroTarjeta(RoomIntentosCobroRepository(db))
    private val permiso
        get() = ExigirPermiso(
            AutorizarEncargado(FakeAlmacenPin().apply { pin = "1234" }, SesionEncargado(reloj, actor), auditoria, reloj, ids), ajustes,
        )
    private val ventas
        get() = VentasFiscales(
            RoomSaleRepository(db, reloj), db, emisores, { modo }, PerfilFiscal.SINTETICO, reloj,
        ) { validador.validar(it).valido }

    /** La AEAT de mentira: cada envío contesta con lo siguiente de la lista. */
    private class Aeat : AeatPort {
        val enviados = mutableListOf<LoteFiscal>()
        val respuestas = ArrayDeque<(LoteFiscal) -> ResultadoEnvio<RespuestaRemision>>()
        override suspend fun registrar(lote: LoteFiscal): ResultadoEnvio<RespuestaRemision> {
            enviados += lote
            return respuestas.removeFirst()(lote)
        }

        override suspend fun consultar(obligado: DatosObligadoAeat, factura: FacturaEnAeat): ResultadoEnvio<RespuestaConsulta> =
            error("Aquí no hay duplicados")
    }

    private val aeat = Aeat()

    /** Cada llamada es un procesador nuevo, como tras reiniciar la app. */
    private suspend fun enviar() =
        ProcesadorFiscal(entrega, aeat, AeatXmlBuilder::construirPeticionRemision, { modo }, reloj).procesarPendientes()

    private fun arrancar() {
        db = Room.databaseBuilder(contexto, PosDatabase::class.java, NOMBRE).build()
    }

    private fun reiniciar() {
        db.close()
        arrancar()
    }

    @Before
    fun abrir() = runBlocking<Unit> {
        contexto.deleteDatabase(NOMBRE)
        arrancar()
        cargarFixture(db)
        DatosDeReferencia.cargar(db)
        emisores.insertar(Ejemplos.EMISOR.copy(nif = PerfilFiscal.SINTETICO.nif, titular = "TITULAR SINTÉTICO"))
        AbrirTurno(tx, turnos, ajustes, auditoria, reloj, zona, ids, quien)(Cents.of(100), null)
    }

    @After
    fun cerrar() {
        db.close()
        contexto.deleteDatabase(NOMBRE)
    }

    private suspend fun cuenta(n: Int): Cuenta {
        val linea = Ejemplos.linea(Ejemplos.CANA, cantidad = 2).copy(id = "linea-$n", estado = EstadoLinea.SERVIDA)
        cuentas.insertar(Cuenta.deBarra("cuenta-$n", Ejemplos.BARRA.id, "Barra $n", reloj.ts, actor).copy(lineas = listOf(linea)))
        return cuentas.cuenta("cuenta-$n")!!
    }

    private suspend fun enEfectivo(n: Int): String = cuenta(n).let {
        CobrarEnEfectivo(
            tx, cuentas, ventas, emisores, trabajos, RoomPrinterRepository(db), ajustes, exigir, reloj, ids, quien, permiso,
            auditoria, descontar, sinTarjeta,
        )(it.id, it.version, Cents.of(5))
    }.venta.id

    private suspend fun conTarjeta(n: Int, tipo: TipoDocumentoFactura): String = cuenta(n).let {
        CobrarConTarjetaManual(
            tx, cuentas, ventas, emisores, trabajos, exigir, reloj, ids, quien, permiso, auditoria, descontar,
            RoomNumerosOperacionRepository(db), sinTarjeta,
        )(it.id, it.version, null, datosFactura = DatosFactura(tipo, CLIENTE))
    }.id

    private suspend fun registro(ventaId: String) = db.fiscalRecords().findByInvoiceId(ventaId)!!

    private fun respuesta(lote: LoteFiscal, estado: String, vararg lineas: String, csv: String) = AeatResponseParser.registro(
        RespuestasAeat.sobre(RespuestasAeat.registro(estado, *lineas, csv = csv))
            .replace(RespuestasAeat.NIF, PerfilFiscal.SINTETICO.nif)
            .replace(RespuestasAeat.FECHA, lote.registros.first().factura.fechaExpedicion),
        lote,
    )

    @Test
    fun `del cobro al justificante de la AEAT, con un corte y un reinicio por medio`() = runBlocking<Unit> {
        // Lo que la caja ya tenía de ensayo.
        val ensayo = enEfectivo(1)
        val huellaEnsayo = registro(ensayo).ownHuella
        modo = ModoFiscal.PRUEBAS

        val ordinaria = enEfectivo(2)
        val cualificada = conTarjeta(3, TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3)
        val completa = conTarjeta(4, TipoDocumentoFactura.COMPLETA_ART_6)
        val facturas = listOf(ordinaria, cualificada, completa)

        // Factura, registro, QR y cola existen antes de llamar a nadie.
        assertEquals(listOf("T-000002", "T-000003", "F-000001"), facturas.map { ventas.venta(it)!!.ticket })
        assertEquals(
            listOf("F2", "F1", "F1"),
            facturas.map { Regex("TipoFactura>(F\\d)<").find(registro(it).xmlPayload)!!.groupValues[1] },
        )
        assertEquals(3, entrega.observarEstado().first().pendientes)
        assertTrue(aeat.enviados.isEmpty())
        val qr = facturas.map { ventas.venta(it)!!.qrPayload!! }

        // La AEAT no contesta.
        aeat.respuestas += { ResultadoEnvio.Fallo(ErrorEnvioFiscal.Timeout) }
        assertEquals(0, enviar())
        assertEquals("TIMEOUT", entrega.observarEstado().first().ultimoError)

        reiniciar()
        assertEquals(3, entrega.observarEstado().first().pendientes)
        assertEquals("antes de su hora no se reenvía", 0, enviar())
        assertEquals(1, aeat.enviados.size)

        // A su hora sale el mismo mensaje y esta vez contesta.
        reloj.ts += ProcesadorFiscal.ESPERA_MINIMA_MS
        aeat.respuestas += { lote ->
            respuesta(
                lote, "ParcialmenteCorrecto",
                RespuestasAeat.linea("T-000002", "Correcto"),
                RespuestasAeat.linea("T-000003", "Correcto"),
                RespuestasAeat.linea("F-000001", "AceptadoConErrores", RespuestasAeat.error(2000, "Aviso sintético")),
                csv = "A-CSV1",
            )
        }
        assertEquals(3, enviar())
        val (primero, segundo) = aeat.enviados.map { it.requestXml!! }
        assertEquals(primero, segundo)
        assertTrue("la petición cumple el XSD", validador.validar(segundo).valido)
        assertFalse("el ensayo no se envía", segundo.contains("T-000001"))

        // Queda guardado y sigue igual tras otro reinicio.
        reiniciar()
        val estado = entrega.observarEstado().first()
        assertEquals(0, estado.pendientes)
        assertEquals("A-CSV1", estado.ultimoCsv)
        assertNull(estado.ultimoError)
        assertNull(estado.detenidaPor)
        assertEquals(listOf(FacturaConAviso("F-000001", aceptada = true, listOf("2000"))), entrega.observarAvisos().first())
        assertEquals("la reimpresión lleva el mismo QR", qr, facturas.map { ventas.venta(it)!!.qrPayload })
        assertEquals(huellaEnsayo, registro(ensayo).ownHuella)
        assertEquals("rehearsal", registro(ensayo).aeatStatus)
        assertEquals(0, enviar())
    }

    @Test
    fun `al seguir con una copia importada no se pierde nada de la cola ni se rompe la cadena`() = runBlocking<Unit> {
        enEfectivo(1)
        modo = ModoFiscal.PRUEBAS
        enEfectivo(2)
        conTarjeta(3, TipoDocumentoFactura.COMPLETA_ART_6)
        aeat.respuestas += { ResultadoEnvio.Fallo(ErrorEnvioFiscal.Timeout) }
        enviar()

        // La copia se abre en otra caja, que sigue desde números más altos.
        reiniciar()
        assertEquals(Numeracion(2, 0, 0, ultimoF = 1), numeracionDe(db.openHelper.writableDatabase))
        escribirImportacion(db, Numeracion(ultimoTicket = 20, ultimoZ = 0, ultimoJustificante = 0, ultimoF = 9), emptyList(), reloj.ts)
        assertEquals(2, entrega.observarEstado().first().pendientes)
        assertEquals("T-000021", ventas.venta(enEfectivo(4))!!.ticket)
        assertEquals("F-000010", ventas.venta(conTarjeta(5, TipoDocumentoFactura.COMPLETA_ART_6))!!.ticket)
        // La de ensayo va aparte: la cadena de facturas tiene las cuatro.
        assertEquals(ResultadoCadena.Bien(4, 0), comprobarCadena(RoomCadenaFiscal(db).registros(), 0))

        // Primero lo que quedó a medias, con su mismo mensaje; después lo nuevo.
        val todas = { lote: LoteFiscal ->
            respuesta(
                lote, "Correcto", *lote.registros.map { RespuestasAeat.linea(it.factura.numSerie, "Correcto") }.toTypedArray(), csv = "A-CSV",
            )
        }
        repeat(2) { aeat.respuestas += todas }
        reloj.ts += ProcesadorFiscal.ESPERA_MINIMA_MS
        enviar()
        reloj.ts += ProcesadorFiscal.ESPERA_MINIMA_MS
        enviar()
        assertEquals(
            listOf(listOf("T-000002", "F-000001"), listOf("T-000002", "F-000001"), listOf("T-000021", "F-000010")),
            aeat.enviados.map { l -> l.registros.map { it.factura.numSerie } },
        )
        assertEquals(aeat.enviados[0].requestXml, aeat.enviados[1].requestXml)
        assertEquals(0, entrega.observarEstado().first().pendientes)
    }

    private companion object {
        const val NOMBRE = "aceptacion-fiscal"
        val CLIENTE = DestinatarioFiscal("Cliente Sintético", "Calle 1", IdentificacionDestinatario(nif = "B12345678"))

        /** Compilar los esquemas tarda: uno para toda la clase. */
        val validador by lazy { AeatXmlValidator { File("src/main/assets/verifactu/xsd/$it").inputStream() } }
    }
}
