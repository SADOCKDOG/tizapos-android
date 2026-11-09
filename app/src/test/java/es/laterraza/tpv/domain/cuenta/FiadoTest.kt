package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FiadoTest {

    private fun alta(clienteId: String = "c1", importe: Cents = Cents.of(10), id: String = "m1") =
        MovimientoFiado(
            id = id,
            clienteId = clienteId,
            tipo = TipoMovimientoFiado.ALTA,
            importe = importe,
            ventaId = "v1",
            ts = 100L,
            empleadoId = "e1",
        )

    private fun pago(clienteId: String = "c1", importe: Cents = Cents.of(4), id: String = "m2") =
        MovimientoFiado(
            id = id,
            clienteId = clienteId,
            tipo = TipoMovimientoFiado.PAGO,
            importe = importe,
            ventaId = "v2",
            ts = 200L,
            empleadoId = "e1",
        )

    @Test
    fun `el alta suma y el pago resta del saldo`() {
        val saldo = saldo(listOf(alta(importe = Cents.of(10)), pago(importe = Cents.of(4))))
        assertEquals(Cents.of(6), saldo)
    }

    @Test
    fun `al saldar todo el saldo queda a cero`() {
        val movimientos = listOf(alta(importe = Cents.of(10)), pago(importe = Cents.of(10)))
        assertEquals(Cents.ZERO, saldo(movimientos))
    }

    @Test
    fun `un pago mayor que el saldo se rechaza`() {
        val error = esperaError<ErrorCuenta.TransicionInvalida> {
            saldo(listOf(alta(importe = Cents.of(10)), pago(importe = Cents.of(12))))
        }
        assertTrue(error.message!!.contains("supera el saldo"))
    }

    @Test
    fun `un pago sin altas también se rechaza`() {
        esperaError<ErrorCuenta.TransicionInvalida> {
            saldo(listOf(pago(importe = Cents.of(1))))
        }
    }

    @Test
    fun `el importe de un alta tiene que ser positivo`() {
        esperaError<ErrorCuenta.TransicionInvalida> {
            alta(importe = Cents.ZERO)
        }
        esperaError<ErrorCuenta.TransicionInvalida> {
            alta(importe = Cents(-50))
        }
    }

    @Test
    fun `el importe de un pago tiene que ser positivo`() {
        esperaError<ErrorCuenta.TransicionInvalida> {
            pago(importe = Cents.ZERO)
        }
        esperaError<ErrorCuenta.TransicionInvalida> {
            pago(importe = Cents(-50))
        }
    }

    @Test
    fun `la cuenta de cliente necesita nombre`() {
        esperaError<ErrorCuenta.TransicionInvalida> {
            CuentaCliente(id = "c1", nombre = "   ")
        }
    }

    @Test
    fun `la cuenta de cliente nueva está activa y sin apodo por defecto`() {
        val cliente = CuentaCliente(id = "c1", nombre = "Paco")
        assertEquals("Paco", cliente.nombre)
        assertTrue(cliente.activa)
        assertNull(cliente.apodo)
    }

    @Test
    fun `los movimientos se filtran por cliente para calcular su saldo`() {
        val movimientos = listOf(
            alta(clienteId = "c1", importe = Cents.of(10), id = "m1"),
            alta(clienteId = "c2", importe = Cents.of(20), id = "m3"),
            pago(clienteId = "c1", importe = Cents.of(3), id = "m2"),
        )
        assertEquals(2, movimientosDe("c1", movimientos).size)
        assertEquals(Cents.of(7), saldoDe("c1", movimientos))
        assertEquals(Cents.of(20), saldoDe("c2", movimientos))
    }
}
