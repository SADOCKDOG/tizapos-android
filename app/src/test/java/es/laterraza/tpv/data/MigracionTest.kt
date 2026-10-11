package es.laterraza.tpv.data

import android.app.Application
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import es.laterraza.tpv.data.db.MIGRACION_1_2
import es.laterraza.tpv.data.db.PosDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** La migración 1 → 2 con datos dentro, sin destructive fallback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MigracionTest {

    @get:Rule
    val ayudante = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        PosDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    private val nombre = "migracion-test"

    @Test
    fun `de la 1 a la 2 conserva la carta y añade franjas, ajuste y cocina`() {
        ayudante.createDatabase(nombre, 1).apply {
            execSQL("INSERT INTO prep_stations (id, name, notify_bar_orders) VALUES ('puesto-cocina', 'Cocina', 1), ('puesto-barra', 'Barra', 0)")
            execSQL("INSERT INTO families (id, name, sort_order, is_active) VALUES ('fam-carnes', 'Carnes', 1, 1)")
            execSQL("INSERT INTO courses (id, name, sort_order, fire_on_send) VALUES ('pase-principales', 'Principales', 1, 0)")
            execSQL(
                "INSERT INTO products (id, family_id, name, vat_rate, station_id, default_course_id, sort_order, is_active) " +
                    "VALUES ('secreto', 'fam-carnes', 'Secreto', 10, 'puesto-cocina', 'pase-principales', 1, 1)",
            )
            execSQL("INSERT INTO product_allergens (product_id, allergen) VALUES ('secreto', 'GLUTEN')")
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 2, true, MIGRACION_1_2)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        assertEquals(listOf("puesto-barra:0", "puesto-cocina:1"), texto("SELECT id || ':' || is_kitchen FROM prep_stations ORDER BY id"))
        assertEquals(listOf("secreto:GLUTEN:1"), texto("SELECT product_id || ':' || allergen || ':' || is_active FROM product_allergens"))
        assertEquals(listOf("Secreto"), texto("SELECT name FROM products"))
        assertEquals(
            listOf("franja-comidas:127:780:990:1:0", "franja-cenas:127:1230:0:1:0", "franja-fuera:0:0:0:0:1"),
            texto("SELECT id || ':' || days_mask || ':' || start_min || ':' || end_min || ':' || has_kitchen || ':' || is_default FROM service_slots ORDER BY sort_order"),
        )
        assertEquals(listOf("1"), texto("SELECT value FROM settings WHERE `key` = 'waiters_can_mark_sold_out'"))
        assertEquals(listOf("0", "0"), texto("SELECT (SELECT COUNT(*) FROM slot_unavailable) UNION ALL SELECT (SELECT COUNT(*) FROM sold_out)"))
    }
}
