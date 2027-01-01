package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.FakeCatalogo
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.gestion.GuardarPlato
import es.laterraza.tpv.application.nuevoCliente
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Las tres formas de cobro descuentan existencias con el cobro de verdad (spec §4): un movimiento `VENTA` por
 * producto de stock y venta, en negativo, con la venta, en la misma transacción. Las invitaciones descuentan; las
 * líneas anuladas, no.
 */
class DescontarAlCobrarTest {

    private val cerveza = Producto(
        id = "prod-cerveza", familiaId = "fam-bebidas", nombre = "Cerveza", iva = VatRate.REDUCED,
        puestoId = Ejemplos.PUESTO_BARRA.id, paseId = Ejemplos.BEBIDAS.id,
        formatos = listOf(
            Formato("fmt-cana", "prod-cerveza", "Caña", Cents.of(1, 50), coste = null, orden = 1, nombreId = "fn-cana"),
            Formato("fmt-jarra", "prod-cerveza", "Jarra", Cents.of(3), coste = null, orden = 2, nombreId = "fn-jarra"),
        ),
    )

    private val e = Escenario(catalogo = FakeCatalogo(listOf(cerveza, Ejemplos.ENSALADA))).apply {
        almacenPin.pin = PIN
        runBlocking {
            abrirCaja()
            stock.insertar(ProductoStock(BARRIL, "Cerveza barril", UnidadStock.L, Cents(250), null, activo = true, creadoTs = Ejemplos.T0))
            // De baja: la venta ya ocurrió y su movimiento se apunta igual (spec §4).
            stock.insertar(ProductoStock(POSAVASOS, "Posavasos", UnidadStock.UD, Cents(2), null, activo = false, creadoTs = Ejemplos.T0))
            escandallos.guardar("fmt-cana", listOf(LineaEscandallo(BARRIL, Milesimas(200))))
            escandallos.guardar("fmt-jarra", listOf(LineaEscandallo(BARRIL, Milesimas(500)), LineaEscandallo(POSAVASOS, Milesimas(1_000))))
        }
    }

    /**
     * Dos cañas, una jarra invitada y una caña anulada, todo enviado: 3,00 €. Descuentan 2 × 0,2 + 0,5 = 0,9 L de
     * barril y 1 posavasos; la caña anulada, nada.
     */
    private suspend fun mesa(): Cuenta {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, cerveza.id, "fmt-cana", cantidad = 2)
        c = e.anadir(c.id, c.version, cerveza.id, "fmt-jarra")
        c = e.enviar(c.id, c.version)
        val jarra = c.lineas.single { it.formatoId == "fmt-jarra" }
        c = e.invitar(c.id, c.version, jarra.id, "Cliente habitual", pin = PIN)
        c = e.anadir(c.id, c.version, cerveza.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val sobra = c.lineas.single { it.formatoId == "fmt-cana" && it.cantidad == 1 }
        return e.anularLinea(c.id, c.version, sobra.id, Ejemplos.ERROR_AL_PEDIR.id, nota = null, pin = PIN)
    }

    private fun ventas() = e.stock.guardados.filter { it.tipo == TipoMovimientoStock.VENTA }

    private suspend fun compruebaDescuento(venta: Venta) {
        val movimientos = ventas()
        assertEquals(listOf(BARRIL, POSAVASOS), movimientos.map { it.productoId })
        assertEquals(listOf(Milesimas(-900), Milesimas(-1_000)), movimientos.map { it.cantidad })
        val turno = e.turnos.abierto()!!
        for (m in movimientos) {
            assertEquals(venta.id, m.ventaId)
            assertEquals(venta.ts, m.ts)
            assertEquals(turno.jornada, m.jornada)
            assertEquals(Ejemplos.ACTOR.empleadoId, m.porId)
            assertEquals(null, m.motivo)
            assertEquals(null, m.nota)
        }
        // Sin existencias, cada uno al coste de su última compra.
        assertEquals(listOf(Cents(250), Cents(2)), movimientos.map { it.costeUnitario })
        assertEquals(2, movimientos.map { it.id }.distinct().size)
        // Sin existencias de partida, quedan en negativo: la venta no se bloquea por el stock.
        assertEquals(Milesimas(-900), e.stock.existencias(BARRIL))
        assertEquals(Milesimas(-1_000), e.stock.existencias(POSAVASOS))
    }

    @Test
    fun `cobrar en efectivo descuenta con la invitación y sin la línea anulada`() = runTest {
        val c = mesa()
        val cobro = e.cobrar(c.id, c.version, entregado = Cents.of(5))
        assertEquals(Cents.of(3), cobro.venta.total)
        compruebaDescuento(cobro.venta)
    }

    @Test
    fun `cobrar con tarjeta manual descuenta igual`() = runTest {
        val c = mesa()
        val venta = e.cobrarConTarjetaManual(c.id, c.version, null)
        assertEquals(MetodoPago.TARJETA_MANUAL, venta.pago.metodo)
        compruebaDescuento(venta)
    }

    @Test
    fun `cobrar a cuenta descuenta igual y saldar el fiado no descuenta`() = runTest {
        val cliente = e.nuevoCliente("Paco")
        val c = mesa()
        val cobro = e.cobrarACuenta(c.id, c.version, cliente.id)
        assertEquals(MetodoPago.A_CUENTA, cobro.venta.pago.metodo)
        compruebaDescuento(cobro.venta)

        val antes = e.stock.guardados
        e.saldarCliente(cliente.id, Cents.of(3), MetodoPago.EFECTIVO, entregado = Cents.of(3))
        assertEquals(antes, e.stock.guardados)
    }

    @Test
    fun `un producto sin coste y en negativo se cobra igual, con coste 0`() = runTest {
        e.stock.actualizar(e.stock.producto(BARRIL)!!.copy(coste = Cents.ZERO))
        repeat(2) {
            val c = mesa()
            assertEquals(Cents.of(3), e.cobrar(c.id, c.version, entregado = Cents.of(5)).venta.total)
        }
        assertEquals(listOf(Cents.ZERO, Cents.ZERO), ventas().filter { it.productoId == BARRIL }.map { it.costeUnitario })
        assertEquals(Milesimas(-1_800), e.stock.existencias(BARRIL))
    }

    @Test
    fun `dos ventas apuntan cada una lo suyo`() = runTest {
        val c1 = mesa()
        val v1 = e.cobrar(c1.id, c1.version, entregado = Cents.of(5)).venta
        var c2 = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c2 = e.anadir(c2.id, c2.version, cerveza.id, "fmt-cana")
        c2 = e.enviar(c2.id, c2.version)
        val v2 = e.cobrar(c2.id, c2.version, entregado = Cents.of(5)).venta

        assertEquals(listOf(v1.id, v1.id, v2.id), ventas().map { it.ventaId })
        assertEquals(Milesimas(-200), ventas().last().cantidad)
        assertEquals(Milesimas(-1_100), e.stock.existencias(BARRIL))
    }

    @Test
    fun `lo que no tiene escandallo no descuenta`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.ENSALADA.id, "fmt-ensalada")
        c = e.enviar(c.id, c.version)
        e.cobrar(c.id, c.version, entregado = Cents.of(10))
        assertTrue(e.stock.guardados.isEmpty())
    }

    @Test
    fun `uno fuera de carta creado sin referencia se vende y no descuenta`() = runTest {
        e.sesion.abrir()
        val guardar = GuardarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo, e.escandallos, e.stock, e.ofertas)
        val p = guardar(
            BorradorPlato(
                null, "Rabo de toro", cerveza.familiaId, cerveza.puestoId, cerveza.paseId, 10,
                listOf(BorradorFormato(null, "fn-plato", "12")), emptySet(), fueraDeCarta = true,
            ),
        )
        e.catalogo.carta.value = e.catalogo.carta.value.let { it.copy(productos = it.productos + p) }
        e.ofrecerHoy(p.id, p.nombre)
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, p.id, p.formatos.single().id)
        c = e.enviar(c.id, c.version)
        assertEquals(Cents.of(12), e.cobrar(c.id, c.version, entregado = Cents.of(20)).venta.total)
        assertTrue(e.stock.guardados.isEmpty())
    }

    @Test
    fun `el escandallo que vale es el del momento de cobrar`() = runTest {
        val c = mesa()
        e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo(BARRIL, Milesimas(250))))
        e.escandallos.guardar("fmt-jarra", emptyList())
        e.cobrar(c.id, c.version, entregado = Cents.of(5))
        assertEquals(listOf(Milesimas(-500)), ventas().map { it.cantidad })
    }

    @Test
    fun `lo que se limpia se descuenta en bruto`() = runTest {
        e.escandallos.guardar("fmt-cana", listOf(LineaEscandallo(BARRIL, Milesimas(250), 800)))
        e.escandallos.guardar("fmt-jarra", emptyList())
        val c = mesa()
        e.cobrar(c.id, c.version, entregado = Cents.of(5))
        assertEquals(listOf(Milesimas(-626)), ventas().map { it.cantidad })
    }

    @Test
    fun `si el cobro falla después de descontar no queda ningún movimiento`() = runTest {
        val c = mesa()
        val falla = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) = error("Se ha caído la luz")
        }
        val caso = CobrarConTarjetaManual(
            e.tx, e.cuentas, e.ventas, e.emisores, e.trabajos, e.exigirTurno, e.reloj, e.ids, e.quien, e.exigirPermiso, falla,
            e.descontarVenta, e.numerosOperacion, e.sinCobroTarjeta,
        )
        assertTrue(runCatching { caso(c.id, c.version, null) }.isFailure)
        assertEquals(emptyList<MovimientoStock>(), e.stock.guardados)
        assertTrue(e.ventas.ventas.isEmpty())
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
    }

    @Test
    fun `si el cobro a cuenta falla después de descontar no queda ningún movimiento`() = runTest {
        val cliente = e.nuevoCliente("Paco")
        val c = mesa()
        val falla = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) = error("Se ha caído la luz")
        }
        val caso = CobrarACuenta(
            e.tx, e.cuentas, e.clientes, e.ventas, e.emisores, e.trabajos, e.exigirTurno, e.reloj, e.ids, e.quien, e.exigirPermiso,
            falla, e.descontarVenta, e.sinCobroTarjeta,
        )
        assertTrue(runCatching { caso(c.id, c.version, cliente.id) }.isFailure)
        assertEquals(emptyList<MovimientoStock>(), e.stock.guardados)
        assertTrue(e.ventas.ventas.isEmpty())
        assertTrue(e.clientes.movimientos(cliente.id).isEmpty())
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
    }

    private companion object {
        const val PIN = "1234"
        const val BARRIL = "stk-barril"
        const val POSAVASOS = "stk-posavasos"
    }
}
