package es.laterraza.tpv.data.copias

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.data.baseEnMemoria
import es.laterraza.tpv.data.cargarFixture
import es.laterraza.tpv.data.db.CashShiftEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.SettingEntity
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.domain.copias.Numeracion
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Lo que la importación lee y escribe en la base de la copia, con la base de pruebas (sin SQLCipher). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BaseImportadaTest {

    @get:Rule
    val ayudante = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        PosDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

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
    fun `una copia de la versión 17 se importa en la 18 y conserva libro, ventas y recetas`() = runBlocking<Unit> {
        val nombre = "copia-17"
        ayudante.createDatabase(nombre, 17).apply {
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state, issuer_id) " +
                    "VALUES ('venta','T-000001',2000,'cuenta-1','T',1,1636,164,1800,'completed','emp-paco','d','turno-1',NULL,'pending',NULL)",
            )
            execSQL("INSERT INTO invoice_series (id, description, next_number, is_rectifying) VALUES ('T','Facturas simplificadas',2,0)")
            execSQL("INSERT INTO stock_products (id, name, unit, cost_cents, min_milli, is_active, created_ts) VALUES ('st-cola','Cola','UD',60,NULL,1,1000)")
            execSQL(
                "INSERT INTO stock_movements (id, product_id, ts, business_date, kind, qty_milli, unit_cost_cents, reason, note, by_id, sale_id) VALUES " +
                    "('m-1','st-cola',1100,'2026-12-01','INICIAL',24000,60,NULL,NULL,'emp-encargado',NULL), " +
                    "('m-2','st-cola',2000,'2026-12-01','VENTA',-1000,NULL,NULL,NULL,'emp-paco','venta')",
            )
            execSQL("INSERT INTO recipe_lines (format_id, stock_product_id, qty_milli) VALUES ('fmt-1','st-cola',1000)")
            close()
        }

        // Como `conRoom`: Room con todas las migraciones de la base.
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).addMigrations(*PosDatabase.MIGRACIONES).build()
        try {
            val s = room.openHelper.writableDatabase
            fun texto(consulta: String): List<String> = s.query(consulta).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
            assertFalse(cajaVaciaEn(s))
            assertEquals(Numeracion(1, 0, 0), numeracionDe(s))
            assertEquals(listOf("2", "23000"), listOf(texto("SELECT COUNT(*) FROM stock_movements").single(), texto("SELECT SUM(qty_milli) FROM stock_movements").single()))
            assertEquals(listOf("fmt-1:st-cola:1000:1000"), texto("SELECT format_id || ':' || stock_product_id || ':' || qty_milli || ':' || rendimiento_milli FROM recipe_lines"))
            assertEquals(listOf("MATERIA_PRIMA"), texto("SELECT kind FROM stock_products"))
            assertEquals(listOf("15", "4"), listOf(texto("SELECT COUNT(*) FROM stock_families").single(), texto("SELECT COUNT(*) FROM locations").single()))
            escribirImportacion(room, Numeracion(1, 0, 0), emptyList(), ts = 9_000)
            assertEquals(2L, room.sales().nextNumber("T"))
        } finally {
            room.close()
            contexto.deleteDatabase(nombre)
        }
    }
}
