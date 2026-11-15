package es.laterraza.tpv.application

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * La transacción de las pruebas deshace como Room: si el bloque lanza, lo que se escribió dentro en las
 * ventas, las cuentas, el libro de clientes, la cola de impresión, el stock y los escandallos desaparece, y los números gastados
 * (serie T y justificantes) vuelven a estar libres.
 */
class FakeTransaccionTest {

    private fun venta(id: String, numero: Long): Venta {
        val cuenta = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(Ejemplos.CANA))
        return Venta.deCuenta(cuenta, id, "T", numero, Ejemplos.T0, Ejemplos.ACTOR, Pago(MetodoPago.A_CUENTA, cuenta.total(), null, null), Ejemplos.ids())
    }

    private fun movimiento(id: String, clienteId: String, tipo: TipoMovimientoFiado, justificante: Long? = null) = MovimientoFiado(
        id = id, clienteId = clienteId, tipo = tipo, importe = Cents.of(1), ventaId = null, ts = Ejemplos.T0,
        empleadoId = Ejemplos.ACTOR.empleadoId,
        formaPago = if (tipo == TipoMovimientoFiado.PAGO) MetodoPago.EFECTIVO else null,
        justificante = justificante,
    )

    private fun producto(id: String) = ProductoStock(id, "Producto $id", UnidadStock.UD, Cents(50), null, true, Ejemplos.T0)

    private fun entrada(id: String, productoId: String) = MovimientoStock(
        id, productoId, Ejemplos.T0, LocalDate.of(2026, 11, 12), TipoMovimientoStock.ENTRADA, Milesimas(2_000), Cents(50),
        null, null, Ejemplos.ACTOR.empleadoId,
    )

    /** Escribe un poco en cada repositorio que participa en el fiado, el cobro y el inventario. */
    private suspend fun Escenario.escribirDeTodo(sufijo: String) {
        val numero = ventas.siguienteNumero("T")
        ventas.registrar(venta("venta-$sufijo", numero))
        cuentas.insertar(Ejemplos.barra().copy(id = "cuenta-$sufijo"))
        clientes.insertar(CuentaCliente("cliente-$sufijo", "Cliente $sufijo"), Ejemplos.T0, Ejemplos.ACTOR.empleadoId)
        clientes.insertarMovimiento(movimiento("alta-$sufijo", "cliente-$sufijo", TipoMovimientoFiado.ALTA))
        clientes.insertarMovimiento(movimiento("pago-$sufijo", "cliente-$sufijo", TipoMovimientoFiado.PAGO, clientes.siguienteJustificante()))
        trabajos.insertar(listOf(TrabajoImpresion.deCaja("trabajo-$sufijo", TipoTrabajo.TICKET, "venta-$sufijo", Ejemplos.T0, Ejemplos.ACTOR.empleadoId)))
        stock.insertar(producto("stock-$sufijo"))
        stock.insertarMovimiento(entrada("entrada-$sufijo", "stock-$sufijo"))
        escandallos.guardar("formato-$sufijo", listOf(LineaEscandallo("stock-$sufijo", Milesimas(1_000))))
    }

    @Test
    fun `si el bloque lanza se deshace todo lo escrito dentro`() = runTest {
        val e = Escenario()
        e.tx.ejecutar { e.escribirDeTodo("antes") }

        val resultado = runCatching {
            e.tx.ejecutar {
                e.escribirDeTodo("dentro")
                error("Se ha caído la luz")
            }
        }

        assertTrue(resultado.isFailure)
        assertEquals(setOf("venta-antes"), e.ventas.ventas.keys)
        assertNull(e.cuentas.cuenta("cuenta-dentro"))
        assertNotNull(e.cuentas.cuenta("cuenta-antes"))
        assertEquals(listOf("cliente-antes"), e.clientes.todos().map { it.id })
        assertEquals(listOf("alta-antes", "pago-antes"), e.clientes.guardados.map { it.id })
        assertEquals(listOf("trabajo-antes"), e.trabajos.flujo.value.map { it.id })
        assertEquals(listOf("stock-antes"), e.stock.todos().map { it.id })
        assertEquals(listOf("entrada-antes"), e.stock.guardados.map { it.id })
        assertEquals(Milesimas(0), e.stock.existencias("stock-dentro"))
        assertEquals(setOf("formato-antes"), e.escandallos.todos().keys)
        // Los números que se gastaron dentro vuelven a estar libres.
        assertEquals(2L, e.ventas.siguienteNumero("T"))
        assertEquals(2L, e.clientes.siguienteJustificante())
    }

    @Test
    fun `si el bloque termina bien se queda todo`() = runTest {
        val e = Escenario()
        e.tx.ejecutar { e.escribirDeTodo("a") }
        e.tx.ejecutar { e.escribirDeTodo("b") }

        assertEquals(setOf("venta-a", "venta-b"), e.ventas.ventas.keys)
        assertEquals(listOf(1L, 2L), e.clientes.guardados.mapNotNull { it.justificante })
        assertEquals(2, e.trabajos.flujo.value.size)
        assertEquals(listOf("entrada-a", "entrada-b"), e.stock.guardados.map { it.id })
        assertEquals(setOf("formato-a", "formato-b"), e.escandallos.todos().keys)
    }

    @Test
    fun `una transacción dentro de otra se deshace con la de fuera`() = runTest {
        val e = Escenario()

        val resultado = runCatching {
            e.tx.ejecutar {
                e.tx.ejecutar { e.escribirDeTodo("dentro") }
                error("Falla después")
            }
        }

        assertTrue(resultado.isFailure)
        assertTrue(e.ventas.ventas.isEmpty())
        assertTrue(e.clientes.guardados.isEmpty())
        assertTrue(e.trabajos.flujo.value.isEmpty())
        assertTrue(e.stock.todos().isEmpty())
        assertTrue(e.stock.guardados.isEmpty())
        assertTrue(e.escandallos.todos().isEmpty())
        assertEquals(1L, e.ventas.siguienteNumero("T"))
    }
}
