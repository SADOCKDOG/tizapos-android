package es.laterraza.tpv.data.copias

import android.app.Application
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.cargarFixture
import es.laterraza.tpv.data.db.CashShiftEntity
import es.laterraza.tpv.data.db.InvoiceSeriesEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.SettingEntity
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.domain.copias.Numeracion
import es.laterraza.tpv.domain.copias.CampoNumeracion
import es.laterraza.tpv.domain.copias.camposMenores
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

/** Lo que la importación lee y escribe en la base de la copia, con la base de pruebas (sin SQLCipher). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BaseImportadaTest {

    private lateinit var db: PosDatabase
    private val sql get() = db.openHelper.writableDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
        runBlocking { cargarFixture(db) }
    }

    @After
    fun cerrar() = db.close()

    private suspend fun turno(id: String, z: Int?) = db.cashShifts().insert(
        CashShiftEntity(
            id = id, openedTs = 1_000, closedTs = z?.let { 2_000 }, initialCents = 0,
            countedCents = z?.let { 0 }, discrepancyCents = z?.let { 0 }, notes = null, zNumber = z,
        ),
    )

    private fun evento(id: String, ts: Long) =
        EventoAuditoria(id, ts, "emp-encargado", "core", "PRUEBA", "COPIA", "copia", null, mapOf("fichero" to "x.ltcopia"))

    @Test
    fun `una caja recién puesta o con un turno abierto está vacía y con un Z cerrado no`() = runBlocking<Unit> {
        assertTrue(cajaVaciaEn(sql))
        turno("t1", z = null)
        assertTrue(cajaVaciaEn(sql))
        turno("t2", z = 1)
        assertFalse(cajaVaciaEn(sql))
    }

    @Test
    fun `sin ventas, Z ni justificantes la numeración es toda cero y sin registro no hay fecha`() = runBlocking<Unit> {
        assertEquals(Numeracion(0, 0, 0), numeracionDe(sql))
        assertNull(datosHastaDe(sql))
    }

    @Test
    fun `la numeración sale de la serie, los turnos, el libro y los ajustes`() = runBlocking<Unit> {
        sql.execSQL("UPDATE invoice_series SET next_number = 101 WHERE id = 'T'")
        turno("t1", z = 3)
        db.gestion().upsertSetting(SettingEntity(Ajuste.ULTIMO_Z, "14"))
        db.gestion().upsertSetting(SettingEntity(Ajuste.ULTIMO_JUSTIFICANTE, "5"))
        RoomAuditLog(db).registrar(evento("e1", 7_000))
        RoomAuditLog(db).registrar(evento("e2", 9_000))

        assertEquals(Numeracion(100, 14, 5), numeracionDe(sql))
        assertEquals(9_000L, datosHastaDe(sql))
    }

    @Test
    fun `preparar fija la numeración, revoca las comanderas y apunta los eventos`() = runBlocking<Unit> {
        sql.execSQL(
            "INSERT INTO devices (id, name, default_employee_id, token_hash, created_ts, revoked_ts) VALUES " +
                "('d1', 'Terraza', 'emp-encargado', 'h1', 1, NULL), ('d2', 'Vieja', 'emp-encargado', 'h2', 1, 50)",
        )
        val eventos = listOf(evento("e1", 9_000), evento("e2", 9_000))

        escribirImportacion(db, Numeracion(180, 14, 3), eventos, ts = 9_000)

        assertEquals(181L, db.sales().nextNumber("T"))
        assertEquals("14", db.gestion().setting(Ajuste.ULTIMO_Z))
        assertEquals("3", db.gestion().setting(Ajuste.ULTIMO_JUSTIFICANTE))
        val revocadas = sql.query("SELECT id, revoked_ts FROM devices ORDER BY id").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0) to c.getLong(1)) }
        }
        assertEquals(listOf("d1" to 9_000L, "d2" to 50L), revocadas)
        assertEquals(eventos, RoomAuditLog(db).eventosDe("COPIA", "copia").sortedBy { it.id })
        assertEquals(Numeracion(180, 14, 3), numeracionDe(sql))
    }

    @Test
    fun `preparar crea la serie si la copia no la tenía`() = runBlocking<Unit> {
        sql.execSQL("DELETE FROM invoice_series")

        escribirImportacion(db, Numeracion(0, 0, 0), emptyList(), ts = 9_000)

        assertEquals(1L, db.sales().nextNumber("T"))
    }

    @Test
    fun `la numeración e importación manual conservan por separado las series T y F`() = runBlocking<Unit> {
        db.sales().insertSeries(InvoiceSeriesEntity("F", "Facturas completas", 8, isRectifying = false))
        sql.execSQL("UPDATE invoice_series SET next_number = 13 WHERE id = 'T'")

        assertEquals(Numeracion(ultimoTicket = 12, ultimoZ = 0, ultimoJustificante = 0, ultimoF = 7), numeracionDe(sql))
        assertEquals(
            setOf(CampoNumeracion.TICKET, CampoNumeracion.FACTURA_COMPLETA),
            camposMenores(
                Numeracion(ultimoTicket = 15, ultimoZ = 0, ultimoJustificante = 0, ultimoF = 9),
                Numeracion(ultimoTicket = 12, ultimoZ = 0, ultimoJustificante = 0, ultimoF = 7),
            ),
        )

        escribirImportacion(
            db,
            Numeracion(ultimoTicket = 20, ultimoZ = 0, ultimoJustificante = 0, ultimoF = 10),
            emptyList(),
            ts = 9_000,
        )

        assertEquals(21L, db.sales().nextNumber("T"))
        assertEquals(11L, db.sales().nextNumber("F"))
    }
}
