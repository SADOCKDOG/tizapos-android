package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EscandallosCasosTest {

    private val e = Escenario().apply {
        runBlocking {
            stock.insertar(ProductoStock(BARRIL, "Cerveza barril", UnidadStock.L, Cents(250), null, activo = true, creadoTs = Ejemplos.T0))
            stock.insertar(ProductoStock(LIMON, "Limón", UnidadStock.UD, Cents(10), null, activo = true, creadoTs = Ejemplos.T0))
            stock.insertar(ProductoStock(VIEJO, "Barril viejo", UnidadStock.L, Cents(200), null, activo = false, creadoTs = Ejemplos.T0))
        }
    }
    private val guardar = GuardarEscandallo(e.tx, e.escandallos, e.stock, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
    private val consultar = ConsultarEscandallos(e.escandallos)

    private fun eventos() = e.auditoria.eventos.filter { it.tipo == TipoEvento.ESCANDALLO_CAMBIADO }

    @Test
    fun `solo el encargado guarda un escandallo`() = runTest {
        esperaError<ErrorCuenta.SinPermiso> { guardar(CANA, listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        assertTrue(e.escandallos.todos().isEmpty())
        assertTrue(eventos().isEmpty())
    }

    @Test
    fun `un formato que no existe no se guarda`() = runTest {
        e.comoEncargado {
            esperaError<ErrorCuenta.NoEncontrado> { guardar("fmt-x", listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        }
        assertTrue(e.escandallos.todos().isEmpty())
    }

    @Test
    fun `rechaza los errores del escandallo, cada uno en el campo de su producto`() = runTest {
        val error = e.comoEncargado {
            esperaError<ErrorCuenta.DatosNoValidos> {
                guardar(
                    CANA,
                    listOf(
                        LineaEscandallo(BARRIL, Milesimas(0)),
                        LineaEscandallo(LIMON, Milesimas(500)),
                        LineaEscandallo(VIEJO, Milesimas(200)),
                        LineaEscandallo(LIMON, Milesimas(1_000)),
                    ),
                )
            }
        }
        assertEquals(
            listOf(
                ErrorCampo(BARRIL, "La cantidad de «Cerveza barril» no es válida."),
                ErrorCampo(LIMON, "La cantidad de «Limón» no es válida."),
                ErrorCampo(LIMON, "«Limón» está repetido."),
                ErrorCampo(VIEJO, "«Barril viejo» está de baja."),
            ).sortedBy { it.texto },
            error.errores.sortedBy { it.texto },
        )
        assertTrue(e.escandallos.todos().isEmpty())
        assertTrue(eventos().isEmpty())
    }

    @Test
    fun `guarda el escandallo y deja el antes y el después en el Registro`() = runTest {
        e.comoEncargado { guardar(CANA, listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        e.reloj.ts += 1_000
        e.comoEncargado { guardar(CANA, listOf(LineaEscandallo(BARRIL, Milesimas(250)), LineaEscandallo(LIMON, Milesimas(1_000)))) }

        assertEquals(listOf(LineaEscandallo(BARRIL, Milesimas(250)), LineaEscandallo(LIMON, Milesimas(1_000))), consultar.de(CANA))
        val (primero, segundo) = eventos()
        assertEquals(TipoEntidad.FORMATO, primero.tipoEntidad)
        assertEquals(CANA, primero.entidadId)
        assertEquals(ENCARGADO_ID, primero.empleadoId)
        assertEquals(Ejemplos.CANA.id, primero.datos["productoId"])
        assertEquals("", primero.datos["antes"])
        assertEquals("$BARRIL=200", primero.datos["despues"])
        assertEquals("$BARRIL=200", segundo.datos["antes"])
        assertEquals("$BARRIL=250,$LIMON=1000", segundo.datos["despues"])
        assertEquals(e.reloj.ts, segundo.ts)
    }

    @Test
    fun `sin cambios no escribe`() = runTest {
        e.comoEncargado { guardar(CANA, listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        e.comoEncargado { guardar(CANA, listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        e.comoEncargado { guardar("fmt-secreto-plato", emptyList()) }
        assertEquals(1, eventos().size)
    }

    @Test
    fun `vaciarlo quita el escandallo`() = runTest {
        e.comoEncargado { guardar(CANA, listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        e.comoEncargado { guardar(CANA, emptyList()) }
        assertEquals(emptyList<LineaEscandallo>(), consultar.de(CANA))
        assertEquals("", eventos().last().datos["despues"])
    }

    @Test
    fun `consultar observa todos los escandallos`() = runTest {
        e.comoEncargado { guardar(CANA, listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        assertEquals(mapOf(CANA to listOf(LineaEscandallo(BARRIL, Milesimas(200)))), consultar.observar().first())
    }

    private companion object {
        const val CANA = "fmt-cana"
        const val BARRIL = "stk-barril"
        const val LIMON = "stk-limon"
        const val VIEJO = "stk-viejo"
    }

    private suspend fun noAdmite(formatoId: String) {
        e.comoEncargado {
            esperaError<ErrorCuenta.NoEncontrado> { guardar(formatoId, listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        }
        assertTrue(e.escandallos.todos().isEmpty())
        assertTrue(eventos().isEmpty())
    }

    @Test
    fun `un plato de baja no admite escandallo`() = runTest {
        e.gestionCarta.activarPlato(Ejemplos.SECRETO.id, false)
        noAdmite("fmt-secreto-plato")
    }

    @Test
    fun `un formato de baja de un plato activo no admite escandallo`() = runTest {
        e.gestionCarta.guardarPlato(Ejemplos.SECRETO.copy(formatos = Ejemplos.SECRETO.formatos.take(1)))
        noAdmite("fmt-secreto-racion")
        e.comoEncargado { guardar("fmt-secreto-plato", listOf(LineaEscandallo(BARRIL, Milesimas(200)))) }
        assertEquals(1, eventos().size)
    }

    @Test
    fun `un plato con todos sus formatos de baja no admite escandallo`() = runTest {
        val carta = e.gestionCarta.flujo.value
        e.gestionCarta.flujo.value = carta.copy(
            platos = carta.platos.map { if (it.producto.id == Ejemplos.SECRETO.id) it.copy(formatosDeBaja = true) else it },
        )
        noAdmite("fmt-secreto-plato")
    }
}
