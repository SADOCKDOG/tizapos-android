package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.EmployeeEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomEmpleadosRepository
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomEmpleadosRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomEmpleadosRepository

    @Before
    fun preparar() = runTest {
        db = baseEnMemoria()
        cargarFixture(db)
        repo = RoomEmpleadosRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `alta, PIN, cambios y lista ordenada`() = runTest {
        repo.insertar(Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO), "hash-1")
        val paco = repo.empleado("emp-paco")!!
        assertTrue(paco.tienePin)
        assertEquals(RolEmpleado.CAMARERO, paco.rol)
        assertEquals("hash-1", repo.pinHash("emp-paco"))
        repo.cambiarPin("emp-paco", "hash-2")
        assertEquals("hash-2", repo.pinHash("emp-paco"))
        repo.actualizar(paco.copy(activo = false))
        assertFalse(repo.empleado("emp-paco")!!.activo)
        assertEquals("emp-paco", repo.observar().first().last().id)
        assertNull(repo.empleado("emp-nadie"))
    }

    @Test
    fun `guarda y lee la vigencia`() = runTest {
        val desde = LocalDate.of(2026, 11, 8)
        val hasta = LocalDate.of(2026, 11, 30)
        repo.insertar(Empleado("emp-temp", "Temporal", RolEmpleado.CAMARERO, validoDesde = desde, validoHasta = hasta), "hash")
        val temp = repo.empleado("emp-temp")!!
        assertEquals(desde, temp.validoDesde)
        assertEquals(hasta, temp.validoHasta)

        repo.actualizar(temp.copy(validoDesde = desde.plusDays(1), validoHasta = null))
        assertEquals(desde.plusDays(1), repo.empleado("emp-temp")!!.validoDesde)
        assertNull(repo.empleado("emp-temp")!!.validoHasta)

        // Sin «Desde» (alta sin fecha o la semilla) se lee como «desde siempre».
        repo.insertar(Empleado("emp-siempre", "Siempre", RolEmpleado.CAMARERO), "hash")
        assertEquals(LocalDate.MIN, repo.empleado("emp-siempre")!!.validoDesde)
        assertEquals(LocalDate.MIN, repo.empleado("emp-encargado")!!.validoDesde)
        db.catalog().insertEmployees(listOf(EmployeeEntity("emp-vacio", "Vacío", role = "CAMARERO", validFrom = "")))
        assertEquals(LocalDate.MIN, repo.empleado("emp-vacio")!!.validoDesde)
    }
}
