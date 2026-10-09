package es.laterraza.tpv.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Base de datos local del TPV.
 *
 * ## Sin `fallbackToDestructiveMigration()`, y no por descuido
 *
 * La opción `fallbackToDestructiveMigration()` hace que Room, si no encuentra
 * una migración para la versión nueva, **borre la base entera y empiece de cero**.
 *
 * En un TPV eso significa que una actualización de la app puede borrar el day's
 * end, los tickets ya emitidos y los registros fiscales encadenados. Ese registro
 * fiscal borrado no se puede regenerar: la cadena de hashes del RRSIF quedaría
 * rota y los tickets ya impresos apuntarían a algo que ya no existe. No es un
 * bug recuperable, es pérdida de información fiscal.
 *
 * Por eso **cada cambio de esquema tiene que venir con su `Migration` escrita y
 * probada.** Si se olvida una, la app no arranca — y eso es lo correcto: es
 * mucho mejor no abrir el TPV que abrirlo con el histórico fiscal borrado.
 *
 * La primera versión no necesita migración (es la versión 1), pero el esquema
 * ya queda exportado a `app/schemas` para poder escribir la primera migración en
 * cuanto se añada algo.
 *
 * Ver docs/diseno/2026-10-09-terraza-tpv-design.md §6.3
 */
@Database(
    entities = [
        ProductEntity::class,
        SaleEntity::class,
        SaleLineEntity::class,
        CashShiftEntity::class,
        FiscalRecordEntity::class,
        OutboxEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class PosDatabase : RoomDatabase() {
    abstract fun products(): ProductDao
    abstract fun sales(): SaleDao
    abstract fun cashShifts(): CashShiftDao
    abstract fun fiscalRecords(): FiscalRecordDao
    abstract fun outbox(): OutboxDao
}