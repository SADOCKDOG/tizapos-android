package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Producto de la carta.
 *
 * El precio y el coste ya no están aquí: están en cada formato
 * ([ProductFormatEntity]), porque una tapa, un plato y una ración del mismo
 * producto cuestan distinto. Aquí queda lo común: el IVA, el puesto que lo
 * prepara y el pase en el que sale.
 *
 * El IVA es un porcentaje entero. Nunca [Double]: ver `Cents` para el porqué.
 * La conversión a los tipos del dominio ocurre en `data/repo/Mapeos.kt`.
 *
 * El índice sobre [barcode] es único porque dos productos con el mismo código
 * es un error de captura que hay que hacer visible, no resolver en silencio.
 *
 * No se borra nunca: las ventas antiguas lo referencian. Se archiva con
 * [isActive].
 *
 * Ver docs/superpowers/specs/2026-10-10-fase1-carta-mesas-cuentas-design.md §3.1
 */
@Entity(
    tableName = "products",
    foreignKeys = [
        ForeignKey(entity = FamilyEntity::class, parentColumns = ["id"], childColumns = ["family_id"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = PrepStationEntity::class, parentColumns = ["id"], childColumns = ["station_id"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = CourseEntity::class, parentColumns = ["id"], childColumns = ["default_course_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [
        Index(value = ["barcode"], unique = true),
        Index(value = ["family_id"]),
        Index(value = ["station_id"]),
        Index(value = ["default_course_id"]),
    ],
)
data class ProductEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "family_id")
    val familyId: String,

    @ColumnInfo(name = "name")
    val name: String,

    /** Tipo de IVA como porcentaje entero: 21, 10, 4 o 0. */
    @ColumnInfo(name = "vat_rate")
    val vatRate: Int,

    /** Puesto que lo prepara: cocina o barra. */
    @ColumnInfo(name = "station_id")
    val stationId: String,

    /** Pase en el que sale por defecto: bebidas, primeros, segundos, postres. */
    @ColumnInfo(name = "default_course_id")
    val defaultCourseId: String,

    /** Código de barras EAN/UPC leído por el lector. */
    @ColumnInfo(name = "barcode")
    val barcode: String? = null,

    /** Código QR propio, si el producto lo tiene. */
    @ColumnInfo(name = "qr_code")
    val qrCode: String? = null,

    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,

    @ColumnInfo(name = "is_active")
    val isActive: Boolean = true,

    @ColumnInfo(name = "description", defaultValue = "''")
    val description: String = "",

    /** Fuera de carta: solo se puede pedir los días que se ofrece ([DailyOfferEntity]). */
    @ColumnInfo(name = "off_menu", defaultValue = "0")
    val offMenu: Boolean = false,

    @ColumnInfo(name = "allergens_reviewed", defaultValue = "0")
    val allergensReviewed: Boolean = false,
)
