package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.ServiceSlotEntity
import es.laterraza.tpv.data.db.SettingEntity
import es.laterraza.tpv.data.db.SlotUnavailableEntity
import es.laterraza.tpv.data.db.SoldOutEntity
import es.laterraza.tpv.data.seed.DatosDeReferencia
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GestionDaoTest {

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
        runBlocking { cargarFixture(db) }
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `una base nueva trae las franjas y el ajuste de partida`() = runBlocking<Unit> {
        DatosDeReferencia.cargar(db)
        assertEquals(listOf("franja-comidas", "franja-cenas", "franja-fuera"), db.gestion().slots().map { it.id })
        assertEquals("1", db.gestion().setting("waiters_can_mark_sold_out"))
        DatosDeReferencia.cargar(db) // con IGNORE, una segunda vez no cambia nada
        assertEquals(3, db.gestion().slots().size)
    }

    @Test
    fun `guardar una franja dos veces la cambia sin duplicarla`() = runBlocking<Unit> {
        val f = ServiceSlotEntity("f-1", "Comidas", 127, 780, 990, hasKitchen = true, isDefault = false, sortOrder = 1)
        db.gestion().upsertSlot(f)
        db.gestion().upsertSlot(f.copy(endMin = 1000))
        assertEquals(1000, db.gestion().slot("f-1")!!.endMin)
    }

    @Test
    fun `quitar un no disponible no borra la fila`() = runBlocking<Unit> {
        db.gestion().insertUnavailableIgnore(SlotUnavailableEntity("f-1", "prod-secreto", isActive = true))
        db.gestion().setUnavailable("f-1", "prod-secreto", active = false)
        assertEquals(listOf(SlotUnavailableEntity("f-1", "prod-secreto", isActive = false)), db.gestion().unavailable())
    }

    @Test
    fun `el agotado vigente es el que no se ha quitado ni ha caducado`() = runBlocking<Unit> {
        db.gestion().insertSoldOut(SoldOutEntity("a-1", "prod-secreto", 0, 100, "emp-camarero"))
        assertEquals("a-1", db.gestion().activeSoldOut("prod-secreto", 50)?.id)
        assertNull(db.gestion().activeSoldOut("prod-secreto", 100))
        assertEquals(1, db.gestion().observeSoldOut(50).first().size)
        db.gestion().clearSoldOut("a-1", 60, "emp-encargado")
        assertNull(db.gestion().activeSoldOut("prod-secreto", 70))
    }

    @Test
    fun `el ajuste se cambia sin REPLACE`() = runBlocking<Unit> {
        db.gestion().upsertSetting(SettingEntity("waiters_can_mark_sold_out", "0"))
        db.gestion().upsertSetting(SettingEntity("waiters_can_mark_sold_out", "1"))
        assertEquals("1", db.gestion().observeSetting("waiters_can_mark_sold_out").first())
    }

    @Test
    fun `una familia dada de baja oculta sus platos`() = runBlocking<Unit> {
        val antes = db.catalog().observeProducts().first().size
        val familia = db.catalog().allProducts().first().familyId
        db.catalog().setFamilyActive(familia, false)
        assertTrue(db.catalog().observeProducts().first().size < antes)
        assertTrue(db.catalog().observeProducts().first().none { it.familyId == familia })
        assertEquals(antes, db.catalog().allProducts().size)
    }

    @Test
    fun `la última venta de una base vacía es nula y el registro reciente está vacío`() = runBlocking<Unit> {
        assertNull(db.sales().lastSaleTs())
        assertEquals(0, db.audit().recent(10).size)
    }
}
