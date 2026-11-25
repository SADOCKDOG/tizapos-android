package es.laterraza.tpv.data.repo

import android.app.Application
import android.database.sqlite.SQLiteFullException
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.ResumenCadena
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.cargarFixture
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.fiscal.MotivoRotura
import es.laterraza.tpv.domain.fiscal.RegistroAlta
import es.laterraza.tpv.domain.fiscal.ResultadoCadena
import es.laterraza.tpv.domain.fiscal.comprobarCadena
import es.laterraza.tpv.domain.fiscal.huella
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CadenaFiscalRoomTest {

    private lateinit var db: PosDatabase
    private lateinit var reloj: FakeReloj
    private lateinit var ventas: RoomSaleRepository
    private lateinit var cadena: RoomCadenaFiscal
    private lateinit var tx: RoomTransaccion

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        cargarFixture(db)
        RoomEmisorRepository(db).insertar(Ejemplos.EMISOR)
        reloj = FakeReloj(Ejemplos.T0)
        ventas = RoomSaleRepository(db, reloj)
        cadena = RoomCadenaFiscal(db)
        tx = RoomTransaccion(db)
    }

    @After
    fun cerrar() = db.close()

    private fun venta(numero: Long, ts: Long = Ejemplos.T0 + numero * 60_000, emisorId: String? = Ejemplos.EMISOR.id): Venta {
        val cuenta = Ejemplos.mesaI1()
            .anadirLinea(Ejemplos.linea(Ejemplos.CANA, cantidad = 2))
            .anadirLinea(Ejemplos.linea(Ejemplos.ENSALADA))
        var n = 0
        val pago = Pago.efectivo(cuenta.total(), Cents.of(20))
        return Venta.deCuenta(cuenta, "venta-$numero", "T", numero, ts, Ejemplos.ACTOR, pago) { "v$numero-l${n++}" }
            .copy(emisorId = emisorId)
    }

    /** Cobra como un caso de uso: dentro de una transacción de fuera. */
    private suspend fun cobrar(v: Venta) = tx.ejecutar { ventas.registrar(v) }

    @Test
    fun `cada venta deja su registro de ensayo encadenado al anterior`() = runBlocking<Unit> {
        val v = (1L..3L).map { venta(it) }
        v.forEach { reloj.ts = it.ts + 1_000; cobrar(it) }

        val filas = db.fiscalRecords().allInChain()
        assertEquals(listOf("venta-1", "venta-2", "venta-3"), filas.map { it.invoiceId })
        assertEquals("", filas[0].prevHuella)
        assertEquals(filas[0].ownHuella, filas[1].prevHuella)
        assertEquals(filas[1].ownHuella, filas[2].prevHuella)
        filas.forEach {
            assertEquals("rehearsal", it.aeatStatus)
            assertEquals("", it.qrPayload)
            assertEquals("", it.signature)
            assertNull(it.sentAt)
            assertTrue(it.ownHuella.matches(Regex("[0-9A-F]{64}")))
        }
        assertEquals(ResultadoCadena.Bien(3, 0), comprobarCadena(cadena.registros(), cadena.ventasSinRegistro()))
    }

    @Test
    fun `el payload guarda los ocho valores con los que se recalcula la huella`() = runBlocking<Unit> {
        val v = venta(10)
        reloj.ts = v.ts + 2_000
        cobrar(v)

        val fila = db.fiscalRecords().allInChain().single()
        val json = Json.parseToJsonElement(fila.payloadJson).jsonObject
        fun campo(k: String) = json.getValue(k).jsonPrimitive.content
        assertEquals(8, json.size)
        val registro = RegistroAlta(
            idEmisor = campo("IDEmisorFactura"),
            numSerie = campo("NumSerieFactura"),
            fechaExpedicion = campo("FechaExpedicionFactura"),
            tipoFactura = campo("TipoFactura"),
            cuotaTotal = campo("CuotaTotal"),
            importeTotal = campo("ImporteTotal"),
            huellaAnterior = campo("Huella"),
            fechaHoraGeneracion = campo("FechaHoraHusoGenRegistro"),
        )
        assertEquals(Ejemplos.EMISOR.nif, registro.idEmisor)
        assertEquals("T-000010", registro.numSerie)
        assertEquals("F2", registro.tipoFactura)
        assertEquals("11.00", registro.importeTotal)
        assertEquals("", registro.huellaAnterior)
        assertEquals(fila.ownHuella, registro.huella())
        assertEquals(registro, cadena.registros().single().registro)
    }

    @Test
    fun `un fallo al escribir el registro no deshace la venta de la transacción de fuera`() = runBlocking<Unit> {
        cobrar(venta(1))
        // Fallo de SQL inyectado justo en la escritura del registro de la segunda venta.
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fallo_fiscal BEFORE INSERT ON fiscal_records WHEN NEW.invoice_id = 'venta-2' " +
                "BEGIN SELECT RAISE(ABORT, 'fallo inyectado'); END",
        )

        cobrar(venta(2))
        cobrar(venta(3))

        assertNotNull(db.sales().findById("venta-2"))
        assertEquals(3, db.sales().countSales())
        assertEquals(3, db.outbox().countByType("sale"))
        assertEquals(listOf("venta-1", "venta-3"), db.fiscalRecords().allInChain().map { it.invoiceId })
        assertEquals(1, cadena.ventasSinRegistro())
        assertEquals(ResultadoCadena.Bien(2, 1), comprobarCadena(cadena.registros(), cadena.ventasSinRegistro()))
    }

    @Test
    fun `un fallo al calcular el registro deja la venta guardada sin registro`() = runBlocking<Unit> {
        cobrar(venta(1))
        val relojRoto = object : Clock {
            override fun ahora(): Long = error("reloj roto")
            override fun inicioDelDia(ts: Long): Long = ts
        }
        val conRelojRoto = RoomSaleRepository(db, relojRoto)

        tx.ejecutar { conRelojRoto.registrar(venta(2)) }

        assertNotNull(db.sales().findById("venta-2"))
        assertEquals(2, db.outbox().countByType("sale"))
        assertEquals(listOf("venta-1"), db.fiscalRecords().allInChain().map { it.invoiceId })
        assertEquals(1, cadena.ventasSinRegistro())
    }

    /** Lo que haría el caso de uso después de registrar la venta (p. ej. descontar stock). */
    private fun escrituraSiguiente() =
        db.openHelper.writableDatabase.execSQL("INSERT INTO settings (`key`, `value`) VALUES ('despues-de-la-venta', '1')")

    private fun ajusteDespues(): Int =
        db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM settings WHERE `key` = 'despues-de-la-venta'").use { it.moveToFirst(); it.getInt(0) }

    @Test
    fun `un error grave de la base al escribir el registro se relanza y no deja el cobro a medias`() = runBlocking<Unit> {
        cobrar(venta(1))
        ventas.escrituraFiscalDePrueba = { throw SQLiteFullException("disco lleno (inyectado)") }

        val r = runCatching { tx.ejecutar { ventas.registrar(venta(2)); escrituraSiguiente() } }

        assertTrue(r.exceptionOrNull() is SQLiteFullException)
        assertNull(db.sales().findById("venta-2"))
        assertEquals(1, db.outbox().countByType("sale"))
        assertEquals(1, db.fiscalRecords().count())
        assertEquals(0, ajusteDespues())
    }

    @Test
    fun `si SQLite deshace la transacción entera al escribir el registro el error se relanza`() = runBlocking<Unit> {
        cobrar(venta(1))
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER deshace_todo BEFORE INSERT ON fiscal_records WHEN NEW.invoice_id = 'venta-2' " +
                "BEGIN SELECT RAISE(ROLLBACK, 'deshace la transacción (inyectado)'); END",
        )

        val r = runCatching { tx.ejecutar { ventas.registrar(venta(2)); escrituraSiguiente() } }

        assertTrue(r.isFailure)
        assertNull(db.sales().findById("venta-2"))
        assertEquals(1, db.outbox().countByType("sale"))
        assertEquals(0, ajusteDespues())
    }

    @Test
    fun `un registro repetido para la venta no la deshace`() = runBlocking<Unit> {
        cobrar(venta(1))
        val previo = db.fiscalRecords().allInChain().single()
        db.fiscalRecords().insert(previo.copy(id = "intruso", invoiceId = "venta-2"))

        cobrar(venta(2))

        assertNotNull(db.sales().findById("venta-2"))
        assertEquals(2, db.outbox().countByType("sale"))
        assertEquals(2, db.fiscalRecords().count())
    }

    @Test
    fun `las ventas anteriores al primer registro no cuentan como sin registro`() = runBlocking<Unit> {
        val antigua = venta(1)
        db.sales().insertSale(antigua.aEntidad())
        db.sales().insertLines(antigua.lineas.map { it.aEntidad(antigua.id) })
        db.sales().insertPayments(listOf(antigua.pagoAEntidad()))

        cobrar(venta(2))

        assertEquals(0, cadena.ventasSinRegistro())
        assertEquals(ResultadoCadena.Bien(1, 0), comprobarCadena(cadena.registros(), cadena.ventasSinRegistro()))
    }

    @Test
    fun `sin emisor el registro va con el NIF vacío y la comprobación lo señala`() = runBlocking<Unit> {
        cobrar(venta(1, emisorId = null))

        val r = cadena.registros().single()
        assertEquals("", r.registro.idEmisor)
        assertEquals(
            ResultadoCadena.Rota("T-000001", MotivoRotura.SIN_NIF, 0),
            comprobarCadena(cadena.registros(), cadena.ventasSinRegistro()),
        )
    }

    @Test
    fun `si la huella del anterior no cuadra se encadena a la guardada y la comprobación lo detecta`() = runBlocking<Unit> {
        cobrar(venta(1))
        db.openHelper.writableDatabase.execSQL("UPDATE fiscal_records SET huella = '${"0".repeat(64)}' WHERE invoice_id = 'venta-1'")

        cobrar(venta(2))

        val filas = db.fiscalRecords().allInChain()
        assertEquals("0".repeat(64), filas[1].prevHuella)
        assertEquals(
            ResultadoCadena.Rota("T-000001", MotivoRotura.HUELLA_NO_CUADRA, 0),
            comprobarCadena(cadena.registros(), cadena.ventasSinRegistro()),
        )
    }

    @Test
    fun `el resumen da el número, el primer y el último ticket y la hora del último`() = runBlocking<Unit> {
        assertEquals(ResumenCadena(0, null, null, null), cadena.resumen())

        val v = (1L..3L).map { venta(it) }
        v.forEach { cobrar(it) }

        assertEquals(ResumenCadena(3, "T-000001", "T-000003", v[2].ts), cadena.resumen())
    }
}
