package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.EmployeeEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomTramosRepository
import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.Tramo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomTramosRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomTramosRepository

    private val dia7 = LocalDate.of(2026, 11, 7)
    private val dia8 = LocalDate.of(2026, 11, 8)
    private val dia9 = LocalDate.of(2026, 11, 9)
    private val hora = 3_600_000L

    private fun tramo(
        id: String,
        empleado: String = "emp-paco",
        jornada: LocalDate = dia8,
        entrada: Long = 10 * hora,
        salida: Long? = null,
    ) = Tramo(
        id = id,
        empleadoId = empleado,
        jornada = jornada,
        entrada = entrada,
        salida = salida,
        origen = OrigenTramo.FICHADO,
        relojSospechoso = false,
        sustituyeA = null,
        sustituido = false,
        estado = EstadoTramo.VIGENTE,
        motivo = null,
        nota = null,
        corregidoPor = null,
        corregidoTs = null,
    )

    @Before
    fun abrir() {
        db = baseEnMemoria()
        repo = RoomTramosRepository(db)
        runBlocking {
            cargarFixture(db)
            db.catalog().insertEmployees(
                listOf(
                    EmployeeEntity("emp-paco", "Paco", role = "CAMARERO"),
                    EmployeeEntity("emp-ana", "Ana", role = "CAMARERO"),
                ),
            )
        }
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `insertar, abierto y cerrar`() = runTest {
        assertNull(repo.abierto("emp-paco"))
        val t = tramo("t1").copy(relojSospechoso = true)
        repo.insertar(t)
        assertEquals(t, repo.tramo("t1"))
        assertEquals(t, repo.abierto("emp-paco"))
        assertNull(repo.abierto("emp-ana"))

        repo.cerrar("t1", 14 * hora, relojSospechoso = false)
        assertEquals(t.copy(salida = 14 * hora), repo.tramo("t1"))
        assertNull(repo.abierto("emp-paco"))
    }

    @Test
    fun `cerrar con el reloj sospechoso lo apunta en el tramo`() = runTest {
        repo.insertar(tramo("t1"))
        repo.cerrar("t1", 11 * hora, relojSospechoso = true)
        assertEquals(tramo("t1").copy(salida = 11 * hora, relojSospechoso = true), repo.tramo("t1"))
    }

    @Test
    fun `abierto da el más reciente y no los anulados ni sustituidos`() = runTest {
        repo.insertar(tramo("viejo", jornada = dia7, entrada = 1 * hora))
        repo.insertar(tramo("nuevo", entrada = 30 * hora))
        assertEquals("nuevo", repo.abierto("emp-paco")?.id)

        repo.marcarSustituido("nuevo")
        repo.insertar(
            tramo("nuevo-anulado", entrada = 30 * hora).copy(
                sustituyeA = "nuevo",
                estado = EstadoTramo.ANULADO,
                motivo = MotivoCorreccion.ERROR,
                corregidoPor = "emp-encargado",
                corregidoTs = 31 * hora,
            ),
        )
        assertEquals("viejo", repo.abierto("emp-paco")?.id)
    }

    @Test
    fun `vigentes excluye las versiones sustituidas y historial va de la original a la vigente`() = runTest {
        repo.insertar(tramo("v1", salida = 12 * hora))
        repo.marcarSustituido("v1")
        val v2 = tramo("v2", entrada = 9 * hora, salida = 12 * hora).copy(
            origen = OrigenTramo.FICHADO,
            sustituyeA = "v1",
            motivo = MotivoCorreccion.OTRO,
            nota = "llegó antes",
            corregidoPor = "emp-encargado",
            corregidoTs = 20 * hora,
        )
        repo.insertar(v2)
        repo.marcarSustituido("v2")
        val v3 = v2.copy(id = "v3", sustituyeA = "v2", estado = EstadoTramo.ANULADO, motivo = MotivoCorreccion.ERROR, nota = null)
        repo.insertar(v3)
        repo.insertar(tramo("otro", empleado = "emp-ana", salida = 11 * hora).copy(origen = OrigenTramo.ANADIDO))

        assertEquals(listOf("v3"), repo.vigentes("emp-paco", dia8, dia8).map { it.id })
        assertEquals(listOf("v3", "otro"), repo.vigentes(null, dia8, dia8).map { it.id })
        assertEquals(listOf("v3", "otro"), repo.observar(null, dia8, dia8).first().map { it.id })

        val esperado = listOf("v1", "v2", "v3")
        assertEquals(esperado, repo.historial("v1").map { it.id })
        assertEquals(esperado, repo.historial("v2").map { it.id })
        assertEquals(esperado, repo.historial("v3").map { it.id })
        assertEquals(v2.copy(sustituido = true), repo.historial("v3")[1])
        assertEquals(emptyList<Tramo>(), repo.historial("no-existe"))
    }

    @Test
    fun `el rango es por jornada, con los dos extremos incluidos`() = runTest {
        repo.insertar(tramo("d7", jornada = dia7, entrada = 1 * hora, salida = 2 * hora))
        repo.insertar(tramo("d8", jornada = dia8, entrada = 25 * hora, salida = 26 * hora))
        repo.insertar(tramo("d9", jornada = dia9, entrada = 49 * hora, salida = 50 * hora))
        repo.insertar(tramo("d9-ana", empleado = "emp-ana", jornada = dia9, entrada = 48 * hora, salida = 50 * hora))

        assertEquals(listOf("d7", "d8"), repo.vigentes("emp-paco", dia7, dia8).map { it.id })
        assertEquals(listOf("d8", "d9"), repo.vigentes("emp-paco", dia8, dia9).map { it.id })
        assertEquals(listOf("d9-ana", "d9"), repo.vigentes(null, dia9, dia9).map { it.id })
        assertEquals(listOf("d8"), repo.observar("emp-paco", dia8, dia8).first().map { it.id })
        assertEquals(emptyList<Tramo>(), repo.vigentes("emp-paco", dia9.plusDays(1), dia9.plusDays(5)))
    }

    @Test
    fun `ultimoTs es la hora más tardía guardada en los tramos`() = runTest {
        assertNull(repo.ultimoTs())
        repo.insertar(tramo("a", entrada = 10 * hora, salida = 12 * hora))
        assertEquals(12 * hora, repo.ultimoTs())
        repo.insertar(tramo("b", empleado = "emp-ana", entrada = 13 * hora))
        assertEquals(13 * hora, repo.ultimoTs())
        repo.insertar(tramo("c", jornada = dia7, entrada = 1 * hora, salida = 2 * hora).copy(corregidoPor = "emp-encargado", corregidoTs = 15 * hora))
        assertEquals(15 * hora, repo.ultimoTs())
    }

    @Test(expected = IllegalStateException::class)
    fun `cerrar un tramo ya cerrado falla`() = runTest {
        repo.insertar(tramo("t", salida = 12 * hora))
        repo.cerrar("t", 13 * hora, relojSospechoso = false)
    }

    @Test(expected = IllegalStateException::class)
    fun `marcar sustituido dos veces falla`() = runTest {
        repo.insertar(tramo("t", salida = 12 * hora))
        repo.marcarSustituido("t")
        repo.marcarSustituido("t")
    }
}
