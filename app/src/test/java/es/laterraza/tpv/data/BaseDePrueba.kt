package es.laterraza.tpv.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.data.db.CourseEntity
import es.laterraza.tpv.data.db.DiningAreaEntity
import es.laterraza.tpv.data.db.EmployeeEntity
import es.laterraza.tpv.data.db.FamilyEntity
import es.laterraza.tpv.data.db.InvoiceSeriesEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.PrepStationEntity
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.data.db.ProductFormatEntity
import es.laterraza.tpv.data.db.TableEntity
import es.laterraza.tpv.data.db.VoidReasonEntity

/**
 * Base Room en memoria y **sin SQLCipher**: lo que se prueba es el esquema y las
 * consultas, no el cifrado, que ya cubre PassphraseManager en el dispositivo.
 */
fun baseEnMemoria(): PosDatabase =
    Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        PosDatabase::class.java,
    ).addCallback(PosDatabase.ESTADO_INICIAL).build()

/**
 * Carga en [db] los mismos datos que `domain/Ejemplos`: mismos identificadores,
 * precios y pases. Así una prueba de Room puede usar `Ejemplos.CANA.id` sin más.
 */
suspend fun cargarFixture(db: PosDatabase) {
    val c = db.catalog()
    c.insertFamilies(
        listOf(
            FamilyEntity("fam-bebidas", "Bebidas", sortOrder = 1),
            FamilyEntity("fam-varios", "Varios", sortOrder = 2),
            FamilyEntity("fam-carnes", "Carnes", sortOrder = 3),
        ),
    )
    c.insertCourses(
        listOf(
            CourseEntity("pase-bebidas", "Bebidas", sortOrder = 1, fireOnSend = true),
            CourseEntity("pase-primeros", "Primeros", sortOrder = 2, fireOnSend = true),
            CourseEntity("pase-segundos", "Segundos", sortOrder = 3, fireOnSend = false),
        ),
    )
    c.insertStations(
        listOf(
            PrepStationEntity("puesto-cocina", "Cocina", notifyBarOrders = true, isKitchen = true),
            PrepStationEntity("puesto-barra", "Barra", notifyBarOrders = false),
        ),
    )
    c.insertProducts(
        listOf(
            ProductEntity("prod-cana", "fam-bebidas", "Caña", 10, "puesto-barra", "pase-bebidas", sortOrder = 1),
            ProductEntity("prod-ensalada", "fam-varios", "Ensalada mixta", 10, "puesto-cocina", "pase-primeros", sortOrder = 1),
            ProductEntity("prod-secreto", "fam-carnes", "Secreto ibérico", 10, "puesto-cocina", "pase-segundos", sortOrder = 1),
        ),
    )
    c.insertFormats(
        listOf(
            ProductFormatEntity("fmt-cana", "prod-cana", "Caña", 150, null, sortOrder = 1, formatNameId = "fn-cana"),
            ProductFormatEntity("fmt-ensalada", "prod-ensalada", "Unidad", 800, 240, sortOrder = 1, formatNameId = "fn-unidad"),
            ProductFormatEntity("fmt-secreto-plato", "prod-secreto", "Plato", 900, null, sortOrder = 1, formatNameId = "fn-plato"),
            ProductFormatEntity("fmt-secreto-racion", "prod-secreto", "Ración", 1800, null, sortOrder = 2, formatNameId = "fn-racion"),
        ),
    )
    c.insertAreas(
        listOf(
            DiningAreaEntity("zona-interior", "Interior", hasTables = true, sortOrder = 1),
            DiningAreaEntity("zona-barra", "Barra", hasTables = false, sortOrder = 3),
        ),
    )
    c.insertTables(listOf(TableEntity("mesa-i1", "zona-interior", "I1", seats = 4, sortOrder = 1)))
    c.insertVoidReasons(
        listOf(
            VoidReasonEntity("vr-rotura", "Rotura o caída", "SI", requiresNote = false, sortOrder = 1),
            VoidReasonEntity("vr-error-pedir", "Error al pedir", "NO", requiresNote = false, sortOrder = 4),
            VoidReasonEntity("vr-cambio-idea", "El cliente cambió de idea", "SEGUN_ESTADO", requiresNote = false, sortOrder = 5),
            VoidReasonEntity("vr-otro", "Otro", "SEGUN_ESTADO", requiresNote = true, sortOrder = 7),
        ),
    )
    c.insertEmployees(listOf(EmployeeEntity("emp-encargado", "Encargado", role = "ENCARGADO")))
    db.sales().insertSeries(InvoiceSeriesEntity("T", "Facturas simplificadas", nextNumber = 1, isRectifying = false))
}
