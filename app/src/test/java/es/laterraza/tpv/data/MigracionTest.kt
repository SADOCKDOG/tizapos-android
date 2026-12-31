package es.laterraza.tpv.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import es.laterraza.tpv.data.db.MIGRACION_1_2
import es.laterraza.tpv.data.db.MIGRACION_2_3
import es.laterraza.tpv.data.db.MIGRACION_3_4
import es.laterraza.tpv.data.db.MIGRACION_4_5
import es.laterraza.tpv.data.db.MIGRACION_5_6
import es.laterraza.tpv.data.db.MIGRACION_6_7
import es.laterraza.tpv.data.db.MIGRACION_7_8
import es.laterraza.tpv.data.db.MIGRACION_10_11
import es.laterraza.tpv.data.db.MIGRACION_11_12
import es.laterraza.tpv.data.db.MIGRACION_12_13
import es.laterraza.tpv.data.db.MIGRACION_13_14
import es.laterraza.tpv.data.db.MIGRACION_14_15
import es.laterraza.tpv.data.db.MIGRACION_15_16
import es.laterraza.tpv.data.db.MIGRACION_16_17
import es.laterraza.tpv.data.db.MIGRACION_17_18
import es.laterraza.tpv.data.db.MIGRACION_18_19
import es.laterraza.tpv.data.db.MIGRACION_8_9
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.migracion9a10
import es.laterraza.tpv.data.repo.RoomCuentasClienteRepository
import es.laterraza.tpv.data.repo.RoomEscandallosRepository
import es.laterraza.tpv.data.repo.RoomEmpleadosRepository
import es.laterraza.tpv.data.repo.RoomIntentosCobroRepository
import es.laterraza.tpv.data.repo.RoomNumerosOperacionRepository
import es.laterraza.tpv.data.repo.RoomRecuentosRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomStockRepository
import es.laterraza.tpv.data.repo.RoomTramosRepository
import es.laterraza.tpv.data.repo.RoomTurnosRepository
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.estadoSaldo
import es.laterraza.tpv.domain.inventario.EstadoRecuento
import es.laterraza.tpv.domain.inventario.LineaRecuento
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.Recuento
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.vigenteEn
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.ReferenciaOperacion
import es.laterraza.tpv.domain.venta.numeroVigente
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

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

    @Test
    fun `de la 2 a la 3 crea los maestros a partir de los nombres reales`() {
        ayudante.createDatabase(nombre, 2).apply {
            execSQL("INSERT INTO prep_stations (id, name, notify_bar_orders, is_kitchen) VALUES ('puesto-cocina', 'Cocina', 1, 1)")
            execSQL("INSERT INTO families (id, name, sort_order, is_active) VALUES ('fam-carnes', 'Carnes', 1, 1)")
            execSQL("INSERT INTO courses (id, name, sort_order, fire_on_send) VALUES ('pase-principales', 'Principales', 1, 0)")
            execSQL(
                "INSERT INTO products (id, family_id, name, vat_rate, station_id, default_course_id, sort_order, is_active) " +
                    "VALUES ('secreto', 'fam-carnes', 'Secreto', 10, 'puesto-cocina', 'pase-principales', 1, 1)",
            )
            execSQL(
                "INSERT INTO product_formats (id, product_id, name, price_cents, cost_cents, sort_order, is_active) VALUES " +
                    "('f1', 'secreto', 'Ración', 1800, NULL, 1, 1), ('f2', 'secreto', 'tapa', 400, NULL, 2, 1), ('f3', 'secreto', 'Caña', 150, NULL, 3, 1)",
            )
            execSQL("INSERT INTO dining_areas (id, name, has_tables, sort_order, is_active) VALUES ('zona-int', 'Interior', 1, 1, 1)")
            execSQL(
                "INSERT INTO orders (id, kind, area_id, status, version, opened_ts, opened_by_employee_id, opened_by_device_id) VALUES " +
                    "('abierta', 'BARRA', 'zona-int', 'ABIERTA', 1, 0, 'e', 'd'), ('cobrada', 'BARRA', 'zona-int', 'COBRADA', 1, 0, 'e', 'd')",
            )
            for (cuenta in listOf("abierta", "cobrada")) {
                execSQL(
                    "INSERT INTO order_lines (id, order_id, product_id, format_id, name_snapshot, format_name_snapshot, qty, " +
                        "unit_price_cents, vat_rate, course_id, station_id, is_invitation, status, created_ts, created_by_employee_id, created_by_device_id) " +
                        "VALUES ('l-$cuenta', '$cuenta', 'secreto', 'f2', 'Secreto', 'tapa', 1, 400, 10, 'pase-principales', 'puesto-cocina', 0, 'PENDIENTE', 0, 'e', 'd')",
                )
            }
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 3, true, MIGRACION_2_3)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }

        assertEquals(listOf("Tapa", "Media Ración", "Plato", "Caña", "Ración"), texto("SELECT name FROM format_names ORDER BY sort_order"))
        assertEquals(listOf("fn-tapa"), texto("SELECT format_name_id FROM product_formats WHERE id = 'f2'"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM product_formats WHERE format_name_id = ''"))
        assertEquals(
            listOf("Caña"),
            texto("SELECT n.name FROM product_formats f JOIN format_names n ON n.id = f.format_name_id WHERE f.id = 'f3'"),
        )
        assertEquals(listOf("fam-carnes|Carnes|fn-tapa"), texto("SELECT family_id || '|' || family_name_snapshot || '|' || format_name_id FROM order_lines WHERE id = 'l-abierta'"))
        assertEquals(listOf("NULL"), texto("SELECT family_id FROM order_lines WHERE id = 'l-cobrada'"))
        db.close()
    }

    @Test
    fun `de la 2 a la 3 junta variantes, recorta, corta los largos y manda los vacíos a Plato`() {
        val largo = "Copa de vino tinto de la casa reserva"
        ayudante.createDatabase(nombre, 2).apply {
            execSQL("INSERT INTO prep_stations (id, name, notify_bar_orders, is_kitchen) VALUES ('puesto-cocina', 'Cocina', 1, 1)")
            execSQL("INSERT INTO families (id, name, sort_order, is_active) VALUES ('fam-carnes', 'Carnes', 1, 1)")
            execSQL("INSERT INTO courses (id, name, sort_order, fire_on_send) VALUES ('pase-principales', 'Principales', 1, 0)")
            execSQL(
                "INSERT INTO products (id, family_id, name, vat_rate, station_id, default_course_id, sort_order, is_active) " +
                    "VALUES ('secreto', 'fam-carnes', 'Secreto', 10, 'puesto-cocina', 'pase-principales', 1, 1)",
            )
            execSQL(
                "INSERT INTO product_formats (id, product_id, name, price_cents, cost_cents, sort_order, is_active) VALUES " +
                    "('f1', 'secreto', 'Racion', 1800, NULL, 1, 1), ('f2', 'secreto', 'Ración', 1800, NULL, 2, 1), " +
                    "('f3', 'secreto', 'Ración', 1800, NULL, 3, 0), ('f4', 'secreto', '  Copa   ', 300, NULL, 4, 1), " +
                    "('f5', 'secreto', '   ', 100, NULL, 5, 1), ('f6', 'secreto', '$largo', 500, NULL, 6, 1), " +
                    "('f7', 'secreto', 'Jamon', 900, NULL, 7, 1), ('f8', 'secreto', 'Jamón', 900, NULL, 8, 1)",
            )
            execSQL("INSERT INTO dining_areas (id, name, has_tables, sort_order, is_active) VALUES ('zona-int', 'Interior', 1, 1, 1)")
            execSQL(
                "INSERT INTO orders (id, kind, area_id, status, version, opened_ts, opened_by_employee_id, opened_by_device_id) VALUES " +
                    "('precuenta', 'BARRA', 'zona-int', 'PRECUENTA', 1, 0, 'e', 'd'), ('cobrada', 'BARRA', 'zona-int', 'COBRADA', 1, 0, 'e', 'd')",
            )
            execSQL(
                "INSERT INTO order_lines (id, order_id, product_id, format_id, name_snapshot, format_name_snapshot, qty, " +
                    "unit_price_cents, vat_rate, course_id, station_id, is_invitation, status, created_ts, created_by_employee_id, created_by_device_id) " +
                    "VALUES ('l-precuenta', 'precuenta', 'secreto', 'f1', 'Secreto', 'Racion', 1, 1800, 10, 'pase-principales', 'puesto-cocina', 0, 'PENDIENTE', 0, 'e', 'd')",
            )
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, " +
                    "employee_id, device_id, shift_id, fiscal_record_id, sync_state) " +
                    "VALUES ('venta', 'T-1', 0, 'cobrada', 'serie', 1, 1636, 164, 1800, 'EMITIDA', 'e', 'd', NULL, NULL, 'PENDIENTE')",
            )
            execSQL(
                "INSERT INTO sale_lines (id, sale_id, product_id, format_id, name_snapshot, format_name_snapshot, qty, unit_price_cents, " +
                    "unit_cost_cents, discount_pct, vat_rate, line_total_cents, is_invitation) " +
                    "VALUES ('sl', 'venta', 'secreto', 'f2', 'Secreto', 'Ración', 1, 1800, NULL, 0, 10, 1800, 0)",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 3, true, MIGRACION_2_3)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        fun maestroDe(formato: String) =
            texto("SELECT n.name FROM product_formats f JOIN format_names n ON n.id = f.format_name_id WHERE f.id = '$formato'").single()

        assertEquals(
            listOf("Tapa", "Media Ración", "Plato", "Copa", "Copa de vino tinto de la casa", "Jamón", "Ración"),
            texto("SELECT name FROM format_names ORDER BY sort_order"),
        )
        // «Racion» y «Ración» (dos veces) acaban en el mismo maestro, que se llama «Ración».
        assertEquals(listOf("Ración", "Ración", "Ración"), listOf("f1", "f2", "f3").map(::maestroDe))
        // En el empate gana la forma con tilde.
        assertEquals(listOf("Jamón", "Jamón"), listOf("f7", "f8").map(::maestroDe))
        assertEquals("Copa", maestroDe("f4"))
        assertEquals(listOf("fn-plato"), texto("SELECT format_name_id FROM product_formats WHERE id = 'f5'"))
        assertEquals("Copa de vino tinto de la casa", maestroDe("f6"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM format_names WHERE trim(name) = '' OR length(name) > 30"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM product_formats WHERE format_name_id = ''"))

        val racion = texto("SELECT format_name_id FROM product_formats WHERE id = 'f1'").single()
        assertEquals(listOf("fam-carnes|Carnes|$racion"), texto("SELECT family_id || '|' || family_name_snapshot || '|' || format_name_id FROM order_lines WHERE id = 'l-precuenta'"))
        assertEquals(listOf("NULL|NULL|NULL"), texto("SELECT ifnull(family_id, 'NULL') || '|' || ifnull(family_name_snapshot, 'NULL') || '|' || ifnull(format_name_id, 'NULL') FROM sale_lines"))
        db.close()
    }

    @Test
    fun `de la 3 a la 4 guarda en cada cuenta de mesa el nombre que tiene hoy su mesa`() {
        ayudante.createDatabase(nombre, 3).apply {
            execSQL("INSERT INTO dining_areas (id, name, has_tables, sort_order, is_active) VALUES ('zona-int', 'Interior', 1, 1, 1), ('zona-barra', 'Barra', 0, 2, 1)")
            execSQL("INSERT INTO tables (id, area_id, name, seats, sort_order, is_active) VALUES ('mesa-i3', 'zona-int', 'I3', 4, 1, 1)")
            execSQL(
                "INSERT INTO orders (id, kind, table_id, area_id, status, version, opened_ts, opened_by_employee_id, opened_by_device_id) VALUES " +
                    "('de-mesa', 'MESA', 'mesa-i3', 'zona-int', 'COBRADA', 1, 0, 'e', 'd'), ('de-barra', 'BARRA', NULL, 'zona-barra', 'ABIERTA', 1, 0, 'e', 'd')",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 4, true, MIGRACION_3_4)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("de-barra:NULL", "de-mesa:I3"), texto("SELECT id || ':' || COALESCE(table_name, 'NULL') FROM orders ORDER BY id"))
        db.close()
    }

    @Test
    fun `de la 4 a la 5 las ventas quedan sin emisor y la tabla de emisores vacía`() {
        ayudante.createDatabase(nombre, 4).apply {
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state) " +
                    "VALUES ('venta','T-1',0,'cobrada','serie',1,1636,164,1800,'EMITIDA','e','d',NULL,NULL,'PENDIENTE')",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 5, true, MIGRACION_4_5)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("venta:NULL"), texto("SELECT id || ':' || COALESCE(issuer_id, 'NULL') FROM sales"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM issuer_versions"))
        db.close()
    }

    @Test
    fun `de la 5 a la 6 los pases que había quedan activos`() {
        ayudante.createDatabase(nombre, 5).apply {
            execSQL("INSERT INTO courses (id, name, sort_order, fire_on_send, hold_warning_minutes) VALUES ('pase','Segundos',1,0,NULL)")
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 6, true, MIGRACION_5_6)

        val activo = db.query("SELECT is_active FROM courses WHERE id = 'pase'").use { c -> c.moveToFirst(); c.getInt(0) }
        assertEquals(1, activo)
        db.close()
    }

    @Test
    fun `de la 6 a la 7 crea impresoras y trabajos vacíos y deja los puestos como estaban`() {
        ayudante.createDatabase(nombre, 6).apply {
            execSQL(
                "INSERT INTO prep_stations (id, name, printer_id, backup_printer_id, notify_bar_orders, is_kitchen) " +
                    "VALUES ('puesto-cocina', 'Cocina', NULL, NULL, 1, 1), ('puesto-barra', 'Barra', NULL, NULL, 0, 0)",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 7, true, MIGRACION_6_7)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(
            listOf("puesto-barra:Barra:NULL:0", "puesto-cocina:Cocina:NULL:1"),
            texto("SELECT id || ':' || name || ':' || COALESCE(printer_id, 'NULL') || ':' || is_kitchen FROM prep_stations ORDER BY id"),
        )
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM printers"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM print_jobs"))
        db.close()
    }

    @Test
    fun `de la 7 a la 8 crea la tabla de dispositivos vacía y deja los empleados`() {
        ayudante.createDatabase(nombre, 7).apply {
            execSQL("INSERT INTO employees (id, name, role, pin_hash, is_active) VALUES ('emp-encargado', 'Encargado', 'ENCARGADO', NULL, 1)")
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 8, true, MIGRACION_7_8)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("emp-encargado:Encargado"), texto("SELECT id || ':' || name FROM employees"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM devices"))
        db.close()
    }

    @Test
    fun `de la 8 a la 9 añade la caja y no toca las ventas`() {
        ayudante.createDatabase(nombre, 8).apply {
            execSQL(
                "INSERT INTO cash_shifts (id, opened_ts, closed_ts, initial_cents, cash_sales_cents, card_sales_cents, qr_sales_cents, " +
                    "cash_in_cents, cash_out_cents, counted_cents, discrepancy_cents, notes) " +
                    "VALUES ('turno-viejo', 1000, NULL, 15000, 0, 0, 0, 0, 0, NULL, NULL, NULL)",
            )
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state, issuer_id) " +
                    "VALUES ('venta','T-1',0,'cobrada','serie',1,1636,164,1800,'EMITIDA','e','d',NULL,NULL,'PENDIENTE',NULL)",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 9, true, MIGRACION_8_9)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("venta:NULL:1800"), texto("SELECT id || ':' || COALESCE(shift_id, 'NULL') || ':' || total_cents FROM sales"))
        assertEquals(
            listOf("turno-viejo:15000:::NULL:NULL:NULL:NULL:NULL:NULL:NULL"),
            texto(
                "SELECT id || ':' || initial_cents || ':' || business_date || ':' || opened_by || ':' || COALESCE(closed_by, 'NULL') || ':' || " +
                    "COALESCE(expected_float_cents, 'NULL') || ':' || COALESCE(float_reason, 'NULL') || ':' || COALESCE(expected_cents, 'NULL') || ':' || " +
                    "COALESCE(discrepancy_reason, 'NULL') || ':' || COALESCE(discrepancy_note, 'NULL') || ':' || COALESCE(z_number, 'NULL') FROM cash_shifts",
            ),
        )
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM cash_movements"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM cash_counts"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM z_reports"))
        assertEquals(listOf("06:00"), texto("SELECT value FROM settings WHERE key = 'business_day_start'"))
        db.close()
    }

    @Test
    fun `de la 8 a la 9 un turno ya cerrado conserva su cierre y las ventas su turno`() {
        ayudante.createDatabase(nombre, 8).apply {
            execSQL(
                "INSERT INTO cash_shifts (id, opened_ts, closed_ts, initial_cents, cash_sales_cents, card_sales_cents, qr_sales_cents, " +
                    "cash_in_cents, cash_out_cents, counted_cents, discrepancy_cents, notes) " +
                    "VALUES ('turno-cerrado', 1000, 9000, 15000, 800, 300, 0, 0, 0, 15500, -300, 'nota')",
            )
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state, issuer_id) " +
                    "VALUES ('venta','T-1',0,'cobrada','serie',1,1636,164,1800,'EMITIDA','e','d','turno-cerrado',NULL,'PENDIENTE',NULL)",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 9, true, MIGRACION_8_9)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(
            listOf("turno-cerrado:9000:15500:-300:nota:::NULL:NULL"),
            texto(
                "SELECT id || ':' || closed_ts || ':' || counted_cents || ':' || discrepancy_cents || ':' || notes || ':' || business_date || ':' || " +
                    "opened_by || ':' || COALESCE(closed_by, 'NULL') || ':' || COALESCE(z_number, 'NULL') FROM cash_shifts",
            ),
        )
        assertEquals(listOf("venta:turno-cerrado"), texto("SELECT id || ':' || shift_id FROM sales"))
        db.close()
    }

    @Test
    fun `de la 9 a la 10 da vigencia desde hoy a los empleados, crea los tramos y no toca ventas ni Z`() {
        ayudante.createDatabase(nombre, 9).apply {
            execSQL(
                "INSERT INTO employees (id, name, role, pin_hash, is_active) VALUES " +
                    "('emp-encargado', 'Encargado', 'ENCARGADO', NULL, 1), ('emp-paco', 'Paco', 'CAMARERO', 'hash', 1), " +
                    "('emp-luis', 'Luis', 'CAMARERO', 'hash-luis', 0)",
            )
            execSQL(
                "INSERT INTO cash_shifts (id, opened_ts, closed_ts, initial_cents, cash_sales_cents, card_sales_cents, qr_sales_cents, " +
                    "cash_in_cents, cash_out_cents, counted_cents, discrepancy_cents, notes, business_date, opened_by, closed_by, z_number) " +
                    "VALUES ('turno', 1000, 9000, 15000, 1800, 0, 0, 0, 0, 16800, 0, NULL, '2026-11-07', 'emp-encargado', 'emp-encargado', 1)",
            )
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state, issuer_id) " +
                    "VALUES ('venta','T-1',2000,'cobrada','serie',1,1636,164,1800,'EMITIDA','emp-paco','d','turno',NULL,'PENDIENTE',NULL)",
            )
            execSQL("INSERT INTO z_reports (shift_id, number, created_ts, content_json) VALUES ('turno', 1, 9000, '{\"z\":1}')")
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 10, true, migracion9a10(alas(2026, 11, 8, 12, 0), { madrid }))

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(
            listOf(
                "emp-encargado:Encargado:ENCARGADO:NULL:1:2026-11-08:NULL",
                "emp-luis:Luis:CAMARERO:hash-luis:0:2026-11-08:NULL",
                "emp-paco:Paco:CAMARERO:hash:1:2026-11-08:NULL",
            ),
            texto(
                "SELECT id || ':' || name || ':' || role || ':' || COALESCE(pin_hash, 'NULL') || ':' || is_active || ':' || " +
                    "valid_from || ':' || COALESCE(valid_to, 'NULL') FROM employees ORDER BY id",
            ),
        )
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM work_periods"))
        assertEquals(listOf("venta:turno:1800:emp-paco"), texto("SELECT id || ':' || shift_id || ':' || total_cents || ':' || employee_id FROM sales"))
        assertEquals(listOf("turno:1:9000:{\"z\":1}"), texto("SELECT shift_id || ':' || number || ':' || created_ts || ':' || content_json FROM z_reports"))
        assertEquals(listOf("turno:9000:16800:1"), texto("SELECT id || ':' || closed_ts || ':' || counted_cents || ':' || z_number FROM cash_shifts"))
        db.close()
    }

    private val madrid = ZoneId.of("Europe/Madrid")

    /** Un reloj fijo en la hora local de Madrid dada. */
    private fun alas(anio: Int, mes: Int, dia: Int, hora: Int, minuto: Int): () -> Long {
        val ts = LocalDateTime.of(anio, mes, dia, hora, minuto).atZone(madrid).toInstant().toEpochMilli()
        return { ts }
    }

    /** Migra de la 9 a la 10 una base con un empleado y, si se da, la hora de inicio de jornada; devuelve su `valid_from`. */
    private fun desdeTrasMigrar(ahora: () -> Long, inicioJornada: String?): String {
        ayudante.createDatabase(nombre, 9).apply {
            execSQL("INSERT INTO employees (id, name, role, pin_hash, is_active) VALUES ('emp-paco', 'Paco', 'CAMARERO', 'hash', 1)")
            if (inicioJornada != null) execSQL("INSERT INTO settings (`key`, value) VALUES ('business_day_start', '$inicioJornada')")
            close()
        }
        val db = ayudante.runMigrationsAndValidate(nombre, 10, true, migracion9a10(ahora, { madrid }))
        val desde = db.query("SELECT valid_from FROM employees").use { c -> c.moveToFirst(); c.getString(0) }
        db.close()
        return desde
    }

    @Test
    fun `de la 9 a la 10 a las 03 00 del día 9 con inicio a las 06 00 quedan desde el 8`() {
        assertEquals("2026-11-08", desdeTrasMigrar(alas(2026, 11, 9, 3, 0), "06:00"))
    }

    @Test
    fun `de la 9 a la 10 a las 10 00 del día 9 quedan desde el 9`() {
        assertEquals("2026-11-09", desdeTrasMigrar(alas(2026, 11, 9, 10, 0), "06:00"))
    }

    @Test
    fun `de la 9 a la 10 se respeta otra hora de inicio guardada`() {
        // Con inicio a las 04:00, las 05:00 ya son del día 9; con las 06:00 por defecto serían del 8.
        assertEquals("2026-11-09", desdeTrasMigrar(alas(2026, 11, 9, 5, 0), "04:00"))
    }

    @Test
    fun `de la 9 a la 10 con el inicio a las 08 00 las 07 00 aún son del día anterior`() {
        assertEquals("2026-11-08", desdeTrasMigrar(alas(2026, 11, 9, 7, 0), "08:00"))
    }

    @Test
    fun `de la 9 a la 10 sin ajuste usa las 06 00`() {
        assertEquals("2026-11-08", desdeTrasMigrar(alas(2026, 11, 9, 5, 59), null))
    }

    @Test
    fun `de la 9 a la 10 con un ajuste ilegible usa las 06 00`() {
        assertEquals("2026-11-09", desdeTrasMigrar(alas(2026, 11, 9, 6, 0), "las seis"))
    }

    @Test
    fun `de la 10 a la 11 crea las cuentas de cliente vacías y conserva empleados y ventas`() {
        ayudante.createDatabase(nombre, 10).apply {
            execSQL(
                "INSERT INTO employees (id, name, role, pin_hash, is_active, valid_from, valid_to) VALUES " +
                    "('emp-encargado', 'Encargado', 'ENCARGADO', NULL, 1, '2026-11-08', NULL), ('emp-paco', 'Paco', 'CAMARERO', 'hash', 1, '2026-11-08', NULL)",
            )
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state, issuer_id) " +
                    "VALUES ('venta','T-1',2000,'cobrada','serie',1,1636,164,1800,'EMITIDA','emp-paco','d',NULL,NULL,'PENDIENTE',NULL)",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 11, true, MIGRACION_10_11)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(
            listOf(
                "emp-encargado:Encargado:ENCARGADO:2026-11-08:NULL",
                "emp-paco:Paco:CAMARERO:2026-11-08:NULL",
            ),
            texto("SELECT id || ':' || name || ':' || role || ':' || valid_from || ':' || COALESCE(valid_to, 'NULL') FROM employees ORDER BY id"),
        )
        assertEquals(listOf("venta:T-1:1800:emp-paco"), texto("SELECT id || ':' || ticket_number || ':' || total_cents || ':' || employee_id FROM sales"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM client_accounts"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM account_movements"))
        db.close()
    }

    @Test
    fun `de la 11 a la 12 conserva clientes, altas, pagos y ventas a cuenta, con lo nuevo a null`() {
        ayudante.createDatabase(nombre, 11).apply {
            execSQL("INSERT INTO client_accounts (id, name, nickname, active, created_ts, created_by) VALUES ('cli-paco', 'Paco', 'El del coche', 1, 1000, 'emp-encargado')")
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state, issuer_id) VALUES " +
                    "('venta-fiada','T-000001',2000,'cuenta-1','T',1,1364,136,1500,'completed','emp-paco','d',NULL,NULL,'pending',NULL), " +
                    "('venta-liquidacion','T-000002',3000,'cli-paco','T',2,500,0,500,'completed','emp-encargado','d',NULL,NULL,'pending',NULL)",
            )
            execSQL(
                "INSERT INTO sale_payments (id, sale_id, method, amount_cents, cash_given_cents, cash_change_cents) VALUES " +
                    "('venta-fiada-1','venta-fiada','A_CUENTA',1500,NULL,NULL), ('venta-liquidacion-1','venta-liquidacion','EFECTIVO',500,1000,500)",
            )
            execSQL(
                "INSERT INTO account_movements (id, client_id, type, amount_cents, sale_id, ts, employee_id, device_id) VALUES " +
                    "('m-alta','cli-paco','ALTA',1500,'venta-fiada',2000,'emp-paco','d'), ('m-pago','cli-paco','PAGO',500,'venta-liquidacion',3000,'emp-encargado','d')",
            )
            execSQL(
                "INSERT INTO print_jobs (id, kind, source_id, station_id, is_copy, status, attempts, next_attempt_ts, last_error, diverted, printed_on_printer_id, created_ts, printed_ts, created_by_employee_id) " +
                    "VALUES ('pj-1','TICKET','venta-fiada',NULL,0,'IMPRESO',1,2000,NULL,0,'imp-caja',2000,2001,'emp-paco')",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 12, true, MIGRACION_11_12)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("cli-paco:Paco:El del coche:1"), texto("SELECT id || ':' || name || ':' || nickname || ':' || active FROM client_accounts"))
        assertEquals(
            listOf("m-alta:ALTA:1500:venta-fiada:NULL:NULL:NULL", "m-pago:PAGO:500:venta-liquidacion:NULL:NULL:NULL"),
            texto(
                "SELECT id || ':' || type || ':' || amount_cents || ':' || sale_id || ':' || COALESCE(payment_method, 'NULL') || ':' || " +
                    "COALESCE(shift_id, 'NULL') || ':' || COALESCE(receipt_number, 'NULL') FROM account_movements ORDER BY id",
            ),
        )
        assertEquals(
            listOf("venta-fiada:T-000001:1500:NULL", "venta-liquidacion:T-000002:500:NULL"),
            texto("SELECT id || ':' || ticket_number || ':' || total_cents || ':' || COALESCE(client_id, 'NULL') FROM sales ORDER BY id"),
        )
        assertEquals(listOf("A_CUENTA", "EFECTIVO"), texto("SELECT method FROM sale_payments ORDER BY sale_id"))
        assertEquals(listOf("pj-1:TICKET:IMPRESO:NULL"), texto("SELECT id || ':' || kind || ':' || status || ':' || COALESCE(extra_text, 'NULL') FROM print_jobs"))
        db.close()

        // Con la app (que ya va por la 15 y sube con sus migraciones): el libro se lee sin errores y el primer justificante es el 1.
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre)
            .addMigrations(MIGRACION_12_13, MIGRACION_13_14, MIGRACION_14_15, MIGRACION_15_16, MIGRACION_16_17, MIGRACION_17_18, MIGRACION_18_19).build()
        try {
            runBlocking {
                val repo = RoomCuentasClienteRepository(room)
                val movimientos = repo.movimientos("cli-paco")
                assertEquals(listOf("m-alta", "m-pago"), movimientos.map { it.id })
                assertNull(movimientos.last().formaPago)
                assertEquals(EstadoSaldo.Correcto(Cents.of(10)), estadoSaldo(movimientos))
                assertEquals(1L, repo.siguienteJustificante())
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun `de la 12 a la 13 crea productos de stock y su libro vacíos y conserva clientes, pagos y fichajes`() {
        ayudante.createDatabase(nombre, 12).apply {
            execSQL(
                "INSERT INTO employees (id, name, role, pin_hash, is_active, valid_from, valid_to) VALUES " +
                    "('emp-encargado', 'Encargado', 'ENCARGADO', NULL, 1, '2026-11-08', NULL), ('emp-paco', 'Paco', 'CAMARERO', 'hash', 1, '2026-11-08', NULL)",
            )
            execSQL("INSERT INTO client_accounts (id, name, nickname, active, created_ts, created_by) VALUES ('cli-paco', 'Paco', NULL, 1, 1000, 'emp-encargado')")
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state, issuer_id, client_id) VALUES " +
                    "('venta-fiada','T-000001',2000,'cuenta-1','T',1,1364,136,1500,'completed','emp-paco','d',NULL,NULL,'pending',NULL,'cli-paco')",
            )
            execSQL(
                "INSERT INTO account_movements (id, client_id, type, amount_cents, sale_id, ts, employee_id, device_id, payment_method, shift_id, receipt_number) VALUES " +
                    "('m-alta','cli-paco','ALTA',1500,'venta-fiada',2000,'emp-paco','d',NULL,NULL,NULL), " +
                    "('m-pago','cli-paco','PAGO',500,NULL,3000,'emp-encargado','d','TARJETA_MANUAL','turno-1',1)",
            )
            execSQL(
                "INSERT INTO work_periods (id, employee_id, business_date, clock_in, clock_out, origin, clock_suspect, replaces_id, superseded, status, reason, note, corrected_by, corrected_ts) VALUES " +
                    "('tr-1','emp-paco','2026-11-12',1000,5000,'FICHADO',0,NULL,0,'VIGENTE',NULL,NULL,NULL,NULL)",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 13, true, MIGRACION_12_13)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM stock_products"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM stock_movements"))
        assertEquals(listOf("cli-paco:Paco:1"), texto("SELECT id || ':' || name || ':' || active FROM client_accounts"))
        assertEquals(
            listOf("m-alta:ALTA:1500:NULL:NULL:NULL", "m-pago:PAGO:500:TARJETA_MANUAL:turno-1:1"),
            texto(
                "SELECT id || ':' || type || ':' || amount_cents || ':' || COALESCE(payment_method, 'NULL') || ':' || " +
                    "COALESCE(shift_id, 'NULL') || ':' || COALESCE(receipt_number, 'NULL') FROM account_movements ORDER BY id",
            ),
        )
        assertEquals(listOf("venta-fiada:1500:cli-paco"), texto("SELECT id || ':' || total_cents || ':' || client_id FROM sales"))
        assertEquals(
            listOf("tr-1:emp-paco:2026-11-12:1000:5000:VIGENTE"),
            texto("SELECT id || ':' || employee_id || ':' || business_date || ':' || clock_in || ':' || clock_out || ':' || status FROM work_periods"),
        )
        assertEquals(listOf("emp-encargado:1", "emp-paco:1"), texto("SELECT id || ':' || is_active FROM employees ORDER BY id"))
        db.close()

        // Con la app (que ya va por la 15 y sube con sus migraciones): lo anterior se lee igual y el stock empieza vacío.
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).addMigrations(MIGRACION_13_14, MIGRACION_14_15, MIGRACION_15_16, MIGRACION_16_17, MIGRACION_17_18, MIGRACION_18_19).build()
        try {
            runBlocking {
                val clientes = RoomCuentasClienteRepository(room)
                assertEquals(listOf("m-alta", "m-pago"), clientes.movimientos("cli-paco").map { it.id })
                assertEquals(MetodoPago.TARJETA_MANUAL, clientes.movimientos("cli-paco").last().formaPago)
                assertEquals(2L, clientes.siguienteJustificante())
                assertEquals("tr-1", RoomTramosRepository(room).tramo("tr-1")!!.id)

                val stock = RoomStockRepository(room)
                assertTrue(stock.todos().isEmpty())
                assertTrue(stock.observar().first().isEmpty())
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun `de la 13 a la 14 crea los escandallos vacíos y conserva productos de stock y su libro, sin venta`() {
        ayudante.createDatabase(nombre, 13).apply {
            execSQL(
                "INSERT INTO stock_products (id, name, unit, cost_cents, min_milli, is_active, created_ts) VALUES " +
                    "('st-cerveza', 'Cerveza', 'L', 120, 30000, 1, 1000), ('st-limon', 'Limón', 'UD', 25, NULL, 0, 1000)",
            )
            execSQL(
                "INSERT INTO stock_movements (id, product_id, ts, business_date, kind, qty_milli, unit_cost_cents, reason, note, by_id) VALUES " +
                    "('m-1', 'st-cerveza', 1000, '2026-11-14', 'INICIAL', 50000, 120, NULL, NULL, 'emp-encargado'), " +
                    "('m-2', 'st-cerveza', 2000, '2026-11-14', 'CORRECCION', -500, NULL, 'OTRO', 'Se derramó', 'emp-encargado'), " +
                    "('m-3', 'st-limon', 1000, '2026-11-14', 'INICIAL', 12000, 25, NULL, NULL, 'emp-encargado')",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 14, true, MIGRACION_13_14)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM recipe_lines"))
        assertEquals(
            listOf("st-cerveza:Cerveza:L:120:30000:1", "st-limon:Limón:UD:25:NULL:0"),
            texto("SELECT id || ':' || name || ':' || unit || ':' || cost_cents || ':' || COALESCE(min_milli, 'NULL') || ':' || is_active FROM stock_products ORDER BY id"),
        )
        assertEquals(
            listOf("m-1:INICIAL:50000:NULL", "m-2:CORRECCION:-500:NULL", "m-3:INICIAL:12000:NULL"),
            texto("SELECT id || ':' || kind || ':' || qty_milli || ':' || COALESCE(sale_id, 'NULL') FROM stock_movements ORDER BY id"),
        )
        db.close()

        // Con la app: el libro se lee igual, sin venta, y no hay escandallos.
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).addMigrations(MIGRACION_14_15, MIGRACION_15_16, MIGRACION_16_17, MIGRACION_17_18, MIGRACION_18_19).build()
        try {
            runBlocking {
                val stock = RoomStockRepository(room)
                assertEquals(listOf("m-2", "m-1"), stock.movimientos("st-cerveza", 50, antesDe = null).map { it.id })
                assertTrue(stock.movimientos("st-cerveza", 50, antesDe = null).all { it.ventaId == null })
                assertEquals("Se derramó", stock.movimientos("st-cerveza", 50, antesDe = null).first().nota)
                assertEquals(Milesimas(49_500), stock.existencias("st-cerveza"))
                assertEquals(listOf("m-3"), stock.movimientos("st-limon", 50, antesDe = null).map { it.id })

                val escandallos = RoomEscandallosRepository(room)
                assertTrue(escandallos.todos().isEmpty())
                assertTrue(escandallos.formatosQueUsan("st-cerveza").isEmpty())
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun `de la 14 a la 15 crea los recuentos vacíos y conserva el libro, incluida una venta`() {
        ayudante.createDatabase(nombre, 14).apply {
            execSQL(
                "INSERT INTO stock_products (id, name, unit, cost_cents, min_milli, is_active, created_ts) VALUES " +
                    "('st-cerveza', 'Cerveza', 'L', 120, 30000, 1, 1000), ('st-limon', 'Limón', 'UD', 25, NULL, 0, 1000)",
            )
            execSQL(
                "INSERT INTO stock_movements (id, product_id, ts, business_date, kind, qty_milli, unit_cost_cents, reason, note, by_id, sale_id) VALUES " +
                    "('m-1', 'st-cerveza', 1000, '2026-11-14', 'INICIAL', 50000, 120, NULL, NULL, 'emp-encargado', NULL), " +
                    "('m-2', 'st-cerveza', 2000, '2026-11-14', 'CORRECCION', -500, NULL, 'OTRO', 'Se derramó', 'emp-encargado', NULL), " +
                    "('m-3', 'st-cerveza', 3000, '2026-11-15', 'VENTA', -250, NULL, NULL, NULL, 'emp-paco', 'venta-1'), " +
                    "('m-4', 'st-limon', 1000, '2026-11-14', 'INICIAL', 12000, 25, NULL, NULL, 'emp-encargado', NULL)",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 15, true, MIGRACION_14_15)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM stock_counts"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM stock_count_lines"))
        assertEquals(
            listOf(
                "m-1:INICIAL:50000:NULL:NULL:NULL:NULL:NULL",
                "m-2:CORRECCION:-500:OTRO:NULL:NULL:NULL:NULL",
                "m-3:VENTA:-250:NULL:venta-1:NULL:NULL:NULL",
                "m-4:INICIAL:12000:NULL:NULL:NULL:NULL:NULL",
            ),
            texto(
                "SELECT id || ':' || kind || ':' || qty_milli || ':' || COALESCE(reason, 'NULL') || ':' || COALESCE(sale_id, 'NULL') || ':' || " +
                    "COALESCE(count_id, 'NULL') || ':' || COALESCE(void_reason_id, 'NULL') || ':' || COALESCE(order_id, 'NULL') FROM stock_movements ORDER BY id",
            ),
        )
        assertEquals(
            listOf("st-cerveza:Cerveza:L:120:30000:1", "st-limon:Limón:UD:25:NULL:0"),
            texto("SELECT id || ':' || name || ':' || unit || ':' || cost_cents || ':' || COALESCE(min_milli, 'NULL') || ':' || is_active FROM stock_products ORDER BY id"),
        )
        db.close()

        // Con la app: el libro se lee igual y los recuentos están vacíos.
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).addMigrations(MIGRACION_15_16, MIGRACION_16_17, MIGRACION_17_18, MIGRACION_18_19).build()
        try {
            runBlocking {
                val stock = RoomStockRepository(room)
                val libro = stock.movimientos("st-cerveza", 50, antesDe = null)
                assertEquals(listOf("m-3", "m-2", "m-1"), libro.map { it.id })
                assertEquals("venta-1", libro.first().ventaId)
                assertNull(libro.first().recuentoId)
                assertNull(libro.first().motivoMerma)
                assertEquals(Milesimas(49_250), stock.existencias("st-cerveza"))
                assertTrue(stock.mermas(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)).isEmpty())
                assertEquals(mapOf("st-cerveza" to 3000L, "st-limon" to 1000L), stock.ultimoMovimientoTs(listOf("st-cerveza", "st-limon")))

                val recuentos = RoomRecuentosRepository(room)
                assertNull(recuentos.abierto())
                assertTrue(recuentos.confirmados().isEmpty())
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun `de la 15 a la 16 crea los números de operación vacíos y conserva las ventas`() {
        ayudante.createDatabase(nombre, 15).apply {
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state, issuer_id) " +
                    "VALUES ('venta','T-000001',2000,'cuenta-1','T',1,1636,164,1800,'completed','emp-paco','d','turno-1',NULL,'pending',NULL)",
            )
            execSQL(
                "INSERT INTO sale_payments (id, sale_id, method, amount_cents, cash_given_cents, cash_change_cents) " +
                    "VALUES ('venta-1','venta','TARJETA',1800,NULL,NULL)",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 16, true, MIGRACION_15_16)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM card_op_refs"))
        // PRAGMA table_info: name(1), type(2), notnull(3), pk(5). PRAGMA index_info: name(2).
        val columnas = db.query("PRAGMA table_info(`card_op_refs`)").use { c ->
            buildList { while (c.moveToNext()) add("${c.getString(1)}:${c.getString(2)}:${c.getInt(3)}:${c.getInt(5)}") }
        }
        assertEquals(
            listOf("id:TEXT:1:1", "origin:TEXT:1:0", "origin_id:TEXT:1:0", "op_ref:TEXT:0:0", "ts:INTEGER:1:0", "employee_id:TEXT:1:0"),
            columnas,
        )
        val indice = db.query("PRAGMA index_info(`index_card_op_refs_origin_origin_id`)").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(2)) }
        }
        assertEquals(listOf("origin", "origin_id"), indice)
        assertEquals(
            listOf("venta:T-000001:1800"),
            texto("SELECT id || ':' || ticket_number || ':' || total_cents FROM sales"),
        )
        assertEquals(listOf("venta-1:venta:TARJETA:1800"), texto("SELECT id || ':' || sale_id || ':' || method || ':' || amount_cents FROM sale_payments"))
        db.close()

        // Con la app: la venta se lee igual y la tabla nueva admite filas.
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).addMigrations(MIGRACION_16_17, MIGRACION_17_18, MIGRACION_18_19).build()
        try {
            runBlocking {
                assertEquals("T-000001", RoomSaleRepository(room).venta("venta")!!.ticket)
                val numeros = RoomNumerosOperacionRepository(room)
                assertTrue(numeros.de(OrigenCobroTarjeta.SALE, "venta").isEmpty())
                numeros.insertar(ReferenciaOperacion("ref-1", OrigenCobroTarjeta.SALE, "venta", "123456", 3_000, "emp-paco"))
                assertEquals("123456", numeroVigente(numeros.de(OrigenCobroTarjeta.SALE, "venta")))
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun `de la 16 a la 17 crea los intentos de cobro vacíos y conserva los números de operación y las ventas`() {
        ayudante.createDatabase(nombre, 16).apply {
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state, issuer_id) " +
                    "VALUES ('venta','T-000001',2000,'cuenta-1','T',1,1636,164,1800,'completed','emp-paco','d','turno-1',NULL,'pending',NULL)",
            )
            execSQL(
                "INSERT INTO sale_payments (id, sale_id, method, amount_cents, cash_given_cents, cash_change_cents) " +
                    "VALUES ('venta-1','venta','TARJETA',1800,NULL,NULL)",
            )
            execSQL("INSERT INTO card_op_refs (id, origin, origin_id, op_ref, ts, employee_id) VALUES ('ref-1','SALE','venta','123456',3000,'emp-paco')")
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 17, true, MIGRACION_16_17)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM card_payment_attempts"))
        val columnas = db.query("PRAGMA table_info(`card_payment_attempts`)").use { c ->
            buildList { while (c.moveToNext()) add("${c.getString(1)}:${c.getString(2)}:${c.getInt(3)}:${c.getInt(5)}") }
        }
        assertEquals(
            listOf(
                "id:TEXT:1:1", "order_id:TEXT:1:0", "order_version:INTEGER:1:0", "amount_cents:INTEGER:1:0", "provider:TEXT:1:0",
                "client_ref:TEXT:1:0", "provider_ref:TEXT:0:0", "status:TEXT:1:0", "transaction_code:TEXT:0:0",
                "decline_reason:TEXT:0:0", "resolution:TEXT:0:0", "sale_id:TEXT:0:0", "created_ts:INTEGER:1:0",
                "updated_ts:INTEGER:1:0", "employee_id:TEXT:1:0", "resolved_by:TEXT:0:0",
            ),
            columnas,
        )
        // PRAGMA index_list: name(1), unique(2).
        val indices = db.query("PRAGMA index_list(`card_payment_attempts`)").use { c ->
            buildList { while (c.moveToNext()) add("${c.getString(1)}:${c.getInt(2)}") }
        }
        assertEquals(
            listOf("index_card_payment_attempts_client_ref:1", "index_card_payment_attempts_order_id_status:0"),
            indices.filterNot { it.startsWith("sqlite_autoindex") }.sorted(),
        )
        assertEquals(listOf("123456"), texto("SELECT op_ref FROM card_op_refs WHERE id = 'ref-1'"))
        assertEquals(listOf("venta:T-000001:1800"), texto("SELECT id || ':' || ticket_number || ':' || total_cents FROM sales"))
        db.close()

        // Con la app: la tabla nueva admite un intento y la venta se lee igual.
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).addMigrations(MIGRACION_17_18, MIGRACION_18_19).build()
        try {
            runBlocking {
                assertEquals("T-000001", RoomSaleRepository(room).venta("venta")!!.ticket)
                val intentos = RoomIntentosCobroRepository(room)
                assertTrue(intentos.pendientes().isEmpty())
                intentos.insertar(
                    IntentoCobroTarjeta(
                        "i-1", "cuenta-1", 1, Cents(1800), ProveedorTarjeta.FAKE, "ref-1", null, EstadoIntento.IN_PROGRESS,
                        null, null, null, null, 4_000, 4_000, "emp-paco", null,
                    ),
                )
                assertEquals("i-1", intentos.pendienteDeCuenta("cuenta-1")!!.id)
            }
        } finally {
            room.close()
        }
    }

    private fun inventario17(db: androidx.sqlite.db.SupportSQLiteDatabase, ventasRepetidas: Boolean = false) {
        db.execSQL("INSERT INTO stock_products (id, name, unit, cost_cents, min_milli, is_active, created_ts) VALUES ('st-cola','Cola','UD',60,NULL,1,1000), ('st-ron','Ron','L',1500,2000,0,1000)")
        db.execSQL(
            "INSERT INTO stock_movements (id, product_id, ts, business_date, kind, qty_milli, unit_cost_cents, reason, note, by_id, sale_id, count_id, void_reason_id, order_id) VALUES " +
                "('m-1','st-cola',1100,'2026-12-01','INICIAL',24000,60,NULL,NULL,'emp-encargado',NULL,NULL,NULL,NULL), " +
                "('m-2','st-cola',1200,'2026-12-01','VENTA',-1000,NULL,NULL,NULL,'emp-paco','venta-1',NULL,NULL,NULL), " +
                "('m-3','st-ron',1300,'2026-12-01','INICIAL',5000,1500,NULL,NULL,'emp-encargado',NULL,NULL,NULL,NULL)",
        )
        if (ventasRepetidas) {
            db.execSQL(
                "INSERT INTO stock_movements (id, product_id, ts, business_date, kind, qty_milli, unit_cost_cents, reason, note, by_id, sale_id, count_id, void_reason_id, order_id) VALUES " +
                    "('m-2b','st-cola',1250,'2026-12-01','VENTA',-1000,NULL,NULL,NULL,'emp-paco','venta-1',NULL,NULL,NULL)",
            )
        }
        db.execSQL("INSERT INTO recipe_lines (format_id, stock_product_id, qty_milli) VALUES ('fmt-1','st-cola',1000), ('fmt-2','st-ron',50)")
    }

    private fun androidx.sqlite.db.SupportSQLiteDatabase.texto(sql: String): List<String> =
        query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }

    private val familiasSembradas = listOf(
        "Cervezas", "Bebidas sin alcohol", "Vinos", "Licores y destilados", "Cafetería", "Aperitivos y snacks",
        "Carnicería y casquería", "Charcutería", "Pescadería y marisco", "Huerta", "Huevos y lácteos", "Panadería",
        "Despensa y salsas", "Congelados y elaborados", "Consumibles y limpieza",
    )

    @Test
    fun `de la 17 a la 18 crea los maestros sembrados y conserva el libro y las recetas`() {
        ayudante.createDatabase(nombre, 17).apply { inventario17(this); close() }

        val db = ayudante.runMigrationsAndValidate(nombre, 18, true, MIGRACION_17_18)

        assertEquals(
            familiasSembradas.mapIndexed { i, n -> "fam-stock-%02d:$n:${i + 1}:1".format(i + 1) },
            db.texto("SELECT id || ':' || name || ':' || sort_order || ':' || is_active FROM stock_families ORDER BY sort_order"),
        )
        assertEquals(
            listOf("loc-almacen:Almacén:1:1", "loc-camara:Cámara:2:1", "loc-congelador:Congelador:3:1", "loc-barra:Barra:4:1"),
            db.texto("SELECT id || ':' || name || ':' || sort_order || ':' || is_active FROM locations ORDER BY sort_order"),
        )
        assertEquals(listOf("0"), db.texto("SELECT COUNT(*) FROM suppliers"))
        assertEquals(listOf("0"), db.texto("SELECT COUNT(*) FROM stock_movement_details"))
        assertEquals(
            listOf("st-cola:MATERIA_PRIMA:NULL:NULL:NULL", "st-ron:MATERIA_PRIMA:NULL:NULL:NULL"),
            db.texto("SELECT id || ':' || kind || ':' || COALESCE(family_id,'NULL') || ':' || COALESCE(supplier_id,'NULL') || ':' || COALESCE(location_id,'NULL') FROM stock_products ORDER BY id"),
        )
        assertEquals(listOf("fmt-1:1000", "fmt-2:1000"), db.texto("SELECT format_id || ':' || rendimiento_milli FROM recipe_lines ORDER BY format_id"))
        assertEquals(listOf("fmt-1:st-cola:1000", "fmt-2:st-ron:50"), db.texto("SELECT format_id || ':' || stock_product_id || ':' || qty_milli FROM recipe_lines ORDER BY format_id"))
        assertEquals(listOf("28000"), db.texto("SELECT SUM(qty_milli) FROM stock_movements"))
        db.close()
    }

    private fun insertarMovimiento(db: androidx.sqlite.db.SupportSQLiteDatabase, id: String, kind: String, saleId: String?) =
        db.execSQL(
            "INSERT INTO stock_movements (id, product_id, ts, business_date, kind, qty_milli, unit_cost_cents, reason, note, by_id, sale_id) " +
                "VALUES ('$id','st-cola',2000,'2026-12-02','$kind',-1000,NULL,NULL,NULL,'emp-paco',${saleId?.let { "'$it'" } ?: "NULL"})",
        )

    @Test
    fun `la 18 rechaza un segundo VENTA de la misma venta y producto`() {
        ayudante.createDatabase(nombre, 17).apply { inventario17(this); close() }
        val db = ayudante.runMigrationsAndValidate(nombre, 18, true, MIGRACION_17_18)

        // m-2 ya es la VENTA de 'venta-1' de st-cola: una segunda, con otro id, no cabe.
        org.junit.Assert.assertThrows(android.database.sqlite.SQLiteConstraintException::class.java) {
            insertarMovimiento(db, "m-dup", "VENTA", "venta-1")
        }
        // Otra venta, otro producto, o una MERMA repetida, sí.
        insertarMovimiento(db, "m-otra", "VENTA", "venta-2")
        insertarMovimiento(db, "m-merma-1", "MERMA", "venta-1")
        insertarMovimiento(db, "m-merma-2", "MERMA", "venta-1")
        insertarMovimiento(db, "m-sin-venta-1", "VENTA", null)
        insertarMovimiento(db, "m-sin-venta-2", "VENTA", null)
        assertEquals(listOf("5"), db.texto("SELECT COUNT(*) FROM stock_movements WHERE id LIKE 'm-%' AND id NOT IN ('m-1','m-2','m-3')"))
        db.close()
    }

    @Test
    fun `con dos VENTA repetidas en la 17, la migración termina, las conserva y protege los apuntes nuevos`() {
        ayudante.createDatabase(nombre, 17).apply { inventario17(this, ventasRepetidas = true); close() }

        val db = ayudante.runMigrationsAndValidate(nombre, 18, true, MIGRACION_17_18)

        assertEquals(listOf("4"), db.texto("SELECT COUNT(*) FROM stock_movements"))
        insertarMovimiento(db, "m-otra", "VENTA", "venta-2")
        org.junit.Assert.assertThrows(android.database.sqlite.SQLiteConstraintException::class.java) {
            insertarMovimiento(db, "m-dup", "VENTA", "venta-2")
        }
        assertEquals(listOf("5"), db.texto("SELECT COUNT(*) FROM stock_movements"))
        db.close()
    }

    @Test
    fun `la base abre y la validación de Room pasa con la protección de la venta`() {
        ayudante.createDatabase(nombre, 17).apply { inventario17(this); close() }
        ayudante.runMigrationsAndValidate(nombre, 18, true, MIGRACION_17_18).close()

        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).addMigrations(MIGRACION_17_18, MIGRACION_18_19).build()
        try {
            val sql = room.openHelper.writableDatabase
            assertEquals(listOf("1"), sql.texto("SELECT COUNT(*) FROM sqlite_master WHERE name = 'tr_stock_movements_venta_unica'"))
        } finally {
            room.close()
        }
    }

    @Test
    fun `una base nueva trae los maestros sembrados y la protección de la venta como una migrada`() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(contexto, PosDatabase::class.java, "nueva-18").addCallback(PosDatabase.ESTADO_INICIAL).build()
        try {
            val sql = room.openHelper.writableDatabase
            assertEquals(listOf("1"), sql.texto("SELECT COUNT(*) FROM sqlite_master WHERE name = 'tr_stock_movements_venta_unica'"))
            assertEquals(
                familiasSembradas.mapIndexed { i, n -> "fam-stock-%02d:$n:${i + 1}:1".format(i + 1) },
                sql.texto("SELECT id || ':' || name || ':' || sort_order || ':' || is_active FROM stock_families ORDER BY sort_order"),
            )
            assertEquals(
                listOf("loc-almacen:Almacén:1:1", "loc-camara:Cámara:2:1", "loc-congelador:Congelador:3:1", "loc-barra:Barra:4:1"),
                sql.texto("SELECT id || ':' || name || ':' || sort_order || ':' || is_active FROM locations ORDER BY sort_order"),
            )
            assertEquals(listOf("0"), sql.texto("SELECT COUNT(*) FROM suppliers"))
            sql.execSQL("INSERT INTO stock_products (id, name, unit, cost_cents, min_milli, is_active, created_ts) VALUES ('st-cola','Cola','UD',60,NULL,1,1000)")
            insertarMovimiento(sql, "m-1", "VENTA", "venta-1")
            org.junit.Assert.assertThrows(android.database.sqlite.SQLiteConstraintException::class.java) {
                insertarMovimiento(sql, "m-2", "VENTA", "venta-1")
            }
        } finally {
            room.close()
            contexto.deleteDatabase("nueva-18")
        }
    }

    /**
     * Un Z guardado con el esquema 9 (fase 4, entrega 2), escrito a mano y no con el código de ahora: sin
     * `cobrosFiado` ni `efectivoFiado`, que llegaron con la 12.
     */
    private val zEsquema9 =
        "{\"jornada\":\"2026-11-07\",\"abiertoTs\":1000,\"abiertoPor\":\"emp-encargado\",\"hastaTs\":9000,\"numeroTickets\":1," +
            "\"primerTicket\":\"T-000001\",\"ultimoTicket\":\"T-000001\",\"total\":1800," +
            "\"iva\":[{\"first\":10,\"second\":1636,\"third\":164}]," +
            "\"porPago\":[{\"nombre\":\"Efectivo\",\"tickets\":1,\"importe\":1800}],\"porFamilia\":[],\"porZona\":[]," +
            "\"invitaciones\":{\"first\":0,\"second\":0},\"anulaciones\":{\"first\":0,\"second\":0},\"aperturasCajon\":[]," +
            "\"movimientos\":[{\"id\":\"mov-1\",\"turnoId\":\"turno-cerrado\",\"ts\":5000,\"motivo\":\"CAMBIO\",\"importe\":500,\"nota\":null,\"porId\":\"emp-encargado\"}]," +
            "\"arqueo\":{\"fondo\":15000,\"ventasEfectivo\":1800,\"entradas\":500,\"salidas\":0},\"emisorId\":null," +
            "\"porCamarero\":[{\"nombre\":\"emp-paco\",\"tickets\":1,\"importe\":1800}]," +
            "\"nombres\":{\"emp-encargado\":\"Encargado\",\"emp-paco\":\"Paco\"}}"

    @Test
    fun `de la 9 a la 19 de una vez, como en la tablet real, conserva empleados, ventas, turnos y Z`() {
        ayudante.createDatabase(nombre, 9).apply {
            execSQL(
                "INSERT INTO employees (id, name, role, pin_hash, is_active) VALUES " +
                    "('emp-encargado', 'Encargado', 'ENCARGADO', NULL, 1), ('emp-paco', 'Paco', 'CAMARERO', 'hash', 1), " +
                    "('emp-luis', 'Luis', 'CAMARERO', 'hash-luis', 0)",
            )
            // Un turno cerrado (ayer) con su Z y un movimiento, y el turno abierto de hoy.
            execSQL(
                "INSERT INTO cash_shifts (id, opened_ts, closed_ts, initial_cents, cash_sales_cents, card_sales_cents, qr_sales_cents, " +
                    "cash_in_cents, cash_out_cents, counted_cents, discrepancy_cents, notes, business_date, opened_by, closed_by, expected_cents, z_number) VALUES " +
                    "('turno-cerrado', 1000, 9000, 15000, 1800, 0, 0, 500, 0, 17300, 0, NULL, '2026-11-07', 'emp-encargado', 'emp-encargado', 17300, 1), " +
                    "('turno-abierto', 20000, NULL, 15000, 0, 0, 0, 0, 0, NULL, NULL, NULL, '2026-11-08', 'emp-encargado', NULL, NULL, NULL)",
            )
            execSQL(
                "INSERT INTO cash_movements (id, shift_id, ts, kind, reason, amount_cents, note, by_id) " +
                    "VALUES ('mov-1', 'turno-cerrado', 5000, 'ENTRADA', 'CAMBIO', 500, NULL, 'emp-encargado')",
            )
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state, issuer_id) " +
                    "VALUES ('venta','T-000001',2000,'cuenta-1','T',1,1636,164,1800,'completed','emp-paco','d','turno-cerrado',NULL,'pending',NULL)",
            )
            execSQL(
                "INSERT INTO sale_payments (id, sale_id, method, amount_cents, cash_given_cents, cash_change_cents) " +
                    "VALUES ('venta-1','venta','EFECTIVO',1800,2000,200)",
            )
            execSQL("INSERT INTO z_reports (shift_id, number, created_ts, content_json) VALUES ('turno-cerrado', 1, 9000, '$zEsquema9')")
            close()
        }

        val db = ayudante.runMigrationsAndValidate(
            nombre, 19, true,
            migracion9a10(alas(2026, 11, 8, 12, 0), { madrid }), MIGRACION_10_11, MIGRACION_11_12, MIGRACION_12_13, MIGRACION_13_14,
            MIGRACION_14_15, MIGRACION_15_16, MIGRACION_16_17, MIGRACION_17_18, MIGRACION_18_19,
        )

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(
            listOf(
                "emp-encargado:ENCARGADO:1:2026-11-08:NULL",
                "emp-luis:CAMARERO:0:2026-11-08:NULL",
                "emp-paco:CAMARERO:1:2026-11-08:NULL",
            ),
            texto("SELECT id || ':' || role || ':' || is_active || ':' || valid_from || ':' || COALESCE(valid_to, 'NULL') FROM employees ORDER BY id"),
        )
        assertEquals(
            listOf("venta:T-000001:1800:turno-cerrado:NULL"),
            texto("SELECT id || ':' || ticket_number || ':' || total_cents || ':' || shift_id || ':' || COALESCE(client_id, 'NULL') FROM sales"),
        )
        assertEquals(
            listOf("turno-abierto:NULL:2026-11-08", "turno-cerrado:9000:2026-11-07"),
            texto("SELECT id || ':' || COALESCE(closed_ts, 'NULL') || ':' || business_date FROM cash_shifts ORDER BY id"),
        )
        assertEquals(listOf("mov-1:turno-cerrado:500"), texto("SELECT id || ':' || shift_id || ':' || amount_cents FROM cash_movements"))
        assertEquals(listOf(zEsquema9), texto("SELECT content_json FROM z_reports WHERE shift_id = 'turno-cerrado'"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM work_periods"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM client_accounts"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM account_movements"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM stock_products"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM stock_movements"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM recipe_lines"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM stock_counts"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM stock_count_lines"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM card_op_refs"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM card_payment_attempts"))
        assertEquals(listOf("15"), texto("SELECT COUNT(*) FROM stock_families"))
        assertEquals(listOf("4"), texto("SELECT COUNT(*) FROM locations"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM suppliers"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM stock_movement_details"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM daily_offers"))
        db.close()

        // Con la app, sobre la base migrada.
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(contexto, PosDatabase::class.java, nombre).addMigrations(MIGRACION_15_16, MIGRACION_16_17, MIGRACION_17_18, MIGRACION_18_19).build()
        try {
            runBlocking {
                val hoy = LocalDate.of(2026, 11, 8)
                val empleados = RoomEmpleadosRepository(room).todos().associateBy { it.id }
                assertTrue(empleados.getValue("emp-encargado").vigenteEn(hoy))
                assertTrue(empleados.getValue("emp-paco").vigenteEn(hoy))
                assertFalse(empleados.getValue("emp-luis").vigenteEn(hoy))
                assertTrue(empleados.getValue("emp-paco").tienePin)

                val venta = RoomSaleRepository(room).venta("venta")!!
                assertEquals("T-000001", venta.ticket)
                // Sin líneas en esta base de prueba: el importe se mira en el pago.
                assertEquals(Pago(MetodoPago.EFECTIVO, Cents(1800), Cents(2000), Cents(200)), venta.pago)
                assertEquals("turno-cerrado", venta.turnoId)
                assertNull(venta.clienteId)

                val turnos = RoomTurnosRepository(room)
                assertEquals("turno-abierto", turnos.abierto()!!.id)
                assertEquals(1, turnos.movimientos("turno-cerrado").size)
                assertEquals(2, turnos.siguienteNumeroZ())
                // El Z del esquema 9 se lee con el ResumenCaja de ahora: sin cobros de fiado y con el mismo esperado.
                val z = Json.decodeFromString(ResumenCaja.serializer(), turnos.resumenGuardado("turno-cerrado")!!)
                assertEquals(LocalDate.of(2026, 11, 7), z.jornada)
                assertEquals(Cents(1800), z.total)
                assertEquals(emptyList<LineaResumen>(), z.cobrosFiado)
                assertEquals(Cents.ZERO, z.arqueo.efectivoFiado)
                assertEquals(Cents(17300), z.arqueo.esperado)
                assertEquals(turnos.movimientos("turno-cerrado"), z.movimientos)
                assertEquals(mapOf("emp-encargado" to "Encargado", "emp-paco" to "Paco"), z.nombres)

                val clientes = RoomCuentasClienteRepository(room)
                assertTrue(clientes.todos().isEmpty())
                assertTrue(clientes.observarTodosLosMovimientos().first().isEmpty())
                assertTrue(clientes.pagosDelTurno("turno-abierto").isEmpty())
                assertEquals(1L, clientes.siguienteJustificante())

                val stock = RoomStockRepository(room)
                assertTrue(stock.todos().isEmpty())
                assertTrue(stock.observar().first().isEmpty())
                assertTrue(RoomEscandallosRepository(room).todos().isEmpty())

                // Con datos de las fases 4 y 5 ya dentro, la base migrada admite mermas y recuentos.
                stock.insertar(ProductoStock("st-cola", "Cola", UnidadStock.UD, Cents(60), null, true, 1_000))
                stock.insertarMovimiento(
                    MovimientoStock(
                        "m-merma", "st-cola", 2_000, hoy, TipoMovimientoStock.MERMA, Milesimas(-1_000), Cents(60), null, "Barra", "emp-encargado",
                        motivoMerma = MotivoMermaStock.ANULACION, motivoAnulacionId = "void-error", cuentaId = "cuenta-1",
                    ),
                )
                assertEquals(1, stock.mermas(hoy, hoy).size)
                val recuentos = RoomRecuentosRepository(room)
                recuentos.insertar(Recuento("rec-1", EstadoRecuento.ABIERTO, 3_000, "emp-encargado", null, null, hoy))
                recuentos.guardarLinea(LineaRecuento("rec-1", "st-cola", Milesimas(5_000), 3_500))
                assertEquals(listOf(LineaRecuento("rec-1", "st-cola", Milesimas(5_000), 3_500)), recuentos.lineas("rec-1"))
                assertTrue(recuentos.cerrar("rec-1", EstadoRecuento.CONFIRMADO, 4_000, "emp-encargado"))
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun migrar18a19ConservaLaCarta() {
        ayudante.createDatabase(nombre, 18).apply {
            execSQL("INSERT INTO prep_stations (id, name, notify_bar_orders, is_kitchen) VALUES ('puesto-cocina', 'Cocina', 1, 1)")
            execSQL("INSERT INTO courses (id, name, sort_order, fire_on_send) VALUES ('pase-principales', 'Principales', 1, 0)")
            execSQL("INSERT INTO families (id, name, sort_order, is_active) VALUES ('fam-carnes', 'Carnes', 1, 1)")
            execSQL(
                "INSERT INTO products (id, family_id, name, vat_rate, station_id, default_course_id, sort_order, is_active) " +
                    "VALUES ('secreto', 'fam-carnes', 'Secreto', 10, 'puesto-cocina', 'pase-principales', 3, 1)",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 19, true, MIGRACION_18_19)

        assertEquals(
            listOf("secreto:fam-carnes:Secreto:3:1::0:0"),
            db.texto("SELECT id || ':' || family_id || ':' || name || ':' || sort_order || ':' || is_active || ':' || description || ':' || off_menu || ':' || allergens_reviewed FROM products"),
        )
        assertEquals(listOf("fam-carnes:Carnes:1:1:1"), db.texto("SELECT id || ':' || name || ':' || sort_order || ':' || is_active || ':' || web_visible FROM families"))
        assertEquals(listOf("0"), db.texto("SELECT COUNT(*) FROM daily_offers"))
        db.close()
    }
}
