package es.laterraza.tpv.application.cuenta

import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CobroImpresionTest {

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }

    private suspend fun preparada() = run {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        e.enviar(c.id, c.version)
    }

    @Test
    fun `cobrar encola primero el cajón y después el ticket`() = runTest {
        e.configurarCaja()
        val c = preparada()
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta
        val t = e.trabajos.flujo.value.filter { it.origenId == venta.id }
        assertEquals(listOf(TipoTrabajo.CAJON, TipoTrabajo.TICKET), t.map { it.tipo })
        assertTrue(t.all { it.puestoId == null && !it.esCopia && it.creadoTs == venta.ts && it.creadoPor == e.actor.empleadoId })
    }

    @Test
    fun `con la caja sin cajón solo se encola el ticket`() = runTest {
        e.configurarCaja(conCajon = false)
        val c = preparada()
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta
        val t = e.trabajos.flujo.value.filter { it.origenId == venta.id }
        assertEquals(listOf(TipoTrabajo.TICKET), t.map { it.tipo })
    }

    @Test
    fun `si el cobro falla no queda nada en la cola`() = runTest {
        val c = preparada()
        try {
            e.cobrar(c.id, c.version + 1, Cents.of(5))
            fail("debía fallar por versión")
        } catch (_: ErrorCuenta) {
        }
        assertTrue(e.trabajos.flujo.value.none { it.tipo == TipoTrabajo.TICKET || it.tipo == TipoTrabajo.CAJON })
    }
}
