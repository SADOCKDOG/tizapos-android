package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CobrarConTarjetaManualTest {

    @Test
    fun `tarjeta manual conserva factura simplificada cualificada y serie T`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val c = e.mesaEnviada()
        val datos = DatosFactura(
            TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3,
            DestinatarioFiscal("Cliente de pruebas", "Calle Sintética 1", IdentificacionDestinatario(nif = "X1234567T")),
        )

        val venta = e.cobrarConTarjetaManual(c.id, c.version, null, datosFactura = datos)

        assertEquals(datos, venta.datosFactura)
        assertEquals("T", venta.serieId)
    }

    @Test
    fun `una simplificada sobre 3000 no cierra ni consume serie y permite completar con F`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", cantidad = 167)
        c = e.enviar(c.id, c.version)
        val simplificada = DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA)

        val rechazo = runCatching {
            e.cobrarConTarjetaManual(c.id, c.version, null, datosFactura = simplificada)
        }.exceptionOrNull()
        assertTrue(rechazo is IllegalArgumentException)
        assertTrue(e.ventas.ventas.isEmpty())
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)

        val completa = DatosFactura(
            TipoDocumentoFactura.COMPLETA_ART_6,
            DestinatarioFiscal("Cliente de pruebas", "Calle Sintética 1", IdentificacionDestinatario(nif = "X1234567T")),
        )
        val venta = e.cobrarConTarjetaManual(c.id, c.version, null, datosFactura = completa)
        assertEquals("F-000001", venta.ticket)
    }

    private fun escenario(camarero: Boolean = false, conCaja: Boolean = true) =
        Escenario(quien = QuienCambiable(if (camarero) Ejemplos.CAMARERO_TABLET else Ejemplos.ACTOR)).also {
            it.almacenPin.pin = "1234"
            if (conCaja) runBlocking { it.abrirCaja() }
        }

    /** Una caña enviada: 1,50 €. */
    private suspend fun Escenario.mesaEnviada(): Cuenta {
        var c = abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        return enviar(c.id, c.version)
    }

    @Test
    fun `cierra la cuenta con una venta de tarjeta manual, su ticket y su evento`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val c = e.mesaEnviada()
        val venta = e.cobrarConTarjetaManual(c.id, c.version, null)

        assertEquals(MetodoPago.TARJETA_MANUAL, venta.pago.metodo)
        assertEquals(Cents.of(1, 50), venta.pago.importe)
        assertNull(venta.pago.entregado)
        assertNull(venta.pago.cambio)
        assertEquals("T-000001", venta.ticket)
        assertEquals(listOf(venta), e.ventas.ventas.values.toList())
        assertEquals(EstadoCuenta.COBRADA, e.cuenta(c.id).estado)
        assertEquals(venta.id, e.cuenta(c.id).ventaId)
        assertEquals(e.turnos.abierto()?.id, venta.turnoId)
        val trabajos = e.trabajos.flujo.value.filter { it.origenId == venta.id }
        assertEquals(listOf(TipoTrabajo.TICKET), trabajos.map { it.tipo })
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_MANUAL }
        assertEquals(venta.id, ev.entidadId)
        assertEquals("T-000001", ev.datos["ticket"])
        assertEquals("150", ev.datos["importe"])
        assertNull(ev.datos["autorizadoPor"])
    }

    @Test
    fun `no abre el cajón aunque la caja tenga`() = runTest {
        val e = escenario().also { it.configurarCaja(conCajon = true) }
        val c = e.mesaEnviada()
        e.cobrarConTarjetaManual(c.id, c.version, null)
        assertTrue(e.trabajos.flujo.value.none { it.tipo == TipoTrabajo.CAJON })
    }

    @Test
    fun `sin caja abierta no se cobra`() = runTest {
        val e = escenario(conCaja = false)
        val c = e.mesaEnviada()
        esperaError<ErrorCaja.CajaCerrada> { e.cobrarConTarjetaManual(c.id, c.version, null) }
        assertTrue(e.ventas.ventas.isEmpty())
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
    }

    @Test
    fun `con el interruptor apagado el camarero necesita el PIN del encargado y el encargado no`() = runTest {
        val e = escenario(camarero = true)
        e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        val c = e.mesaEnviada()
        esperaError<ErrorCuenta.PinNecesario> { e.cobrarConTarjetaManual(c.id, c.version, null) }
        assertTrue(e.ventas.ventas.isEmpty())
        val venta = e.cobrarConTarjetaManual(c.id, c.version, null, pin = "1234")
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_MANUAL }
        assertEquals(venta.id, ev.entidadId)
        assertEquals("emp-encargado", ev.datos["autorizadoPor"])

        // El encargado cobra sin PIN con el interruptor apagado.
        val otro = escenario().also { it.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0") }
        val c2 = otro.mesaEnviada()
        otro.cobrarConTarjetaManual(c2.id, c2.version, null)
        assertEquals(1, otro.ventas.ventas.size)
    }

    @Test
    fun `un fallo en medio de la transacción no deja venta, cuenta cerrada, trabajo ni número gastado`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val falla = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) = error("Se ha caído la luz")
        }
        val caso = CobrarConTarjetaManual(e.tx, e.cuentas, e.ventas, e.emisores, e.trabajos, e.exigirTurno, e.reloj, e.ids, e.quien, e.exigirPermiso, falla, e.descontarVenta, e.numerosOperacion, e.sinCobroTarjeta)
        val antes = e.trabajos.flujo.value
        val resultado = runCatching { caso(c.id, c.version, "482913") }
        assertTrue(resultado.isFailure)
        assertTrue(e.ventas.ventas.isEmpty())
        assertTrue(e.numerosOperacion.guardadas.isEmpty())
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        assertEquals(antes, e.trabajos.flujo.value)
        // Y se puede volver a cobrar: el número no se gastó.
        assertEquals("T-000001", e.cobrarConTarjetaManual(c.id, c.version, null).ticket)
    }

    @Test
    fun `una versión antigua no cobra`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        esperaError<ErrorCuenta.CuentaModificada> { e.cobrarConTarjetaManual(c.id, c.version + 1, null) }
        assertTrue(e.ventas.ventas.isEmpty())
    }

    @Test
    fun `con número guarda una fila con ese número y el evento lo lleva`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val venta = e.cobrarConTarjetaManual(c.id, c.version, "482913")

        val fila = e.numerosOperacion.guardadas.single()
        assertEquals(OrigenCobroTarjeta.SALE, fila.origen)
        assertEquals(venta.id, fila.origenId)
        assertEquals("482913", fila.numero)
        assertEquals(e.reloj.ahora(), fila.ts)
        assertEquals(Ejemplos.ACTOR.empleadoId, fila.empleadoId)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_MANUAL }
        assertEquals("482913", ev.datos["numeroOperacion"])
        assertNull(ev.datos["sinRecibo"])
    }

    @Test
    fun `sin recibo guarda una fila sin número y el evento dice sin recibo`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val venta = e.cobrarConTarjetaManual(c.id, c.version, null)

        val fila = e.numerosOperacion.guardadas.single()
        assertEquals(OrigenCobroTarjeta.SALE, fila.origen)
        assertEquals(venta.id, fila.origenId)
        assertNull(fila.numero)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.COBRO_TARJETA_MANUAL }
        assertEquals("true", ev.datos["sinRecibo"])
        assertNull(ev.datos["numeroOperacion"])
    }

    @Test
    fun `si el cobro falla no queda ninguna fila`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        esperaError<ErrorCuenta.CuentaModificada> { e.cobrarConTarjetaManual(c.id, c.version + 1, "482913") }
        assertTrue(e.numerosOperacion.guardadas.isEmpty())
    }

    @Test
    fun `un número no válido no cobra`() = runTest {
        val e = escenario()
        val c = e.mesaEnviada()
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.cobrarConTarjetaManual(c.id, c.version, "12a") }
        assertEquals("Número de operación no válido", fallo.message)
        assertTrue(e.ventas.ventas.isEmpty())
        assertTrue(e.numerosOperacion.guardadas.isEmpty())
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
    }
}
