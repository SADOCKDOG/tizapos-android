package es.laterraza.tpv.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
