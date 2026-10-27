package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class EnviarDesdeComanderaTest {

    private val e = Escenario()
    private val paco = Actor("emp-paco", "dev-movil")

    private fun cana(id: String, cantidad: Int = 2) = LineaBorrador(id, Ejemplos.CANA.id, "fmt-cana", cantidad, null)

    @Test
    fun `añade las líneas con su UUID y las envía en una sola operación`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val r = e.enviarDesdeComandera(c.id, listOf(cana("l-1"), LineaBorrador("l-2", Ejemplos.SECRETO.id, "fmt-secreto-racion", 1, "poco hecho")), paco)
        assertEquals(listOf("l-1", "l-2"), r.lineas.map { it.id })
        assertTrue(r.lineas.none { it.estado == EstadoLinea.PENDIENTE })
        assertEquals("poco hecho", r.lineas[1].nota)
        assertTrue(e.cuentas.comandas.isNotEmpty())
        assertTrue(e.trabajos.flujo.value.isNotEmpty())
    }

    @Test
    fun `el actor de las líneas y de la comanda es el camarero del móvil`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val r = e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        assertEquals(paco, r.lineas.single().creadaPor)
        assertEquals(paco.empleadoId, e.cuentas.comandas.last().empleadoId)
    }

    @Test
    fun `repetir el mismo envío no duplica nada`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        val comandas = e.cuentas.comandas.size
        val r = e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        assertEquals(1, r.lineas.size)
        assertEquals(comandas, e.cuentas.comandas.size)
    }

    @Test
    fun `acepta aunque la cuenta haya cambiado mientras tanto`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val r = e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        assertEquals(2, r.lineas.size)
        assertTrue(r.lineas.none { it.estado == EstadoLinea.PENDIENTE })
    }

    @Test
    fun `con la cuenta cobrada o anulada responde CuentaCerrada y no toca nada`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (c.id to c.copy(estado = EstadoCuenta.ANULADA))
        try {
            e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
            fail()
        } catch (x: ErrorCuenta.CuentaCerrada) {
            assertEquals("Esta mesa ya se ha cobrado o anulado", x.message)
        }
        assertTrue(e.cuenta(c.id).lineas.isEmpty())
    }

    @Test
    fun `un plato agotado rechaza el bloque entero y dice qué línea`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.agotados.marcar(Agotado("ag-1", Ejemplos.SECRETO.id, e.reloj.ts, Long.MAX_VALUE, "emp-encargado"))
        try {
            e.enviarDesdeComandera(c.id, listOf(cana("l-1"), LineaBorrador("l-2", Ejemplos.SECRETO.id, "fmt-secreto-racion", 1, null)), paco)
            fail()
        } catch (x: ErrorCuenta.LineaNoDisponible) {
            assertEquals("l-2", x.lineaId)
        }
        assertTrue(e.cuenta(c.id).lineas.isEmpty())
        assertTrue(e.cuentas.comandas.isEmpty())
    }

    @Test(expected = ErrorCuenta.TransicionInvalida::class)
    fun `una cantidad fuera de 1 a 99 no se acepta`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.enviarDesdeComandera(c.id, listOf(cana("l-1", cantidad = 0)), paco)
    }

    @Test
    fun `abrir mesa con el actor del móvil`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 3, por = paco)
        assertEquals(paco, c.abiertaPor)
    }
}
