package es.laterraza.tpv.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import es.laterraza.tpv.domain.carta.normalizar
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
 * 2 → 3: nombres de formato maestros. Crea `format_names` con los tres fijos
 * (Tapa, Media Ración, Plato) y, en orden alfabético, un maestro por cada otro
 * nombre que ya use la carta (comparando con `normalizar`, que entiende tildes:
 * `lower()` de SQLite no las entiende). Cada formato apunta a su maestro; ninguno
 * queda vacío. Las líneas ganan familia y maestro: se rellenan solo las de cuentas
 * ABIERTA o PRECUENTA; las cobradas y las ventas son histórico y quedan a NULL.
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
        val nuevos = formatos.map { it.second.trim() }
            .filter { normalizar(it) !in maestros }
            .groupBy { normalizar(it) }
            .toSortedMap()
        var orden = 4
        nuevos.forEach { (clave, escritos) ->
            val id = UUID.randomUUID().toString().replace("-", "")
            db.execSQL("INSERT INTO `format_names` VALUES (?, ?, ?, 1)", arrayOf<Any>(id, escritos.min(), orden++))
            maestros[clave] = id
        }
        formatos.forEach { (id, nombre) ->
            db.execSQL("UPDATE `product_formats` SET `format_name_id` = ? WHERE `id` = ?", arrayOf<Any>(maestros.getValue(normalizar(nombre)), id))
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
