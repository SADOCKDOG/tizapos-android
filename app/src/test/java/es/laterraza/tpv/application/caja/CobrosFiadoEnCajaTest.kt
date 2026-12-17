package es.laterraza.tpv.application.caja

import es.laterraza.tpv.application.nuevoCliente
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.cuenta.CobrarACuenta
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.TotalFiado
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** El efecto de fiar y de saldar un fiado en el X y el Z (spec §4 y §3). */
class CobrosFiadoEnCajaTest {

    private val madrid = ZoneId.of("Europe/Madrid")
    private val martes10 = ZonedDateTime.of(2025, 10, 14, 10, 0, 0, 0, madrid).toInstant().toEpochMilli()

    private val e = Escenario().also {
        it.almacenPin.pin = PIN
        it.reloj.ts = martes10
    }

    private val cobrarACuenta = CobrarACuenta(
        e.tx, e.cuentas, e.clientes, e.ventas, e.emisores, e.trabajos, e.exigirTurno, e.reloj, e.ids, e.quien, e.exigirPermiso, e.auditoria,
        e.descontarVenta, e.sinCobroTarjeta,
    )

    /** Una caña (1,50 €) por cada [cantidad]. */
    private suspend fun cuentaEnviada(cantidad: Int = 1): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = cantidad)
        return e.enviar(c.id, c.version)
    }

    /** Fía 6,00 € (cuatro cañas) a «Paco» en el turno abierto. */
    private suspend fun fiarAPaco(): CuentaCliente {
        val paco = e.nuevoCliente("Paco")
        val c = cuentaEnviada(4)
        cobrarACuenta(c.id, c.version, paco.id)
        return paco
    }

    private suspend fun resumenDe(turnoId: String): ResumenCaja =
        Json.decodeFromString(ResumenCaja.serializer(), e.turnos.resumenGuardado(turnoId)!!)

    @Test
    fun `el X y el Z llevan lo que deben todos los clientes, y el turno siguiente también`() = runTest {
        val turno = e.abrirTurno(Cents.ZERO, null)
        val paco = fiarAPaco()
        val ana = e.nuevoCliente("Ana")
        cuentaEnviada().let { cobrarACuenta(it.id, it.version, ana.id) }
        e.saldarCliente(paco.id, Cents.of(2), MetodoPago.EFECTIVO, entregado = Cents.of(2))

        // Paco debe 6,00 - 2,00 y Ana 1,50.
        val x = calcularResumen(turno, e.reloj.ahora(), e.turnos, e.ventas, e.cuentas, e.catalogo, e.auditoria, e.clientes, e.numerosOperacion, e.intentos)
        assertEquals(TotalFiado(Cents.of(5, 50), clientesConDeuda = 2), x.fiado)

        e.cerrarTurno(PIN, Recuento.deTotal(e.prepararCierre().arqueo.esperado), null, null)
        assertEquals(TotalFiado(Cents.of(5, 50), clientesConDeuda = 2), resumenDe(turno.id).fiado)

        // Al día siguiente no se ha fiado nada, pero la deuda sigue.
        e.reloj.ts += 24 * 3_600_000
        val otro = e.abrirTurno(Cents.ZERO, null)
        val y = calcularResumen(otro, e.reloj.ahora(), e.turnos, e.ventas, e.cuentas, e.catalogo, e.auditoria, e.clientes, e.numerosOperacion, e.intentos)
        assertEquals(TotalFiado(Cents.of(5, 50), clientesConDeuda = 2), y.fiado)
        assertTrue(y.cobrosFiado.isEmpty())
    }

    @Test
    fun `el Z lleva los cobros de fiado por forma de pago y su efectivo suma al esperado`() = runTest {
        val turno = e.abrirTurno(Cents.of(100), null)
        val paco = fiarAPaco()
        // Una venta en efectivo (1,50 €) y otra con tarjeta manual (3,00 €).
        cuentaEnviada().let { e.cobrar(it.id, it.version, Cents.of(2)) }
        cuentaEnviada(2).let { e.cobrarConTarjetaManual(it.id, it.version, null) }
        e.saldarCliente(paco.id, Cents.of(2), MetodoPago.EFECTIVO, entregado = Cents.of(5))
        e.saldarCliente(paco.id, Cents.of(1), MetodoPago.EFECTIVO, entregado = Cents.of(1))
        e.saldarCliente(paco.id, Cents.of(2, 50), MetodoPago.TARJETA_MANUAL, entregado = null)

        // Fondo 100 € + venta en efectivo 1,50 € + fiado en efectivo 3,00 €. Ni la tarjeta manual ni «a cuenta» entran.
        val esperado = Cents.of(104, 50)
        assertEquals(esperado, e.prepararCierre().arqueo.esperado)

        val cerrado = e.cerrarTurno(PIN, Recuento.deTotal(esperado), null, null)
        assertEquals(esperado, cerrado.cerrado!!.esperado)
        val r = resumenDe(turno.id)
        assertEquals(
            listOf(LineaResumen("Efectivo", 2, Cents.of(3)), LineaResumen("Tarjeta (manual)", 1, Cents.of(2, 50))),
            r.cobrosFiado,
        )
        assertEquals(Cents.of(3), r.arqueo.efectivoFiado)
        assertEquals(esperado, r.arqueo.esperado)
        // «Ventas» solo cuenta las tres ventas: la «a cuenta» de origen sigue en «Por forma de pago».
        assertEquals(3, r.numeroTickets)
        assertEquals(Cents.of(10, 50), r.total)
        assertEquals(
            listOf(
                LineaResumen("Efectivo", 1, Cents.of(1, 50)),
                LineaResumen("Tarjeta (manual)", 1, Cents.of(3)),
                LineaResumen("A cuenta", 1, Cents.of(6)),
            ),
            r.porPago,
        )
        assertEquals(Cents.of(1, 50), r.arqueo.ventasEfectivo)
        assertEquals(Cents.of(10, 50), r.iva.fold(Cents.ZERO) { a, (_, base, cuota) -> a + base + cuota })
        // La venta y el pago con tarjeta manual, los dos sin recibo.
        assertEquals(2, r.sinNumeroOperacion)
    }

    @Test
    fun `el Z y el X cuentan los cobros con tarjeta manual que siguen sin número`() = runTest {
        val turno = e.abrirTurno(Cents.ZERO, null)
        val paco = fiarAPaco()
        val sinRecibo = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, null) }
        cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, "111") }
        e.saldarCliente(paco.id, Cents.of(1), MetodoPago.TARJETA_MANUAL, null, numeroOperacion = "222")
        e.saldarCliente(paco.id, Cents.of(1), MetodoPago.TARJETA_MANUAL, null)

        val x = calcularResumen(turno, e.reloj.ahora(), e.turnos, e.ventas, e.cuentas, e.catalogo, e.auditoria, e.clientes, e.numerosOperacion, e.intentos)
        assertEquals(2, x.sinNumeroOperacion)

        // Completar uno lo quita de la cuenta.
        e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, sinRecibo.id, "333")
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null)
        assertEquals(1, resumenDe(turno.id).sinNumeroOperacion)
    }

    @Test
    fun `el informe X cuenta los cobros de fiado del turno hasta ahora`() = runTest {
        val turno = e.abrirTurno(Cents.ZERO, null)
        val paco = fiarAPaco()
        e.saldarCliente(paco.id, Cents.of(4), MetodoPago.EFECTIVO, entregado = Cents.of(4))
        val r = calcularResumen(turno, e.reloj.ahora(), e.turnos, e.ventas, e.cuentas, e.catalogo, e.auditoria, e.clientes, e.numerosOperacion, e.intentos)
        assertEquals(listOf(LineaResumen("Efectivo", 1, Cents.of(4))), r.cobrosFiado)
        assertEquals(Cents.of(4), r.arqueo.esperado)
        assertEquals(1, r.numeroTickets)
    }

    @Test
    fun `un cobro de fiado entra en el turno de hoy aunque la deuda sea de otro`() = runTest {
        val ayer = e.abrirTurno(Cents.ZERO, null)
        val paco = fiarAPaco()
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null)
        e.reloj.ts += 86_400_000L
        val hoy = e.abrirTurno(Cents.ZERO, null)
        e.saldarCliente(paco.id, Cents.of(6), MetodoPago.EFECTIVO, entregado = Cents.of(10))

        assertEquals(hoy.id, e.clientes.guardados.single { it.tipo == TipoMovimientoFiado.PAGO }.turnoId)
        assertTrue(resumenDe(ayer.id).cobrosFiado.isEmpty())
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.of(6)), null, null)
        val r = resumenDe(hoy.id)
        assertEquals(listOf(LineaResumen("Efectivo", 1, Cents.of(6))), r.cobrosFiado)
        assertEquals(Cents.of(6), r.arqueo.esperado)
        assertEquals(0, r.numeroTickets)
    }

    @Test
    fun `un pago antiguo sin forma de pago ni turno no cuenta en ninguna caja`() = runTest {
        val turno = e.abrirTurno(Cents.ZERO, null)
        val paco = fiarAPaco()
        e.clientes.insertarMovimiento(
            MovimientoFiado("pago-viejo", paco.id, TipoMovimientoFiado.PAGO, Cents.of(1), "venta-liquidacion", e.reloj.ahora(), "emp-encargado"),
        )
        assertEquals(Cents.ZERO, e.prepararCierre().arqueo.esperado)
        e.cerrarTurno(PIN, Recuento.deTotal(Cents.ZERO), null, null)
        assertTrue(resumenDe(turno.id).cobrosFiado.isEmpty())
    }

    companion object {
        const val PIN = "1234"
    }
}
