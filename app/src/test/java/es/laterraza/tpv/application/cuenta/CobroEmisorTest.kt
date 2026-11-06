package es.laterraza.tpv.application.cuenta

import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CobroEmisorTest {

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }

    private suspend fun cobrarUnaCana() = run {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        e.cobrar(c.id, c.version, Cents.of(5)).venta
    }

    @Test
    fun `sin datos del bar la venta queda sin emisor`() = runTest {
        assertNull(cobrarUnaCana().emisorId)
    }

    @Test
    fun `la venta guarda el emisor vigente al cobrar`() = runTest {
        e.emisores.insertar(Ejemplos.EMISOR)
        val venta = cobrarUnaCana()
        assertEquals(Ejemplos.EMISOR.id, venta.emisorId)
        assertEquals(Ejemplos.EMISOR.id, e.ventas.venta(venta.id)!!.emisorId)
    }
}
