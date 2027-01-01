package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Carta: familias, formatos, alérgenos y notas rápidas. El producto está en
// ProductEntity.kt. Ver la especificación de la fase 1, §3.1.

@Entity(tableName = "families")
data class FamilyEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
    /** Si la familia sale en la carta de la web. */
    @ColumnInfo(name = "web_visible", defaultValue = "1") val webVisible: Boolean = true,
)

/**
 * Forma de servir un producto: tapa, plato, ración, caña, jarra...
 *
 * [priceCents] lleva el IVA incluido. [costCents] es opcional hasta la fase 5.
 * [stockRatioMilli] es la fracción de la unidad de stock que gasta el formato,
 * en milésimas (con un barril de 1 L, la caña de 200 ml es 200); no se usa
 * hasta la fase 5.
 */
@Entity(
    tableName = "product_formats",
    foreignKeys = [
        ForeignKey(entity = ProductEntity::class, parentColumns = ["id"], childColumns = ["product_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["product_id"])],
)
data class ProductFormatEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "price_cents") val priceCents: Long,
    @ColumnInfo(name = "cost_cents") val costCents: Long?,
    @ColumnInfo(name = "stock_ratio_milli") val stockRatioMilli: Int? = null,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
    /** Id del maestro en `format_names`; `name` es copia, sincronizada al guardar el plato o renombrar el maestro. */
    @ColumnInfo(name = "format_name_id", defaultValue = "''") val formatNameId: String = "",
)

/** Nombre de formato maestro (Tapa, Media Ración, Plato…). Nunca se borra: `is_active = 0`. */
@Entity(tableName = "format_names")
data class FormatNameEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)

/** Uno de los 14 alérgenos del anexo II del Reglamento (UE) 1169/2011. */
@Entity(
    tableName = "product_allergens",
    primaryKeys = ["product_id", "allergen"],
    foreignKeys = [
        ForeignKey(entity = ProductEntity::class, parentColumns = ["id"], childColumns = ["product_id"], onDelete = ForeignKey.NO_ACTION),
    ],
)
data class ProductAllergenEntity(
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "allergen") val allergen: String,
    /** Un alérgeno quitado del plato se queda con [isActive] falso: la fila no se borra. */
    @ColumnInfo(name = "is_active", defaultValue = "1") val isActive: Boolean = true,
)

/** Nota rápida. Con [familyId] nulo vale para toda la carta. */
@Entity(
    tableName = "note_presets",
    foreignKeys = [
        ForeignKey(entity = FamilyEntity::class, parentColumns = ["id"], childColumns = ["family_id"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["family_id"])],
)
data class NotePresetEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "family_id") val familyId: String?,
    @ColumnInfo(name = "text") val text: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
)
