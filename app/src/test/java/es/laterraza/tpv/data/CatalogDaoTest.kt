package es.laterraza.tpv.data

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import es.laterraza.tpv.data.db.InvoiceSeriesEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CatalogDaoTest {

    private lateinit var db: PosDatabase

    @Before
    fun abrir() = runBlocking {
        db = baseEnMemoria()
        cargarFixture(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `el fixture carga la carta, la sala y los motivos`() = runBlocking<Unit> {
        val c = db.catalog()
        assertEquals(3, c.countProducts())
        assertEquals(listOf("Plato", "Ración"), c.formatsOf("prod-secreto").map { it.name })
        assertEquals("zona-barra", c.barArea()?.id)
        assertEquals(listOf("vr-rotura", "vr-error-pedir", "vr-cambio-idea", "vr-otro"), c.voidReasons().map { it.id })
        assertEquals(listOf("I1"), c.observeTables().first().map { it.name })
    }

    @Test
    fun `un producto con una familia inexistente no entra`() = runBlocking<Unit> {
        esperaError<SQLiteConstraintException> {
            db.catalog().insertProducts(
                listOf(ProductEntity("prod-x", "fam-no-existe", "X", 10, "puesto-cocina", "pase-bebidas")),
            )
        }
        assertEquals(3, db.catalog().countProducts())
    }

    @Test
    fun `la serie avanza de uno en uno`() = runBlocking<Unit> {
        val s = db.sales()
        assertEquals(1L, s.nextNumber("T"))
        assertEquals(1, s.advanceSeries("T"))
        assertEquals(2L, s.nextNumber("T"))
        assertNull(s.nextNumber("R"))
    }

    @Test
    fun `los datos de referencia no se duplican ni se pisan al volver a insertarlos`() = runBlocking<Unit> {
        // Lo mismo que hará Inicializador en cada arranque: IGNORE, no ABORT.
        val c = db.catalog()
        c.insertVoidReasons(c.voidReasons())
        db.sales().insertSeries(InvoiceSeriesEntity("T", "Otra", nextNumber = 99, isRectifying = false))

        assertEquals(4, c.voidReasons().size)
        assertEquals(1L, db.sales().nextNumber("T"))
    }
}
