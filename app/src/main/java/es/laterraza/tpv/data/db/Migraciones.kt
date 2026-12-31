package es.laterraza.tpv.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.domain.caja.jornadaDe
import es.laterraza.tpv.domain.caja.leerHora
import java.text.Normalizer
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

/**
 * 1 → 2: gestión de la carta (franjas, no disponibles, agotados y ajustes),
 * puesto de cocina y alérgenos que se pueden quitar sin borrar la fila.
 * Cada CREATE es copia del `createSql` de `schemas/.../2.json`.
 */
val MIGRACION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `service_slots` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `days_mask` INTEGER NOT NULL, " +
                "`start_min` INTEGER NOT NULL, `end_min` INTEGER NOT NULL, `has_kitchen` INTEGER NOT NULL, " +
                "`is_default` INTEGER NOT NULL, `sort_order` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `slot_unavailable` (`slot_id` TEXT NOT NULL, `product_id` TEXT NOT NULL, " +
                "`is_active` INTEGER NOT NULL, PRIMARY KEY(`slot_id`, `product_id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sold_out` (`id` TEXT NOT NULL, `product_id` TEXT NOT NULL, `from_ts` INTEGER NOT NULL, " +
                "`until_ts` INTEGER NOT NULL, `marked_by` TEXT NOT NULL, `cleared_ts` INTEGER, `cleared_by` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sold_out_product_id` ON `sold_out` (`product_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sold_out_until_ts` ON `sold_out` (`until_ts`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")

        db.execSQL("ALTER TABLE `prep_stations` ADD COLUMN `is_kitchen` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `product_allergens` ADD COLUMN `is_active` INTEGER NOT NULL DEFAULT 1")
        db.execSQL("UPDATE `prep_stations` SET `is_kitchen` = 1 WHERE `id` = 'puesto-cocina'")

        db.execSQL(
            "INSERT OR IGNORE INTO `service_slots` VALUES " +
                "('franja-comidas', 'Comidas', 127, 780, 990, 1, 0, 1), " +
                "('franja-cenas', 'Cenas', 127, 1230, 0, 1, 0, 2), " +
                "('franja-fuera', 'Fuera de servicio', 0, 0, 0, 0, 1, 99)",
        )
        db.execSQL("INSERT OR IGNORE INTO `settings` VALUES ('waiters_can_mark_sold_out', '1')")
    }
}

/**
 * Copia congelada de `normalizar` (domain/carta/NombreFormato.kt) tal como era al
 * escribir la migración 2 → 3: si el dominio cambia, una migración que ya existe
 * tiene que seguir dando el mismo resultado.
 */
private fun normalizarV3(texto: String): String {
    val sinTildes = Normalizer.normalize(texto.lowercase(Locale.ROOT).replace('ñ', '\u0001'), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")
        .replace('\u0001', 'ñ')
    return sinTildes.replace(Regex("\\s+"), " ").trim()
}

/** Largo máximo del nombre de un maestro en la versión 3 (NOMBRE_FORMATO_MAXIMO). */
private const val NOMBRE_MAXIMO_V3 = 30

/**
 * 2 → 3: nombres de formato maestros. Crea `format_names` con los tres fijos
 * (Tapa, Media Ración, Plato) y, en orden alfabético de la clave, un maestro por
 * cada otro nombre que ya use la carta (comparando con [normalizarV3], que entiende
 * tildes: `lower()` de SQLite no las entiende). El nombre escrito se recorta y sus
 * espacios internos se juntan en uno antes de agrupar. El maestro se llama como la
 * forma escrita más frecuente del grupo; en el empate gana la que tiene más
 * caracteres no ASCII (la tilde o la ñ) y después `min()`. Si pasa de 30 caracteres,
 * se queda con los primeros 30 (la clave sigue siendo el nombre entero). Un formato
 * sin nombre pasa a `fn-plato`: no se crea un maestro vacío. Cada formato apunta a su
 * maestro; ninguno queda vacío. Las líneas ganan familia y maestro: se rellenan solo
 * las de cuentas ABIERTA o PRECUENTA; las cobradas y las ventas son histórico y
 * quedan a NULL.
 */
val MIGRACION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `format_names` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`sort_order` INTEGER NOT NULL, `is_active` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("ALTER TABLE `product_formats` ADD COLUMN `format_name_id` TEXT NOT NULL DEFAULT ''")
        db.execSQL(
            "INSERT OR IGNORE INTO `format_names` VALUES " +
                "('fn-tapa', 'Tapa', 1, 1), ('fn-media-racion', 'Media Ración', 2, 1), ('fn-plato', 'Plato', 3, 1)",
        )

        val maestros = mutableMapOf("tapa" to "fn-tapa", "media racion" to "fn-media-racion", "plato" to "fn-plato")
        val formatos = mutableListOf<Pair<String, String>>() // id del formato → nombre
        db.query("SELECT `id`, `name` FROM `product_formats`").use { c ->
            while (c.moveToNext()) formatos += c.getString(0) to c.getString(1)
        }
        val escrito = { nombre: String -> nombre.trim().replace(Regex("\\s+"), " ") }
        val nuevos = formatos.map { escrito(it.second) }
            .filter { it.isNotEmpty() && normalizarV3(it) !in maestros }
            .groupBy { normalizarV3(it) }
            .toSortedMap()
        var orden = 4
        nuevos.forEach { (clave, escritos) ->
            val id = UUID.randomUUID().toString().replace("-", "")
            val veces = escritos.groupingBy { it }.eachCount()
            val masVeces = veces.values.max()
            val candidatos = veces.filterValues { it == masVeces }.keys
            val masNoAscii = candidatos.maxOf { e -> e.count { it.code > 127 } }
            val nombre = candidatos.filter { e -> e.count { it.code > 127 } == masNoAscii }.min()
                .let { if (it.length > NOMBRE_MAXIMO_V3) it.take(NOMBRE_MAXIMO_V3).trimEnd() else it }
            db.execSQL("INSERT INTO `format_names` VALUES (?, ?, ?, 1)", arrayOf<Any>(id, nombre, orden++))
            maestros[clave] = id
        }
        formatos.forEach { (id, nombre) ->
            val e = escrito(nombre)
            val maestro = if (e.isEmpty()) "fn-plato" else maestros.getValue(normalizarV3(e))
            db.execSQL("UPDATE `product_formats` SET `format_name_id` = ? WHERE `id` = ?", arrayOf<Any>(maestro, id))
        }

        for (tabla in listOf("order_lines", "sale_lines")) {
            db.execSQL("ALTER TABLE `$tabla` ADD COLUMN `family_id` TEXT")
            db.execSQL("ALTER TABLE `$tabla` ADD COLUMN `family_name_snapshot` TEXT")
            db.execSQL("ALTER TABLE `$tabla` ADD COLUMN `format_name_id` TEXT")
        }
        db.execSQL(
            "UPDATE `order_lines` SET " +
                "`family_id` = (SELECT p.`family_id` FROM `products` p WHERE p.`id` = `order_lines`.`product_id`), " +
                "`family_name_snapshot` = (SELECT f.`name` FROM `products` p JOIN `families` f ON f.`id` = p.`family_id` WHERE p.`id` = `order_lines`.`product_id`), " +
                "`format_name_id` = (SELECT pf.`format_name_id` FROM `product_formats` pf WHERE pf.`id` = `order_lines`.`format_id`) " +
                "WHERE `order_id` IN (SELECT `id` FROM `orders` WHERE `status` IN ('ABIERTA', 'PRECUENTA'))",
        )
    }
}

/**
 * Versión 4: cada cuenta de mesa guarda el nombre de su mesa, para que renombrar
 * una mesa no cambie los tickets de días anteriores. Hasta hoy ninguna mesa se ha
 * renombrado: el nombre actual es el que tenían. Barra queda nula.
 */
val MIGRACION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `orders` ADD COLUMN `table_name` TEXT")
        db.execSQL(
            "UPDATE `orders` SET `table_name` = (SELECT `name` FROM `tables` WHERE `tables`.`id` = `orders`.`table_id`) " +
                "WHERE `table_id` IS NOT NULL",
        )
    }
}

/** Datos del bar: versiones del emisor y, en cada venta, la que estaba vigente. No toca datos. */
val MIGRACION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `issuer_versions` (`id` TEXT NOT NULL, `ts` INTEGER NOT NULL, `employee_id` TEXT NOT NULL, " +
                "`trade_name` TEXT, `holder_name` TEXT NOT NULL, `nif` TEXT NOT NULL, `address_line1` TEXT, `address_line2` TEXT, " +
                "`phone` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_issuer_versions_ts` ON `issuer_versions` (`ts`)")
        db.execSQL("ALTER TABLE `sales` ADD COLUMN `issuer_id` TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_issuer_id` ON `sales` (`issuer_id`)")
    }
}

/** Pases editables en Gestión: se dan de baja, nunca se borran. Todos quedan activos. */
val MIGRACION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `courses` ADD COLUMN `is_active` INTEGER NOT NULL DEFAULT 1")
    }
}

/** Impresión: impresoras y cola de trabajos, las dos vacías. Los puestos no cambian. */
val MIGRACION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `printers` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `host` TEXT NOT NULL, " +
                "`port` INTEGER NOT NULL, `columns` INTEGER NOT NULL, `has_drawer` INTEGER NOT NULL, `is_active` INTEGER NOT NULL, " +
                "`created_ts` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `print_jobs` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `source_id` TEXT NOT NULL, " +
                "`station_id` TEXT, `is_copy` INTEGER NOT NULL, `status` TEXT NOT NULL, `attempts` INTEGER NOT NULL, " +
                "`next_attempt_ts` INTEGER NOT NULL, `last_error` TEXT, `diverted` INTEGER NOT NULL, `printed_on_printer_id` TEXT, " +
                "`created_ts` INTEGER NOT NULL, `printed_ts` INTEGER, `created_by_employee_id` TEXT NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_print_jobs_status_next_attempt_ts` ON `print_jobs` (`status`, `next_attempt_ts`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_print_jobs_source_id` ON `print_jobs` (`source_id`)")
    }
}

/** Comanderas: la tabla de dispositivos, vacía. Los empleados no cambian. */
val MIGRACION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `devices` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `default_employee_id` TEXT NOT NULL, " +
                "`token_hash` TEXT NOT NULL, `created_ts` INTEGER NOT NULL, `last_seen_ts` INTEGER, `revoked_ts` INTEGER, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_devices_token_hash` ON `devices` (`token_hash`)")
    }
}

/**
 * Turno y arqueo (fase 4): la caja gana jornada, quién abre y cierra, fondo esperado, motivo del
 * descuadre y número de Z; tablas nuevas de movimientos, recuento y Z; y la hora de inicio de jornada.
 * No borra nada: las ventas siguen con `shift_id` nulo. Cada CREATE es copia del `createSql` de
 * `schemas/.../9.json`.
 */
val MIGRACION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `cash_shifts` ADD COLUMN `business_date` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `cash_shifts` ADD COLUMN `opened_by` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `cash_shifts` ADD COLUMN `closed_by` TEXT")
        db.execSQL("ALTER TABLE `cash_shifts` ADD COLUMN `expected_float_cents` INTEGER")
        db.execSQL("ALTER TABLE `cash_shifts` ADD COLUMN `float_reason` TEXT")
        db.execSQL("ALTER TABLE `cash_shifts` ADD COLUMN `expected_cents` INTEGER")
        db.execSQL("ALTER TABLE `cash_shifts` ADD COLUMN `discrepancy_reason` TEXT")
        db.execSQL("ALTER TABLE `cash_shifts` ADD COLUMN `discrepancy_note` TEXT")
        db.execSQL("ALTER TABLE `cash_shifts` ADD COLUMN `z_number` INTEGER")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cash_shifts_z_number` ON `cash_shifts` (`z_number`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `cash_movements` (`id` TEXT NOT NULL, `shift_id` TEXT NOT NULL, `ts` INTEGER NOT NULL, " +
                "`kind` TEXT NOT NULL, `reason` TEXT NOT NULL, `amount_cents` INTEGER NOT NULL, `note` TEXT, `by_id` TEXT NOT NULL, " +
                "PRIMARY KEY(`id`), FOREIGN KEY(`shift_id`) REFERENCES `cash_shifts`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_cash_movements_shift_id` ON `cash_movements` (`shift_id`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `cash_counts` (`shift_id` TEXT NOT NULL, `denomination_cents` INTEGER NOT NULL, " +
                "`quantity` INTEGER NOT NULL, PRIMARY KEY(`shift_id`, `denomination_cents`), " +
                "FOREIGN KEY(`shift_id`) REFERENCES `cash_shifts`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `z_reports` (`shift_id` TEXT NOT NULL, `number` INTEGER NOT NULL, `created_ts` INTEGER NOT NULL, " +
                "`content_json` TEXT NOT NULL, PRIMARY KEY(`shift_id`), " +
                "FOREIGN KEY(`shift_id`) REFERENCES `cash_shifts`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_z_reports_number` ON `z_reports` (`number`)")
        db.execSQL("INSERT OR IGNORE INTO `settings` VALUES ('business_day_start', '06:00')")
    }
}

/**
 * Fichaje (fase 4, entrega 3): los empleados ganan vigencia y se crea la tabla de tramos `work_periods`, vacía.
 * No borra nada. Los empleados que ya había quedan vigentes desde la jornada de negocio en curso al migrar, y sin
 * «Hasta»: a las 03:00 con inicio a las 06:00, la jornada es la del día anterior y tienen que poder seguir entrando.
 * El reloj y la zona se inyectan para las pruebas. El CREATE y los índices son copia del `createSql` de
 * `schemas/.../10.json`.
 */
fun migracion9a10(ahora: () -> Long, zona: () -> ZoneId): Migration = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // La hora de inicio de jornada guardada; si falta o no se puede leer, leerHora da las 06:00.
        val inicio = runCatching {
            db.query("SELECT `value` FROM `settings` WHERE `key` = ?", arrayOf<Any>(Ajuste.INICIO_JORNADA))
                .use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        val jornada = jornadaDe(ahora(), leerHora(inicio), zona())
        db.execSQL("ALTER TABLE `employees` ADD COLUMN `valid_from` TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE `employees` SET `valid_from` = ?", arrayOf<Any>(jornada.toString()))
        db.execSQL("ALTER TABLE `employees` ADD COLUMN `valid_to` TEXT")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `work_periods` (`id` TEXT NOT NULL, `employee_id` TEXT NOT NULL, `business_date` TEXT NOT NULL, " +
                "`clock_in` INTEGER NOT NULL, `clock_out` INTEGER, `origin` TEXT NOT NULL, `clock_suspect` INTEGER NOT NULL, " +
                "`replaces_id` TEXT, `superseded` INTEGER NOT NULL, `status` TEXT NOT NULL, `reason` TEXT, `note` TEXT, " +
                "`corrected_by` TEXT, `corrected_ts` INTEGER, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`employee_id`) REFERENCES `employees`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_work_periods_employee_id` ON `work_periods` (`employee_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_work_periods_business_date` ON `work_periods` (`business_date`)")
    }
}

/** La de la app: la hora del sistema y su zona en el momento de migrar. */
val MIGRACION_9_10: Migration = migracion9a10(System::currentTimeMillis, ZoneId::systemDefault)

/**
 * Fiado (fase 4, entrega 4): las fichas de clientes «a cuenta» y sus movimientos, las dos vacías. No borra nada:
 * empleados, ventas y fichajes quedan como estaban. Cada CREATE y los índices son copia del `createSql` de
 * `schemas/.../11.json`.
 */
val MIGRACION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `client_accounts` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `nickname` TEXT, " +
                "`active` INTEGER NOT NULL, `created_ts` INTEGER NOT NULL, `created_by` TEXT NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `account_movements` (`id` TEXT NOT NULL, `client_id` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                "`amount_cents` INTEGER NOT NULL, `sale_id` TEXT, `ts` INTEGER NOT NULL, `employee_id` TEXT NOT NULL, " +
                "`device_id` TEXT, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`client_id`) REFERENCES `client_accounts`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION , " +
                "FOREIGN KEY(`sale_id`) REFERENCES `sales`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_account_movements_client_id` ON `account_movements` (`client_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_account_movements_sale_id` ON `account_movements` (`sale_id`)")
    }
}

/**
 * Correcciones del fiado (fase 4): no borra nada, solo añade columnas que quedan a NULL en lo que ya había.
 * - `account_movements`: forma de pago, turno y número de justificante de los pagos, con sus índices.
 * - `sales`: id del cliente en las ventas «a cuenta».
 * - `print_jobs`: texto fijado al crear el original (el nombre del cliente del ticket «a cuenta»).
 * El contador de justificantes vive en `settings` y no hace falta crearlo: sin fila, el primero es el 1.
 * Los ALTER añaden columnas con el mismo tipo que el `createSql` de `schemas/.../12.json`; cada índice es copia del suyo.
 */
val MIGRACION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `account_movements` ADD COLUMN `payment_method` TEXT")
        db.execSQL("ALTER TABLE `account_movements` ADD COLUMN `shift_id` TEXT")
        db.execSQL("ALTER TABLE `account_movements` ADD COLUMN `receipt_number` INTEGER")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_account_movements_shift_id` ON `account_movements` (`shift_id`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_account_movements_receipt_number` ON `account_movements` (`receipt_number`)")
        db.execSQL("ALTER TABLE `sales` ADD COLUMN `client_id` TEXT")
        db.execSQL("ALTER TABLE `print_jobs` ADD COLUMN `extra_text` TEXT")
    }
}

/**
 * Inventario (fase 5, entrega 1): los productos de stock y su libro de movimientos, las dos vacías. No borra nada:
 * clientes, pagos, ventas y fichajes quedan como estaban. Cada CREATE y los índices son copia del `createSql` de
 * `schemas/.../13.json`.
 */
val MIGRACION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `stock_products` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `unit` TEXT NOT NULL, " +
                "`cost_cents` INTEGER NOT NULL, `min_milli` INTEGER, `is_active` INTEGER NOT NULL, `created_ts` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `stock_movements` (`id` TEXT NOT NULL, `product_id` TEXT NOT NULL, `ts` INTEGER NOT NULL, " +
                "`business_date` TEXT NOT NULL, `kind` TEXT NOT NULL, `qty_milli` INTEGER NOT NULL, `unit_cost_cents` INTEGER, " +
                "`reason` TEXT, `note` TEXT, `by_id` TEXT NOT NULL, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`product_id`) REFERENCES `stock_products`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movements_product_id` ON `stock_movements` (`product_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movements_business_date` ON `stock_movements` (`business_date`)")
    }
}

/**
 * Escandallos (fase 5, entrega 2): la tabla `recipe_lines`, vacía, y la venta de cada movimiento de stock, null en
 * los que ya había. No borra nada: productos de stock y su libro quedan como estaban. El CREATE, el ALTER y los
 * índices son copia del `createSql` de `schemas/.../14.json`.
 */
val MIGRACION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `recipe_lines` (`format_id` TEXT NOT NULL, `stock_product_id` TEXT NOT NULL, " +
                "`qty_milli` INTEGER NOT NULL, PRIMARY KEY(`format_id`, `stock_product_id`), " +
                "FOREIGN KEY(`format_id`) REFERENCES `product_formats`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION , " +
                "FOREIGN KEY(`stock_product_id`) REFERENCES `stock_products`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recipe_lines_stock_product_id` ON `recipe_lines` (`stock_product_id`)")
        db.execSQL("ALTER TABLE `stock_movements` ADD COLUMN `sale_id` TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movements_sale_id` ON `stock_movements` (`sale_id`)")
    }
}

/**
 * Mermas y recuentos (fase 5, entrega 3): el recuento, la cuenta y el motivo de anulación de cada movimiento de
 * stock, null en los que ya había, y las tablas `stock_counts` y `stock_count_lines`, vacías. No borra nada: el
 * libro queda como estaba. Los ALTER, los CREATE y el índice son copia del `createSql` de `schemas/.../15.json`.
 */
val MIGRACION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `stock_movements` ADD COLUMN `count_id` TEXT")
        db.execSQL("ALTER TABLE `stock_movements` ADD COLUMN `void_reason_id` TEXT")
        db.execSQL("ALTER TABLE `stock_movements` ADD COLUMN `order_id` TEXT")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `stock_counts` (`id` TEXT NOT NULL, `state` TEXT NOT NULL, `started_ts` INTEGER NOT NULL, " +
                "`started_by` TEXT NOT NULL, `closed_ts` INTEGER, `closed_by` TEXT, `business_date` TEXT NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `stock_count_lines` (`count_id` TEXT NOT NULL, `product_id` TEXT NOT NULL, " +
                "`counted_milli` INTEGER, `counted_ts` INTEGER, `expected_milli` INTEGER, `unit_cost_cents` INTEGER, " +
                "PRIMARY KEY(`count_id`, `product_id`), " +
                "FOREIGN KEY(`count_id`) REFERENCES `stock_counts`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION , " +
                "FOREIGN KEY(`product_id`) REFERENCES `stock_products`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_count_lines_product_id` ON `stock_count_lines` (`product_id`)")
    }
}

/**
 * Número de operación de la tarjeta manual (fase 6, entrega 1): la tabla `card_op_refs`, vacía. No borra ni cambia
 * nada: las ventas y los movimientos del fiado quedan como estaban. El CREATE y el índice son copia del `createSql`
 * de `schemas/.../16.json`.
 */
val MIGRACION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `card_op_refs` (`id` TEXT NOT NULL, `origin` TEXT NOT NULL, `origin_id` TEXT NOT NULL, " +
                "`op_ref` TEXT, `ts` INTEGER NOT NULL, `employee_id` TEXT NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_op_refs_origin_origin_id` ON `card_op_refs` (`origin`, `origin_id`)")
    }
}

/**
 * Cobro con tarjeta integrado (fase 6, entrega 2): la tabla `card_payment_attempts`, vacía. No borra ni cambia nada.
 * El CREATE y los índices son copia del `createSql` de `schemas/.../17.json`.
 */
val MIGRACION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `card_payment_attempts` (`id` TEXT NOT NULL, `order_id` TEXT NOT NULL, " +
                "`order_version` INTEGER NOT NULL, `amount_cents` INTEGER NOT NULL, `provider` TEXT NOT NULL, " +
                "`client_ref` TEXT NOT NULL, `provider_ref` TEXT, `status` TEXT NOT NULL, `transaction_code` TEXT, " +
                "`decline_reason` TEXT, `resolution` TEXT, `sale_id` TEXT, `created_ts` INTEGER NOT NULL, " +
                "`updated_ts` INTEGER NOT NULL, `employee_id` TEXT NOT NULL, `resolved_by` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_payment_attempts_order_id_status` ON `card_payment_attempts` (`order_id`, `status`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_card_payment_attempts_client_ref` ON `card_payment_attempts` (`client_ref`)")
    }
}

/**
 * El disparador que impide descontar dos veces la misma venta del mismo producto (versión 18). No es un índice único
 * parcial a propósito: Room compara los índices de cada tabla con los de `@Entity`, que no admite parciales, y se
 * negaría a abrir la base tras migrar. Los disparadores no los compara. Busca por el índice de `sale_id`.
 */
internal const val SQL_VENTA_UNICA =
    "CREATE TRIGGER IF NOT EXISTS `tr_stock_movements_venta_unica` BEFORE INSERT ON `stock_movements` " +
        "WHEN NEW.`kind` = 'VENTA' AND NEW.`sale_id` IS NOT NULL AND EXISTS (SELECT 1 FROM `stock_movements` " +
        "WHERE `sale_id` = NEW.`sale_id` AND `product_id` = NEW.`product_id` AND `kind` = 'VENTA') " +
        "BEGIN SELECT RAISE(ABORT, 'La venta ya tiene descontado ese producto de stock'); END"

/**
 * Clasificación del stock y detalle del consumo (inventario, fase 1a): los maestros `stock_families` (15 familias) y
 * `locations` (4 ubicaciones) sembrados, `suppliers` y `stock_movement_details` vacías, la familia, el tipo, el
 * proveedor y la ubicación de cada producto de stock (los que ya había quedan en `MATERIA_PRIMA` y sin el resto) y el
 * rendimiento de cada línea de escandallo (1000 = sin merma). No borra ni recrea nada. Los CREATE, los ALTER y los
 * índices son copia del `createSql` de `schemas/.../18.json`.
 *
 * El disparador de [SQL_VENTA_UNICA] solo mira los apuntes nuevos: si el libro ya tuviera dos `VENTA` iguales, se
 * conservan y la migración termina igual.
 */
val MIGRACION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (tabla in listOf("stock_families", "suppliers", "locations")) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `$tabla` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                    "`sort_order` INTEGER NOT NULL, `is_active` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
        }
        sembrarMaestrosStock(db)
        db.execSQL("ALTER TABLE `stock_products` ADD COLUMN `family_id` TEXT")
        db.execSQL("ALTER TABLE `stock_products` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'MATERIA_PRIMA'")
        db.execSQL("ALTER TABLE `stock_products` ADD COLUMN `supplier_id` TEXT")
        db.execSQL("ALTER TABLE `stock_products` ADD COLUMN `location_id` TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_products_family_id` ON `stock_products` (`family_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_products_supplier_id` ON `stock_products` (`supplier_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_products_location_id` ON `stock_products` (`location_id`)")
        db.execSQL("ALTER TABLE `recipe_lines` ADD COLUMN `rendimiento_milli` INTEGER NOT NULL DEFAULT 1000")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `stock_movement_details` (`id` TEXT NOT NULL, `movement_id` TEXT NOT NULL, " +
                "`sale_line_id` TEXT, `order_line_id` TEXT, `format_id` TEXT, `stock_product_id` TEXT NOT NULL, " +
                "`qty_milli` INTEGER NOT NULL, `unit_cost_cents` INTEGER, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`movement_id`) REFERENCES `stock_movements`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION , " +
                "FOREIGN KEY(`stock_product_id`) REFERENCES `stock_products`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movement_details_movement_id` ON `stock_movement_details` (`movement_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movement_details_sale_line_id` ON `stock_movement_details` (`sale_line_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movement_details_order_line_id` ON `stock_movement_details` (`order_line_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movement_details_stock_product_id` ON `stock_movement_details` (`stock_product_id`)")
        db.execSQL(SQL_VENTA_UNICA)
    }
}

/**
 * Las 15 familias y las 4 ubicaciones del stock (versión 18). La llaman la migración 17 → 18 y el `onCreate` de una
 * base nueva, para que las dos acaben con las mismas filas. Idempotente (`INSERT OR IGNORE`).
 */
internal fun sembrarMaestrosStock(db: SupportSQLiteDatabase) {
    FAMILIAS_STOCK.forEachIndexed { i, nombre ->
        db.execSQL("INSERT OR IGNORE INTO `stock_families` VALUES (?, ?, ?, 1)", arrayOf<Any>("fam-stock-%02d".format(Locale.ROOT, i + 1), nombre, i + 1))
    }
    UBICACIONES_STOCK.forEachIndexed { i, (id, nombre) ->
        db.execSQL("INSERT OR IGNORE INTO `locations` VALUES (?, ?, ?, 1)", arrayOf<Any>(id, nombre, i + 1))
    }
}

private val FAMILIAS_STOCK = listOf(
    "Cervezas", "Bebidas sin alcohol", "Vinos", "Licores y destilados", "Cafetería", "Aperitivos y snacks",
    "Carnicería y casquería", "Charcutería", "Pescadería y marisco", "Huerta", "Huevos y lácteos", "Panadería",
    "Despensa y salsas", "Congelados y elaborados", "Consumibles y limpieza",
)

private val UBICACIONES_STOCK = listOf(
    "loc-almacen" to "Almacén", "loc-camara" to "Cámara", "loc-congelador" to "Congelador", "loc-barra" to "Barra",
)

/**
 * Carta en la web (0.11.0): la descripción, «fuera de carta» y «alérgenos revisados» de cada producto, si cada familia
 * se ve en la web, y la tabla `daily_offers`, vacía. Los productos que ya había quedan sin descripción, en carta y sin
 * revisar, y todas las familias a la vista. No borra ni recrea nada. Los ALTER, el CREATE y los índices son copia del
 * `createSql` de `schemas/.../19.json`.
 */
val MIGRACION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `products` ADD COLUMN `description` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `products` ADD COLUMN `off_menu` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `products` ADD COLUMN `allergens_reviewed` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `families` ADD COLUMN `web_visible` INTEGER NOT NULL DEFAULT 1")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `daily_offers` (`id` TEXT NOT NULL, `product_id` TEXT NOT NULL, `from_ts` INTEGER NOT NULL, " +
                "`until_ts` INTEGER NOT NULL, `marked_by` TEXT NOT NULL, `cleared_ts` INTEGER, `cleared_by` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_daily_offers_product_id` ON `daily_offers` (`product_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_daily_offers_until_ts` ON `daily_offers` (`until_ts`)")
    }
}
