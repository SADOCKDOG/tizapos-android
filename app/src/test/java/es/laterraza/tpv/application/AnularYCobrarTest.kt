package es.laterraza.tpv.application

import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnularYCobrarTest {

    private val e = Escenario().apply { almacenPin.pin = PIN; runBlocking { abrirCaja() } }

    /** Mesa I1 con 2 cañas y una ensalada, ya enviadas. */
    private suspend fun mesaEnviada(): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        return e.enviar(c.id, c.version)
    }

    @Test
    fun `anular una línea enviada avisa a cocina y queda en la auditoría`() = runTest {
        val c0 = mesaEnviada()
        val ensalada = c0.lineas.first { it.productoId == Ejemplos.ENSALADA.id }
        val c1 = e.anularLinea(c0.id, c0.version, ensalada.id, Ejemplos.ERROR_AL_PEDIR.id, nota = null, pin = PIN)

        assertEquals(Cents.of(3), c1.total())
        val aviso = e.cuentas.comandas.last()
        assertEquals(TipoComanda.ANULACION, aviso.tipo)
        assertEquals(Ejemplos.COCINA.id, aviso.puestoId)

        val evento = e.auditoria.eventos.single()
        assertEquals(TipoEvento.LINEA_ANULADA, evento.tipo)
        assertEquals(Ejemplos.ERROR_AL_PEDIR.id, evento.motivo)
        assertEquals(ensalada.id, evento.datos["lineaId"])
        assertEquals("800", evento.datos["importeCents"])
        assertEquals("MARCHADA", evento.datos["estadoPrevio"])
        assertEquals("false", evento.datos["gastado"])
    }

    @Test
    fun `un motivo que no existe no anula nada`() = runTest {
        val c = mesaEnviada()
        esperaError<ErrorCuenta.NoEncontrado> { e.anularLinea(c.id, c.version, c.lineas.first().id, "vr-x", null, pin = PIN) }
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `invitar guarda el precio original en la auditoría`() = runTest {
        val c0 = mesaEnviada()
        val ensalada = c0.lineas.first { it.productoId == Ejemplos.ENSALADA.id }
        val c1 = e.invitar(c0.id, c0.version, ensalada.id, "Cliente habitual", pin = PIN)

        assertEquals(Cents.of(3), c1.total())
        val evento = e.auditoria.eventos.single()
        assertEquals(TipoEvento.INVITACION, evento.tipo)
        assertEquals("Cliente habitual", evento.motivo)
        assertEquals("800", evento.datos["precioUnitarioCents"])
    }

    @Test
    fun `anular la cuenta libera la mesa`() = runTest {
        val c0 = mesaEnviada()
        val c1 = e.anularCuenta(c0.id, c0.version, Ejemplos.OTRO.id, "Se fueron sin pedir más", pin = PIN)
        assertEquals(EstadoCuenta.ANULADA, c1.estado)
        assertNull(e.cuentas.abiertaDeMesa(Ejemplos.I1.id))
        assertEquals(TipoEvento.CUENTA_ANULADA, e.auditoria.eventos.single().tipo)
    }

    @Test
    fun `cobrar crea el ticket T-000001, da el cambio y libera la mesa`() = runTest {
        val c = mesaEnviada()
        val cobro = e.cobrar(c.id, c.version, entregado = Cents.of(20))

        assertEquals("T-000001", cobro.venta.ticket)
        assertEquals(Cents.of(11), cobro.venta.total)
        assertEquals(Cents.of(9), cobro.venta.pago.cambio)
        assertFalse(cobro.avisoFacturaCompleta)
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
        assertEquals(cobro.venta.id, e.cuenta(c.id).ventaId)
        assertNull(e.cuentas.abiertaDeMesa(Ejemplos.I1.id))
        assertEquals(cobro.venta, e.ventas.venta(cobro.venta.id))
    }

    @Test
    fun `si falta dinero no se gasta número ni se cierra la cuenta`() = runTest {
        val c = mesaEnviada()
        esperaError<ErrorCuenta.ImporteInsuficiente> { e.cobrar(c.id, c.version, entregado = Cents.of(10)) }
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        assertEquals(1L, e.ventas.siguienteNumero("T"))
    }

    @Test
    fun `con líneas sin enviar no se cobra`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        esperaError<ErrorCuenta.LineasSinEnviar> { e.cobrar(c.id, c.version, Cents.of(5)) }
        assertTrue(e.ventas.ventas.isEmpty())
    }

    @Test
    fun `con una línea sin enviar y dinero insuficiente avisa de la línea y no gasta número`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        esperaError<ErrorCuenta.LineasSinEnviar> { e.cobrar(c.id, c.version, Cents.ZERO) }
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        assertEquals(1L, e.ventas.siguienteNumero("T"))
    }

    @Test
    fun `un segundo cobro con la versión antigua falla y no registra otra venta ni gasta número`() = runTest {
        val c = mesaEnviada()
        val cobro = e.cobrar(c.id, c.version, entregado = Cents.of(20))
        esperaError<ErrorCuenta.CuentaModificada> { e.cobrar(c.id, c.version, entregado = Cents.of(20)) }
        assertEquals(1, e.ventas.ventas.size)
        assertEquals(cobro.venta.id, e.cuenta(c.id).ventaId)
        assertEquals(2L, e.ventas.siguienteNumero("T"))
    }

    @Test
    fun `por encima de 3000 euros avisa pero cobra`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", cantidad = 170)
        c = e.enviar(c.id, c.version)
        val cobro = e.cobrar(c.id, c.version, entregado = Cents.of(3100))
        assertTrue(cobro.avisoFacturaCompleta)
    }

    private companion object {
        const val PIN = "1234"
    }
}
