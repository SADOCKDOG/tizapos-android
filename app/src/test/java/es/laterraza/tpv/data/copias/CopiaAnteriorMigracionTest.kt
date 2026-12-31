package es.laterraza.tpv.data.copias

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.copias.CabeceraCopia
import es.laterraza.tpv.domain.copias.Numeracion
import es.laterraza.tpv.domain.copias.comprobarCabecera
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La copia de una versión anterior que se importa. Usa `MigrationTestHelper`, que lee los esquemas exportados, y esos
 * solo van en los assets de debug: por eso el nombre acaba en `MigracionTest` y release no lo ejecuta.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CopiaAnteriorMigracionTest {

    @get:Rule
    val ayudante = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        PosDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun `una copia de la versión 17 se importa y conserva libro, ventas y recetas`() = runBlocking<Unit> {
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

    @Test
    fun `una copia de la versión 18 se importa y conserva la carta`() = runBlocking<Unit> {
        assertNull(comprobarCabecera(CabeceraCopia(1, 18), PosDatabase.MIGRACIONES.last().endVersion))
        val nombre = "copia-18"
        ayudante.createDatabase(nombre, 18).apply {
            execSQL("INSERT INTO prep_stations (id, name, notify_bar_orders, is_kitchen) VALUES ('puesto-cocina', 'Cocina', 1, 1)")
            execSQL("INSERT INTO courses (id, name, sort_order, fire_on_send) VALUES ('pase-principales', 'Principales', 1, 0)")
            execSQL("INSERT INTO families (id, name, sort_order, is_active) VALUES ('fam-carnes', 'Carnes', 1, 1)")
            execSQL(
                "INSERT INTO products (id, family_id, name, vat_rate, station_id, default_course_id, sort_order, is_active) " +
                    "VALUES ('secreto', 'fam-carnes', 'Secreto', 10, 'puesto-cocina', 'pase-principales', 3, 1)",
            )
            execSQL("INSERT INTO sold_out (id, product_id, from_ts, until_ts, marked_by) VALUES ('ag-1', 'secreto', 1000, 2000, 'emp-paco')")
            close()
        }

        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).addMigrations(*PosDatabase.MIGRACIONES).build()
        try {
            val p = room.catalog().productAny("secreto")!!
            assertEquals("Secreto", p.name)
            assertEquals(listOf("", false, false), listOf(p.description, p.offMenu, p.allergensReviewed))
            assertEquals(true, room.catalog().familyAny("fam-carnes")!!.webVisible)
            assertEquals("ag-1", room.gestion().activeSoldOut("secreto", 1_500)?.id)
            escribirImportacion(room, Numeracion(0, 0, 0), emptyList(), ts = 9_000)
        } finally {
            room.close()
            contexto.deleteDatabase(nombre)
        }
    }
}
