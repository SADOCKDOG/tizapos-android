package es.laterraza.tpv.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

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
        // Carta y sala (fase 1)
        FamilyEntity::class,
        ProductEntity::class,
        ProductFormatEntity::class,
        ProductAllergenEntity::class,
        NotePresetEntity::class,
        DiningAreaEntity::class,
        TableEntity::class,
        CourseEntity::class,
        PrepStationEntity::class,
        EmployeeEntity::class,
        // Cuentas (fase 1)
        VoidReasonEntity::class,
        OrderEntity::class,
        OrderLineEntity::class,
        StationTicketEntity::class,
        StationTicketLineEntity::class,
        // Ventas
        InvoiceSeriesEntity::class,
        SaleEntity::class,
        SaleLineEntity::class,
        SalePaymentEntity::class,
        AuditEventEntity::class,
        CashShiftEntity::class,
        FiscalRecordEntity::class,
        OutboxEntity::class,
        // Gestión de la carta (versión 2)
        ServiceSlotEntity::class,
        SlotUnavailableEntity::class,
        SoldOutEntity::class,
        SettingEntity::class,
        // Nombres de formato maestros (versión 3)
        FormatNameEntity::class,
        // Datos del bar (versión 5)
        IssuerVersionEntity::class,
        // Impresión (versión 7)
        PrinterEntity::class,
        PrintJobEntity::class,
        // Comanderas (versión 8)
        DeviceEntity::class,
        // Turno y arqueo (versión 9)
        CashMovementEntity::class,
        CashCountEntity::class,
        ZReportEntity::class,
        // Fichaje (versión 10)
        WorkPeriodEntity::class,
        // Fiado (versión 11)
        ClientAccountEntity::class,
        AccountMovementEntity::class,
        // Inventario (versión 13)
        StockProductEntity::class,
        StockMovementEntity::class,
        // Escandallos (versión 14)
        RecipeLineEntity::class,
        // Mermas y recuentos (versión 15)
        StockCountEntity::class,
        StockCountLineEntity::class,
        // Número de operación de la tarjeta manual (versión 16)
        CardOpRefEntity::class,
        // Intentos de cobro con tarjeta integrado (versión 17)
        CardPaymentAttemptEntity::class,
        // Clasificación del stock y detalle del consumo (versión 18)
        StockFamilyEntity::class,
        SupplierEntity::class,
        LocationEntity::class,
        StockMovementDetailEntity::class,
        // Platos fuera de carta que se ofrecen hoy (versión 19)
        DailyOfferEntity::class,
    ],
    // Versión 4: la cuenta guarda el nombre de su mesa (ver `MIGRACION_3_4`).
    // Versión 5: datos del bar en `issuer_versions` y emisor de cada venta (ver `MIGRACION_4_5`).
    // Versión 6: los pases se dan de baja con `courses.is_active` (ver `MIGRACION_5_6`).
    // Versión 7: impresoras y cola de impresión (ver `MIGRACION_6_7`).
    // Versión 8: comanderas emparejadas en `devices` (ver `MIGRACION_7_8`).
    // Versión 9: turno y arqueo; movimientos, recuento y Z de la caja (ver `MIGRACION_8_9`).
    // Versión 10: vigencia de los empleados y tramos de trabajo en `work_periods` (ver `MIGRACION_9_10`).
    // Versión 11: cuentas de cliente y sus movimientos del fiado (ver `MIGRACION_10_11`).
    // Versión 12: forma de pago, turno y justificante de los pagos de fiado, cliente de la venta «a cuenta» y
    // texto fijado del trabajo de impresión (ver `MIGRACION_11_12`).
    // Versión 13: productos de stock y su libro de movimientos (ver `MIGRACION_12_13`).
    // Versión 14: escandallos en `recipe_lines` y venta de cada movimiento de stock (ver `MIGRACION_13_14`).
    // Versión 15: mermas y recuentos: `count_id`, `void_reason_id` y `order_id` en `stock_movements`, y las tablas
    // `stock_counts` y `stock_count_lines` (ver `MIGRACION_14_15`).
    // Versión 16: números de operación de la tarjeta manual en `card_op_refs` (ver `MIGRACION_15_16`).
    // Versión 17: intentos de cobro con tarjeta integrado en `card_payment_attempts` (ver `MIGRACION_16_17`).
    // Versión 18: familias, proveedores y ubicaciones del stock; familia, tipo, proveedor y ubicación de cada producto de
    // stock; rendimiento de cada línea de escandallo y detalle del consumo en `stock_movement_details`
    // (ver `MIGRACION_17_18`).
    // Versión 19: descripción, fuera de carta y alérgenos revisados de cada producto, familias que se ven en la web y
    // ofertas del día en `daily_offers` (ver `MIGRACION_18_19`).
    // Toda subida de versión lleva su migración probada en `MigracionTest`; nunca destructive fallback.
    version = 19,
    exportSchema = true,
)
abstract class PosDatabase : RoomDatabase() {
    abstract fun catalog(): CatalogDao
    abstract fun orders(): OrderDao
    abstract fun audit(): AuditDao
    abstract fun sales(): SaleDao
    abstract fun cashShifts(): CashShiftDao
    abstract fun fiscalRecords(): FiscalRecordDao
    abstract fun outbox(): OutboxDao
    abstract fun gestion(): GestionDao
    abstract fun issuers(): IssuerDao
    abstract fun printers(): PrinterDao
    abstract fun printJobs(): PrintJobDao
    abstract fun personal(): PersonalDao
    abstract fun cuentasCliente(): CuentaClienteDao
    abstract fun stock(): StockDao
    abstract fun stockMasters(): StockMasterDao
    abstract fun stockMovements(): StockMovementDao
    abstract fun stockMovementDetails(): StockMovementDetailDao
    abstract fun recipeLines(): RecipeLineDao
    abstract fun stockCounts(): StockCountDao
    abstract fun cardOpRefs(): CardOpRefDao
    abstract fun cardPaymentAttempts(): CardPaymentAttemptDao

    companion object {
        const val NOMBRE_BASE = "terraza.db"

        /** Todas las migraciones, de la 1 a la versión actual; las mismas para la base y para una copia importada. */
        val MIGRACIONES: Array<Migration> = arrayOf(
            MIGRACION_1_2, MIGRACION_2_3, MIGRACION_3_4, MIGRACION_4_5, MIGRACION_5_6, MIGRACION_6_7, MIGRACION_7_8,
            MIGRACION_8_9, MIGRACION_9_10, MIGRACION_10_11, MIGRACION_11_12, MIGRACION_12_13, MIGRACION_13_14,
            MIGRACION_14_15, MIGRACION_15_16, MIGRACION_16_17, MIGRACION_17_18, MIGRACION_18_19,
        )

        /**
         * Al crear una base nueva, lo que la migración 17 → 18 deja en una migrada: el disparador que impide descontar
         * dos veces una venta del stock (fuera de `@Entity`) y los maestros sembrados del stock.
         */
        val ESTADO_INICIAL = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(SQL_VENTA_UNICA)
                sembrarMaestrosStock(db)
            }
        }

        @Volatile
        private var instancia: PosDatabase? = null

        /**
         * Abre (o devuelve) la base **cifrada**.
         *
         * El patrón es doble comprobación con [Volatile]: la app crea la base
         * desde varias hilos a la vez al arrancar, y sin esto se crearían varias
         * instancias — y con [Room.databaseBuilder] solo puede haber una abierta.
         *
         * No se cachea el `Context` que llega: se usa `applicationContext` para
         * no retener el de una Activity y evitar fugas de memoria.
         */
        fun obtener(context: Context): PosDatabase {
            return instancia ?: synchronized(this) {
                // sqlcipher-android no carga su librería nativa por su cuenta:
                // sin esto, la app se cierra al abrir la base (UnsatisfiedLinkError
                // en SQLiteConnection.nativeOpen). Cargarla dos veces no hace nada.
                System.loadLibrary("sqlcipher")
                instancia ?: Room
                    .databaseBuilder(
                        context.applicationContext,
                        PosDatabase::class.java,
                        NOMBRE_BASE,
                    )
                    .openHelperFactory(
                        SupportOpenHelperFactory(
                            PassphraseManager.claveEnBruto(PassphraseManager.obtener(context)),
                        ),
                    )
                    // Sigue sin haber fallbackToDestructiveMigration(), por el
                    // motivo del comentario de esta clase. La diferencia es que
                    // ahora, si falta una migración, la app falla al abrir la base
                    // en lugar de borrarla.
                    .addMigrations(*MIGRACIONES)
                    .addCallback(ESTADO_INICIAL)
                    .build()
                    .also { instancia = it }
            }
        }
    }
}