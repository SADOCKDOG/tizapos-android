package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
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
    fun `el total pendiente suma lo que debe cada cliente y cuenta a cuántos`() {
        val libro = listOf(
            alta("c1", Cents.of(10), "a1"), pago("c1", Cents.of(4), "p1"),
            alta("c2", Cents.of(5), "a2"),
            alta("c3", Cents.of(3), "a3"), pago("c3", Cents.of(3), "p3"),
        )
        assertEquals(TotalFiado(Cents.of(11), clientesConDeuda = 2), totalFiado(libro))
    }

    @Test
    fun `sin movimientos no se debe nada`() {
        assertEquals(TotalFiado(Cents.ZERO, 0), totalFiado(emptyList()))
        assertEquals("Ningún cliente con deuda", totalFiado(emptyList()).textoClientes())
    }

    @Test
    fun `un libro que no cuadra no suma y se cuenta aparte`() {
        val libro = listOf(alta("c1", Cents.of(10), "a1"), pago("c2", Cents.of(5), "p2"))
        assertEquals(TotalFiado(Cents.of(10), clientesConDeuda = 1, porRevisar = 1), totalFiado(libro))
    }

    @Test
    fun `el texto de cuántos deben va en singular y en plural`() {
        assertEquals("1 cliente con deuda", TotalFiado(Cents.of(1), 1).textoClientes())
        assertEquals("4 clientes con deuda", TotalFiado(Cents.of(9), 4).textoClientes())
    }

    @Test
    fun `el alta suma y el pago resta del saldo`() {
        val estado = estadoSaldo(listOf(alta(importe = Cents.of(10)), pago(importe = Cents.of(4))))
        assertEquals(EstadoSaldo.Correcto(Cents.of(6)), estado)
    }

    @Test
    fun `al saldar todo el saldo queda a cero`() {
        val movimientos = listOf(alta(importe = Cents.of(10)), pago(importe = Cents.of(10)))
        assertEquals(EstadoSaldo.Correcto(Cents.ZERO), estadoSaldo(movimientos))
    }

    @Test
    fun `sin movimientos el saldo es cero`() {
        assertEquals(EstadoSaldo.Correcto(Cents.ZERO), estadoSaldo(emptyList()))
    }

    @Test
    fun `el saldo es el mismo con los movimientos en cualquier orden`() {
        // El reloj de la tablet puede retroceder: un pago puede quedar con hora anterior a su alta.
        val a1 = alta(importe = Cents.of(10), id = "m1").copy(ts = 300L)
        val a2 = alta(importe = Cents.of(5), id = "m3").copy(ts = 100L)
        val p1 = pago(importe = Cents.of(12), id = "m2").copy(ts = 50L)
        val esperado = EstadoSaldo.Correcto(Cents.of(3))
        val ordenes = listOf(
            listOf(a1, a2, p1), listOf(a1, p1, a2), listOf(a2, a1, p1),
            listOf(a2, p1, a1), listOf(p1, a1, a2), listOf(p1, a2, a1),
        )
        ordenes.forEach { assertEquals(esperado, estadoSaldo(it)) }
    }

    @Test
    fun `si el saldo sale negativo queda por revisar y no lanza`() {
        assertEquals(
            EstadoSaldo.PorRevisar,
            estadoSaldo(listOf(alta(importe = Cents.of(10)), pago(importe = Cents.of(12)))),
        )
        assertEquals(EstadoSaldo.PorRevisar, estadoSaldo(listOf(pago(importe = Cents.of(1)))))
    }

    @Test
    fun `los pagos guardan su forma de pago, el turno y el justificante`() {
        val p = pago().copy(formaPago = MetodoPago.TARJETA_MANUAL, turnoId = "turno-1", justificante = 7L)
        assertEquals(MetodoPago.TARJETA_MANUAL, p.formaPago)
        assertEquals("turno-1", p.turnoId)
        assertEquals(7L, p.justificante)
        // Los pagos anteriores al esquema 12 no tienen nada de eso y se siguen leyendo.
        val antiguo = pago()
        assertNull(antiguo.formaPago)
        assertNull(antiguo.turnoId)
        assertNull(antiguo.justificante)
    }

    @Test
    fun `un alta no lleva forma de pago, turno ni justificante`() {
        esperaError<ErrorCuenta.TransicionInvalida> { alta().copy(formaPago = MetodoPago.EFECTIVO) }
        esperaError<ErrorCuenta.TransicionInvalida> { alta().copy(turnoId = "turno-1") }
        esperaError<ErrorCuenta.TransicionInvalida> { alta().copy(justificante = 1L) }
    }

    @Test
    fun `un pago no se paga a cuenta y su justificante es positivo`() {
        esperaError<ErrorCuenta.TransicionInvalida> { pago().copy(formaPago = MetodoPago.A_CUENTA) }
        esperaError<ErrorCuenta.TransicionInvalida> { pago().copy(justificante = 0L) }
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
        assertEquals(EstadoSaldo.Correcto(Cents.of(7)), saldoDe("c1", movimientos))
        assertEquals(EstadoSaldo.Correcto(Cents.of(20)), saldoDe("c2", movimientos))
    }

    @Test
    fun `los pagos se descuentan de la deuda más antigua y la suma es el saldo`() {
        val libro = listOf(
            alta(importe = Cents.of(3), id = "a1"), alta(importe = Cents.of(5), id = "a2"),
            pago(importe = Cents.of(4), id = "p1"), alta(importe = Cents.of(2), id = "a3"),
        )
        val quedan = pendientePorDeuda(libro)
        assertEquals(mapOf("a1" to Cents.ZERO, "a2" to Cents.of(4), "a3" to Cents.of(2)), quedan)
        assertEquals(estadoSaldo(libro), EstadoSaldo.Correcto(quedan.values.fold(Cents.ZERO) { a, c -> a + c }))
    }

    @Test
    fun `una cuenta de barra es del cliente activo que se llama igual`() {
        val pepe = CuentaCliente("c1", "Pepe")
        val largo = CuentaCliente("c2", "Comunidad de Propietarios Sur")
        val baja = CuentaCliente("c3", "Ana", activa = false)
        val todos = listOf(pepe, largo, baja)
        assertEquals(pepe, clienteDeBarra(" pepe ", todos))
        // El nombre de la barra se recorta a 20 letras.
        assertEquals(largo, clienteDeBarra(Cuenta.nombreEnBarra(largo.nombre), todos))
        assertNull(clienteDeBarra("Ana", todos))
        assertNull(clienteDeBarra("Pepe el largo", todos))
        assertNull(clienteDeBarra(null, todos))
        // Dos que recortados quedan igual: no se adivina.
        assertNull(clienteDeBarra(Cuenta.nombreEnBarra(largo.nombre), todos + CuentaCliente("c4", "Comunidad de Propietarios Norte")))
    }

    @Test
    fun `un pago se reparte entre las deudas más antiguas que quedan`() {
        val libro = listOf(
            alta(importe = Cents.of(3), id = "a1"), pago(importe = Cents.of(1), id = "p1"),
            alta(importe = Cents.of(5), id = "a2"), alta(importe = Cents.of(2), id = "a3"),
        )
        assertEquals(mapOf("a1" to Cents.of(2), "a2" to Cents.of(1)), repartoDelPago(libro, Cents.of(3)))
        assertEquals(mapOf("a1" to Cents.of(2), "a2" to Cents.of(5), "a3" to Cents.of(2)), repartoDelPago(libro, Cents.of(9)))
    }
}
