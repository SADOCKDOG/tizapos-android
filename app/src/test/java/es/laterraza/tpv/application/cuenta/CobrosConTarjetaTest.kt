package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.FakeNumerosOperacion
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.nuevoCliente
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.application.tarjeta.FakeCardPayment
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.numeroVigente
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La lista de cobros con tarjeta manual del turno y completar un «Sin recibo» (spec §4). */
class CobrosConTarjetaTest {

    private val quien = QuienCambiable()
    private val e = Escenario(quien = quien).also {
        it.almacenPin.pin = PIN
        runBlocking { it.abrirCaja() }
    }

    /** Una caña por cada [cantidad] (1,50 € cada una), enviada. */
    private suspend fun cuentaEnviada(cantidad: Int = 1): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = cantidad)
        return e.enviar(c.id, c.version)
    }

    /** Fía a [nombre] dos cañas (3,00 €) en el turno abierto. */
    private suspend fun conDeuda(nombre: String = "Lola"): CuentaCliente {
        val cliente = e.nuevoCliente(nombre)
        val c = cuentaEnviada(2)
        CobrarACuenta(
            e.tx, e.cuentas, e.clientes, e.ventas, e.emisores, e.trabajos, e.exigirTurno, e.reloj, e.ids, e.quien, e.exigirPermiso,
            e.auditoria, e.descontarVenta, e.sinCobroTarjeta,
        ).invoke(c.id, c.version, cliente.id)
        return cliente
    }

    private fun pagoDe(clienteId: String) =
        e.clientes.guardados.last { it.clienteId == clienteId && it.tipo == TipoMovimientoFiado.PAGO }

    @Test
    fun `lista los cobros con tarjeta manual del turno, los sin recibo primero y luego por hora`() = runTest {
        val conNumero = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, "482913") }
        e.reloj.ts += 1_000
        val sinNumero = cuentaEnviada(2).let { e.cobrarConTarjetaManual(it.id, it.version, null) }
        e.reloj.ts += 1_000
        cuentaEnviada().let { e.cobrar(it.id, it.version, Cents.of(2)) }
        e.reloj.ts += 1_000
        val lola = conDeuda("Lola")
        e.saldarCliente(lola.id, Cents.of(2), MetodoPago.TARJETA_MANUAL, null)
        val pago = pagoDe(lola.id)

        val r = e.cobrosConTarjeta()

        assertEquals(3, r.numero)
        assertEquals(Cents.of(1, 50) + Cents.of(3) + Cents.of(2), r.total)
        assertEquals(2, r.sinNumero)
        assertEquals(
            listOf(
                CobroConTarjeta(OrigenCobroTarjeta.SALE, sinNumero.id, sinNumero.ts, sinNumero.ticket, Cents.of(3), null),
                CobroConTarjeta(OrigenCobroTarjeta.FIADO_PAYMENT, pago.id, pago.ts, "Fiado Lola", Cents.of(2), null),
                CobroConTarjeta(OrigenCobroTarjeta.SALE, conNumero.id, conNumero.ts, conNumero.ticket, Cents.of(1, 50), "482913"),
            ),
            r.cobros,
        )
    }

    @Test
    fun `las ventas de tarjeta integrada entran, la automática con su código y la resuelta a mano con su número`() = runTest {
        val manual = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, "482913") }
        e.reloj.ts += 1_000
        val fake = FakeCardPayment()
        fake.cobrarAprobado(codigo = "TX-AUTO")
        val c1 = cuentaEnviada(2)
        e.cobrosTarjeta(fake, backgroundScope).also { it.empezar(c1.id, c1.version) }
        runCurrent()
        val auto = e.ventas.ventas.values.single { it.pago.metodo == MetodoPago.TARJETA }
        e.reloj.ts += 1_000
        val c2 = cuentaEnviada(3)
        val cortado = IntentoCobroTarjeta(
            id = "int-cortado", cuentaId = c2.id, versionCuenta = c2.version, importe = c2.total(), proveedor = ProveedorTarjeta.FAKE,
            referenciaCliente = "ref-cortado", referenciaProveedor = null, estado = EstadoIntento.UNKNOWN, codigoTransaccion = null,
            motivoDenegacion = null, resolucion = null, ventaId = null, creadoTs = e.reloj.ts, actualizadoTs = e.reloj.ts,
            empleadoId = Ejemplos.ACTOR.empleadoId, resueltoPor = null,
        )
        e.intentos.insertar(cortado)
        e.resolverCobroTarjeta(cortado.id, cobrado = true, numeroOperacion = null)
        val aMano = e.ventas.ventas.values.single { it.pago.metodo == MetodoPago.TARJETA && it.id != auto.id }

        val r = e.cobrosConTarjeta()

        assertEquals(3, r.numero)
        assertEquals(Cents.of(1, 50) + Cents.of(3) + Cents.of(4, 50), r.total)
        assertEquals(1, r.sinNumero)
        assertEquals(
            listOf(
                CobroConTarjeta(OrigenCobroTarjeta.SALE, aMano.id, aMano.ts, aMano.ticket, Cents.of(4, 50), null),
                CobroConTarjeta(OrigenCobroTarjeta.SALE, manual.id, manual.ts, manual.ticket, Cents.of(1, 50), "482913"),
                CobroConTarjeta(OrigenCobroTarjeta.SALE, auto.id, auto.ts, auto.ticket, Cents.of(3), "TX-AUTO"),
            ),
            r.cobros,
        )
    }

    @Test
    fun `una venta con tarjeta manual sin ninguna fila sale como sin número`() = runTest {
        // Como un cobro anterior a la versión 16: la venta existe pero no tiene fila.
        val antiguo = CobrarConTarjetaManual(
            e.tx, e.cuentas, e.ventas, e.emisores, e.trabajos, e.exigirTurno, e.reloj, e.ids, e.quien, e.exigirPermiso, e.auditoria,
            e.descontarVenta, FakeNumerosOperacion(), e.sinCobroTarjeta,
        )
        val venta = cuentaEnviada().let { antiguo(it.id, it.version, "123") }
        assertTrue(e.numerosOperacion.guardadas.isEmpty())

        val r = e.cobrosConTarjeta()
        assertEquals(1, r.sinNumero)
        assertNull(r.cobros.single { it.origenId == venta.id }.numero)
    }

    @Test
    fun `los cobros de otro turno no salen`() = runTest {
        val ayer = e.turnos.abierto()!!
        val deAyer = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, null) }
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null)
        e.reloj.ts += 86_400_000L
        e.abrirCaja()
        val deHoy = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, null) }

        assertEquals(listOf(deHoy.id), e.cobrosConTarjeta().cobros.map { it.origenId })
        assertEquals(listOf(deAyer.id), e.cobrosConTarjeta.deTurno(ayer.id).cobros.map { it.origenId })
    }

    @Test
    fun `sin caja abierta no hay lista`() = runTest {
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null)
        esperaError<ErrorCaja.CajaCerrada> { e.cobrosConTarjeta() }
    }

    @Test
    fun `un turno sin cobros con tarjeta da una lista vacía`() = runTest {
        cuentaEnviada().let { e.cobrar(it.id, it.version, Cents.of(2)) }
        val r = e.cobrosConTarjeta()
        assertEquals(0, r.numero)
        assertEquals(Cents.ZERO, r.total)
        assertEquals(0, r.sinNumero)
    }

    // --- Añadir el número ---

    @Test
    fun `completar un sin recibo de una venta guarda el número y deja su evento`() = runTest {
        val venta = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, null) }
        e.reloj.ts += 60_000

        e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, venta.id, " 77 88 ")

        val filas = e.numerosOperacion.de(OrigenCobroTarjeta.SALE, venta.id)
        assertEquals(2, filas.size)
        assertEquals("7788", numeroVigente(filas))
        assertEquals(e.reloj.ahora(), filas.last().ts)
        assertEquals(Ejemplos.ACTOR.empleadoId, filas.last().empleadoId)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.NUMERO_OPERACION_ANADIDO }
        assertEquals(TipoEntidad.VENTA, ev.tipoEntidad)
        assertEquals(venta.id, ev.entidadId)
        assertEquals("7788", ev.datos["numeroOperacion"])
        assertEquals(venta.ticket, ev.datos["ticket"])
        assertEquals(0, e.cobrosConTarjeta().sinNumero)
    }

    @Test
    fun `completar un sin recibo de un pago de fiado deja el evento en el cliente`() = runTest {
        val lola = conDeuda()
        e.saldarCliente(lola.id, Cents.of(3), MetodoPago.TARJETA_MANUAL, null)
        val pago = pagoDe(lola.id)

        e.anadirNumeroOperacion(OrigenCobroTarjeta.FIADO_PAYMENT, pago.id, "555")

        assertEquals("555", numeroVigente(e.numerosOperacion.de(OrigenCobroTarjeta.FIADO_PAYMENT, pago.id)))
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.NUMERO_OPERACION_ANADIDO }
        assertEquals(TipoEntidad.CLIENTE, ev.tipoEntidad)
        assertEquals(lola.id, ev.entidadId)
        assertEquals(pago.id, ev.datos["movimientoId"])
        assertEquals("555", ev.datos["numeroOperacion"])
    }

    private suspend fun intentoSinRespuesta(c: Cuenta) = IntentoCobroTarjeta(
        id = "int-${c.id}", cuentaId = c.id, versionCuenta = c.version, importe = c.total(), proveedor = ProveedorTarjeta.FAKE,
        referenciaCliente = "ref-${c.id}", referenciaProveedor = null, estado = EstadoIntento.UNKNOWN, codigoTransaccion = null,
        motivoDenegacion = null, resolucion = null, ventaId = null, creadoTs = e.reloj.ts, actualizadoTs = e.reloj.ts,
        empleadoId = Ejemplos.ACTOR.empleadoId, resueltoPor = null,
    ).also { e.intentos.insertar(it) }

    @Test
    fun `una venta de tarjeta integrada resuelta a mano sin recibo se completa con Añadir nº`() = runTest {
        val c = cuentaEnviada()
        val i = intentoSinRespuesta(c)
        e.resolverCobroTarjeta(i.id, cobrado = true, numeroOperacion = null)
        val venta = e.ventas.ventas.values.single()
        assertEquals(1, e.cobrosConTarjeta().sinNumero)

        e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, venta.id, " 77 88 ")

        val r = e.cobrosConTarjeta()
        assertEquals(0, r.sinNumero)
        assertEquals("7788", r.cobros.single().numero)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.NUMERO_OPERACION_ANADIDO })
    }

    @Test
    fun `una venta de tarjeta integrada cobrada por el datáfono no admite Añadir nº`() = runTest {
        val fake = FakeCardPayment()
        fake.cobrarAprobado(codigo = "TX-AUTO")
        val c = cuentaEnviada()
        e.cobrosTarjeta(fake, backgroundScope).empezar(c.id, c.version)
        runCurrent()
        val venta = e.ventas.ventas.values.single()

        esperaError<ErrorCuenta.TransicionInvalida> { e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, venta.id, "111") }

        assertTrue(e.numerosOperacion.guardadas.isEmpty())
        assertEquals("TX-AUTO", e.cobrosConTarjeta().cobros.single().numero)
    }

    @Test
    fun `un número ya puesto no se cambia`() = runTest {        val venta = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, null) }
        e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, venta.id, "111")
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, venta.id, "222") }
        assertEquals("Ese cobro ya tiene número de operación", fallo.message)
        assertEquals("111", numeroVigente(e.numerosOperacion.de(OrigenCobroTarjeta.SALE, venta.id)))

        // Tampoco el que se escribió al cobrar.
        val otra = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, "333") }
        esperaError<ErrorCuenta.TransicionInvalida> { e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, otra.id, "444") }
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.NUMERO_OPERACION_ANADIDO })
    }

    @Test
    fun `un número no válido se rechaza`() = runTest {
        val venta = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, null) }
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> { e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, venta.id, "12a") }
        assertEquals("Número de operación no válido", fallo.message)
        assertEquals(1, e.numerosOperacion.guardadas.size)
    }

    @Test
    fun `sin el permiso de cobrar no se puede, y no se pide PIN`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        val venta = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, null) }
        quien.actor = Ejemplos.CAMARERO_TABLET
        esperaError<ErrorCuenta.SinPermiso> { e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, venta.id, "111") }
        assertEquals(1, e.numerosOperacion.guardadas.size)
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.NUMERO_OPERACION_ANADIDO })

        // Con el interruptor encendido, el camarero sí.
        e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "1")
        e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, venta.id, "111")
        assertEquals(Ejemplos.CAMARERO_TABLET.empleadoId, e.numerosOperacion.guardadas.last().empleadoId)
    }

    @Test
    fun `un cobro que no es con tarjeta manual se rechaza`() = runTest {
        val efectivo = cuentaEnviada().let { e.cobrar(it.id, it.version, Cents.of(2)) }.venta
        esperaError<ErrorCuenta.TransicionInvalida> { e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, efectivo.id, "111") }
        val lola = conDeuda()
        e.saldarCliente(lola.id, Cents.of(1), MetodoPago.EFECTIVO, Cents.of(1))
        esperaError<ErrorCuenta.TransicionInvalida> {
            e.anadirNumeroOperacion(OrigenCobroTarjeta.FIADO_PAYMENT, pagoDe(lola.id).id, "111")
        }
        esperaError<ErrorCuenta.NoEncontrado> { e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, "no-existe", "111") }
        assertTrue(e.numerosOperacion.guardadas.isEmpty())
    }

    companion object {
        const val PIN = "1234"
    }
}
