package es.laterraza.tpv.data.seed

import es.laterraza.tpv.data.db.CourseEntity
import es.laterraza.tpv.data.db.DiningAreaEntity
import es.laterraza.tpv.data.db.FamilyEntity
import es.laterraza.tpv.data.db.FormatNameEntity
import es.laterraza.tpv.data.db.NotePresetEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.PrepStationEntity
import es.laterraza.tpv.data.db.ProductAllergenEntity
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.data.db.ProductFormatEntity
import es.laterraza.tpv.data.db.TableEntity
import javax.inject.Inject

/**
 * Carta y sala de ejemplo, solo en debug. Es genérica: la carta del bar está en
 * fotos que no van a git y llega de verdad el 12 de octubre. La caña, la
 * ensalada y el secreto son los de las pruebas (`Ejemplos`), con los mismos ids.
 */
class SemillaDebug @Inject constructor() : SemillaInicial {

    override suspend fun cargar(db: PosDatabase) {
        val c = db.catalog()
        c.insertAreas(
            listOf(
                DiningAreaEntity("zona-interior", "Interior", hasTables = true, sortOrder = 1),
                DiningAreaEntity("zona-terraza", "Terraza", hasTables = true, sortOrder = 2),
                DiningAreaEntity("zona-barra", "Barra", hasTables = false, sortOrder = 3),
            ),
        )
        c.insertTables(
            (1..5).map { TableEntity("mesa-i$it", "zona-interior", "I$it", seats = 4, sortOrder = it) } +
                (1..8).map { TableEntity("mesa-t$it", "zona-terraza", "T$it", seats = 4, sortOrder = it) },
        )
        c.insertStations(
            listOf(
                PrepStationEntity("puesto-cocina", "Cocina", notifyBarOrders = true, isKitchen = true),
                PrepStationEntity("puesto-barra", "Barra", notifyBarOrders = false),
            ),
        )
        // Provisional hasta la decisión abierta 6 de la especificación.
        c.insertCourses(
            listOf(
                CourseEntity("pase-bebidas", "Bebidas", sortOrder = 1, fireOnSend = true),
                CourseEntity("pase-primeros", "Primeros", sortOrder = 2, fireOnSend = true),
                CourseEntity("pase-segundos", "Segundos", sortOrder = 3, fireOnSend = false),
                CourseEntity("pase-postres", "Postres", sortOrder = 4, fireOnSend = false),
            ),
        )
        c.insertFamilies(
            listOf(
                FamilyEntity("fam-bebidas", "Bebidas", sortOrder = 1),
                FamilyEntity("fam-varios", "Varios", sortOrder = 2),
                FamilyEntity("fam-carnes", "Carnes", sortOrder = 3),
                FamilyEntity("fam-postres", "Postres", sortOrder = 4),
            ),
        )

        // Maestros de los ejemplos con los mismos ids que `Ejemplos.NOMBRES_FORMATO`; el resto se crean por nombre.
        db.gestion().insertFormatNamesIgnore(
            listOf(
                FormatNameEntity("fn-cana", "Caña", 4),
                FormatNameEntity("fn-racion", "Ración", 5),
                FormatNameEntity("fn-unidad", "Unidad", 6),
            ),
        )
        val nombres = ResolverNombresFormato(db.gestion().formatNames())
        val productos = mutableListOf<ProductEntity>()
        val formatos = mutableListOf<ProductFormatEntity>()

        // Un formato por producto salvo que se pasen varios: (id, nombre, céntimos, coste).
        fun producto(
            id: String, familia: String, nombre: String, puesto: String, pase: String, orden: Int,
            vararg fmt: Formato,
        ) {
            productos += ProductEntity(id, familia, nombre, 10, puesto, pase, sortOrder = orden)
            fmt.forEachIndexed { i, f ->
                formatos += ProductFormatEntity(f.id, id, f.nombre, f.precio, f.coste, sortOrder = i + 1, formatNameId = nombres.id(f.nombre))
            }
        }

        val barra = "puesto-barra"
        val cocina = "puesto-cocina"
        producto("prod-cana", "fam-bebidas", "Caña", barra, "pase-bebidas", 1, Formato("fmt-cana", "Caña", 150))
        producto("prod-refresco", "fam-bebidas", "Refresco", barra, "pase-bebidas", 2, Formato("fmt-refresco", "Lata", 220))
        producto("prod-agua", "fam-bebidas", "Agua", barra, "pase-bebidas", 3, Formato("fmt-agua", "Botella", 150))
        producto("prod-cafe", "fam-bebidas", "Café", barra, "pase-bebidas", 4, Formato("fmt-cafe", "Taza", 130))
        producto(
            "prod-vino", "fam-bebidas", "Vino de la casa", barra, "pase-bebidas", 5,
            Formato("fmt-vino-copa", "Copa", 250), Formato("fmt-vino-botella", "Botella", 1200),
        )
        producto("prod-copa", "fam-bebidas", "Copa", barra, "pase-bebidas", 6, Formato("fmt-copa", "Copa", 700))

        producto(
            "prod-ensalada", "fam-varios", "Ensalada mixta", cocina, "pase-primeros", 1,
            Formato("fmt-ensalada", "Unidad", 800, coste = 240),
        )
        producto(
            "prod-croquetas", "fam-varios", "Croquetas caseras", cocina, "pase-primeros", 2,
            Formato("fmt-croquetas-tapa", "Tapa", 300), Formato("fmt-croquetas-racion", "Ración", 900),
        )
        producto(
            "prod-bravas", "fam-varios", "Patatas bravas", cocina, "pase-primeros", 3,
            Formato("fmt-bravas-tapa", "Tapa", 250), Formato("fmt-bravas-racion", "Ración", 650),
        )

        producto(
            "prod-secreto", "fam-carnes", "Secreto ibérico", cocina, "pase-segundos", 1,
            Formato("fmt-secreto-plato", "Plato", 900), Formato("fmt-secreto-racion", "Ración", 1800),
        )
        producto(
            "prod-chuletillas", "fam-carnes", "Chuletillas de cordero", cocina, "pase-segundos", 2,
            Formato("fmt-chuletillas-racion", "Ración", 1600),
        )

        producto("prod-tarta", "fam-postres", "Tarta de queso", cocina, "pase-postres", 1, Formato("fmt-tarta", "Porción", 450))
        producto("prod-flan", "fam-postres", "Flan casero", cocina, "pase-postres", 2, Formato("fmt-flan", "Unidad", 400))

        c.insertProducts(productos)
        db.gestion().insertFormatNamesIgnore(nombres.nuevos)
        c.insertFormats(formatos)
        // Los de los ejemplos van sin alérgenos para que las pruebas los comparen tal cual.
        c.insertAllergens(
            listOf(
                ProductAllergenEntity("prod-croquetas", "GLUTEN"),
                ProductAllergenEntity("prod-croquetas", "LACTEOS"),
                ProductAllergenEntity("prod-croquetas", "HUEVOS"),
                ProductAllergenEntity("prod-tarta", "LACTEOS"),
                ProductAllergenEntity("prod-tarta", "HUEVOS"),
                ProductAllergenEntity("prod-tarta", "GLUTEN"),
                ProductAllergenEntity("prod-flan", "LACTEOS"),
                ProductAllergenEntity("prod-flan", "HUEVOS"),
            ),
        )
        c.insertNotes(
            listOf("Poco hecho", "Al punto", "Muy hecho", "Sin sal", "Sin cebolla", "Para compartir")
                .mapIndexed { i, texto -> NotePresetEntity("nota-${i + 1}", familyId = null, text = texto, sortOrder = i + 1) },
        )
    }

    private class Formato(val id: String, val nombre: String, val precio: Long, val coste: Long? = null)
}
