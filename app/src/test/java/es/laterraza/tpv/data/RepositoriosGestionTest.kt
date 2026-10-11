package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomAgotadosRepository
import es.laterraza.tpv.data.repo.RoomAjustesRepository
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.repo.RoomCalendarioRepository
import es.laterraza.tpv.data.repo.RoomCatalogRepository
import es.laterraza.tpv.data.repo.RoomGestionCartaRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.carta.Alergeno
import java.time.DayOfWeek
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RepositoriosGestionTest {

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
        runBlocking {
            cargarFixture(db)
            DatosDeReferencia.cargar(db)
        }
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `el calendario de partida y sus no disponibles`() = runBlocking<Unit> {
        val repo = RoomCalendarioRepository(db)
        val cal = repo.calendario()
        assertEquals(listOf("Comidas", "Cenas", "Fuera de servicio"), cal.franjas.map { it.nombre })
        assertEquals(DayOfWeek.entries.toSet(), cal.franja("franja-comidas")!!.dias)
        repo.cambiarNoDisponible("franja-cenas", "x", true)
        assertEquals(setOf("x"), repo.calendario().franja("franja-cenas")!!.noDisponibles)
        repo.cambiarNoDisponible("franja-cenas", "x", false)
        assertEquals(emptySet<String>(), repo.observar().first().franja("franja-cenas")!!.noDisponibles)
        repo.guardarFranja(cal.franja("franja-cenas")!!.copy(nombre = "Noches"))
        assertEquals("Noches", repo.calendario().franja("franja-cenas")!!.nombre)
    }

    @Test
    fun `agotados y ajustes`() = runBlocking<Unit> {
        val agotados = RoomAgotadosRepository(db)
        agotados.marcar(Agotado("a", "p", 0, 100, "emp-camarero"))
        assertEquals("a", agotados.vigente("p", 10)?.id)
        assertEquals(1, agotados.observarVigentes(10).first().size)
        agotados.quitar("a", 20, "emp-encargado")
        assertNull(agotados.vigente("p", 30))

        val ajustes = RoomAjustesRepository(db)
        assertEquals("1", ajustes.valor("waiters_can_mark_sold_out"))
        ajustes.guardar("waiters_can_mark_sold_out", "0")
        assertEquals("0", ajustes.observar("waiters_can_mark_sold_out").first())
    }

    @Test
    fun `editar un plato cambia sus formatos y alérgenos sin borrar filas`() = runBlocking<Unit> {
        val gestion = RoomGestionCartaRepository(db)
        val plato = gestion.carta().platos.first().producto
        val nuevo = plato.copy(
            nombre = plato.nombre + " editado",
            formatos = listOf(plato.formatos.first().copy(nombre = "Media")),
            alergenos = setOf(Alergeno("GLUTEN")),
        )
        gestion.guardarPlato(nuevo)
        val leido = RoomCatalogRepository(db).producto(plato.id)!!
        assertEquals(nuevo.nombre, leido.nombre)
        assertEquals(listOf("Media"), leido.formatos.map { it.nombre })
        assertEquals(setOf(Alergeno("GLUTEN")), leido.alergenos)

        gestion.guardarPlato(nuevo.copy(alergenos = emptySet()))
        assertEquals(emptySet<Alergeno>(), RoomCatalogRepository(db).producto(plato.id)!!.alergenos)
        val inactivos = db.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM product_allergens WHERE product_id = ? AND is_active = 0", arrayOf(plato.id))
            .use { it.moveToFirst(); it.getInt(0) }
        assertEquals(1, inactivos) // la fila sigue, inactiva

        gestion.activarPlato(plato.id, false)
        assertNull(RoomCatalogRepository(db).producto(plato.id))
        assertFalse(gestion.carta().platos.first { it.producto.id == plato.id }.activo)
    }

    @Test
    fun `registro reciente y última venta`() = runBlocking<Unit> {
        assertEquals(emptyList<Any>(), RoomAuditLog(db).recientes(5))
        assertNull(RoomSaleRepository(db).ultimaVentaTs())
    }
}
