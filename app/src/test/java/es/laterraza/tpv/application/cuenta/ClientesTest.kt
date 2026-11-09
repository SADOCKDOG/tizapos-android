package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cuentas de cliente en memoria, el mismo contrato que Room. */
class FakeCuentasCliente : CuentasClienteRepository {
    private val fichas = MutableStateFlow<List<CuentaCliente>>(emptyList())
    private val movs = MutableStateFlow<List<MovimientoFiado>>(emptyList())

    /** Los movimientos guardados, tal cual se insertaron. */
    val guardados: List<MovimientoFiado> get() = movs.value

    override fun observar() = fichas
    override suspend fun todos() = fichas.value
    override suspend fun cliente(id: String) = fichas.value.firstOrNull { it.id == id }

    override suspend fun insertar(cliente: CuentaCliente, creadoTs: Long, creadoPor: String) {
        fichas.value = fichas.value + cliente
    }

    override suspend fun actualizar(cliente: CuentaCliente) {
        fichas.value = fichas.value.map { if (it.id == cliente.id) cliente else it }
    }

    override suspend fun insertarMovimiento(movimiento: MovimientoFiado) {
        movs.value = movs.value + movimiento
    }

    override suspend fun movimientos(clienteId: String) = movs.value.filter { it.clienteId == clienteId }

    override fun observarMovimientos(clienteId: String) = movs.map { l -> l.filter { it.clienteId == clienteId } }

    /** Baja lógica, para las pruebas: no borra la ficha. */
    fun darDeBaja(id: String) {
        fichas.value = fichas.value.map { if (it.id == id) it.copy(activa = false) else it }
    }
}

class ClientesTest {

    /** Los casos cableados con fakes en memoria. */
    private class Mundo(conCaja: Boolean = true, camarero: Boolean = false) {
        val quien = QuienCambiable(if (camarero) Ejemplos.CAMARERO_TABLET else Ejemplos.ACTOR)
        val e = Escenario(quien = quien).also {
            it.almacenPin.pin = "1234"
            if (conCaja) runBlocking { it.abrirCaja() }
        }
        val fichas = FakeCuentasCliente()
        val alta = AltaCliente(e.tx, fichas, e.auditoria, e.reloj, e.ids, quien)
        val consultar = ConsultarClientes(fichas)
        val cobrarACuenta = CobrarACuenta(e.tx, e.cuentas, fichas, e.ventas, e.emisores, e.trabajos, e.exigirTurno, e.reloj, e.ids, quien, e.exigirPermiso, e.auditoria)
        val saldar = SaldarCliente(e.tx, fichas, e.ventas, e.emisores, e.trabajos, e.impresoras, e.ajustes, e.exigirTurno, e.reloj, e.ids, quien, e.exigirPermiso, e.auditoria)

        /** Una cuenta de mesa con una caña enviada (total 1,50 €). */
        suspend fun mesaEnviada(): Cuenta {
            var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
            c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
            return e.enviar(c.id, c.version)
        }

        /** Da de alta un cliente y le cobra «a cuenta» una mesa (deuda de 1,50 €). */
        suspend fun conDeuda(nombre: String = "Paco"): CuentaCliente {
            val cliente = alta(nombre)
            val c = mesaEnviada()
            cobrarACuenta(c.id, c.version, cliente.id)
            return cliente
        }
    }

    @Test
    fun `el alta valida el nombre y deja el apodo y el Registro`() = runTest {
        val m = Mundo()
        esperaError<ErrorCuenta.TransicionInvalida> { m.alta("   ") }
        esperaError<ErrorCuenta.TransicionInvalida> { m.alta("") }
        val cliente = m.alta("Paco", apodo = "El del coche")
        assertEquals("Paco", cliente.nombre)
        assertEquals("El del coche", cliente.apodo)
        assertTrue(cliente.activa)
        val ev = m.e.auditoria.eventos.filter { it.tipo == TipoEvento.CLIENTE_DADO_DE_ALTA }.single()
        assertEquals(cliente.id, ev.entidadId)
        assertEquals("Paco", ev.datos["nombre"])
        assertEquals("El del coche", ev.datos["apodo"])
    }

    @Test
    fun `el alta no duplica un nombre`() = runTest {
        val m = Mundo()
        m.alta("Paco")
        esperaError<ErrorCuenta.TransicionInvalida> { m.alta("Paco") }
        esperaError<ErrorCuenta.TransicionInvalida> { m.alta("paco") }
        assertEquals(1, m.fichas.todos().size)
    }

    @Test
    fun `el cobro a cuenta exige turno abierto`() = runTest {
        val m = Mundo(conCaja = false)
        val cliente = m.alta("Paco")
        val c = m.mesaEnviada()
        esperaError<ErrorCaja.CajaCerrada> { m.cobrarACuenta(c.id, c.version, cliente.id) }
        assertTrue(m.e.ventas.ventas.isEmpty())
        assertTrue(m.fichas.guardados.isEmpty())
    }

    @Test
    fun `el cobro a cuenta exige permiso`() = runTest {
        val m = Mundo(camarero = true)
        m.e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        val cliente = m.alta("Paco")
        val c = m.mesaEnviada()
        esperaError<ErrorCuenta.PinNecesario> { m.cobrarACuenta(c.id, c.version, cliente.id) }
        assertTrue(m.e.ventas.ventas.isEmpty())
        val venta = m.cobrarACuenta(c.id, c.version, cliente.id, pin = PIN).venta
        val ev = m.e.auditoria.eventos.filter { it.tipo == TipoEvento.COBRO_A_CUENTA }.single()
        assertEquals(venta.id, ev.entidadId)
        assertEquals("emp-encargado", ev.datos["autorizadoPor"])
    }

    @Test
    fun `el cobro a un cliente dado de baja se rechaza`() = runTest {
        val m = Mundo()
        val cliente = m.alta("Paco")
        m.fichas.darDeBaja(cliente.id)
        val c = m.mesaEnviada()
        esperaError<ErrorCuenta.TransicionInvalida> { m.cobrarACuenta(c.id, c.version, cliente.id) }
        assertTrue(m.e.ventas.ventas.isEmpty())
        assertTrue(m.fichas.guardados.isEmpty())
    }

    @Test
    fun `el cobro a un cliente que no existe se rechaza`() = runTest {
        val m = Mundo()
        val c = m.mesaEnviada()
        esperaError<ErrorCuenta.NoEncontrado> { m.cobrarACuenta(c.id, c.version, "cliente-inexistente") }
    }

    @Test
    fun `el cobro a cuenta registra la venta y la deuda y solo encola el ticket`() = runTest {
        val m = Mundo()
        m.e.configurarCaja()
        val cliente = m.alta("Paco")
        val c = m.mesaEnviada()
        val venta = m.cobrarACuenta(c.id, c.version, cliente.id).venta
        assertEquals(MetodoPago.A_CUENTA, venta.pago.metodo)
        assertEquals(Cents.of(1, 50), venta.pago.importe)
        assertEquals(Cents.of(1, 50), venta.total)
        assertNull(venta.pago.entregado)
        assertNull(venta.pago.cambio)
        assertEquals(EstadoCuenta.COBRADA, m.e.cuenta(c.id).estado)
        assertEquals(venta.id, m.e.cuenta(c.id).ventaId)
        val mov = m.fichas.guardados.single()
        assertEquals(cliente.id, mov.clienteId)
        assertEquals(TipoMovimientoFiado.ALTA, mov.tipo)
        assertEquals(Cents.of(1, 50), mov.importe)
        assertEquals(venta.id, mov.ventaId)
        val trabajos = m.e.trabajos.flujo.value.filter { it.origenId == venta.id }
        assertEquals(listOf(TipoTrabajo.TICKET), trabajos.map { it.tipo })
        assertEquals(Cents.of(1, 50), m.consultar.listar().single().saldo)
        val ev = m.e.auditoria.eventos.filter { it.tipo == TipoEvento.COBRO_A_CUENTA }.single()
        assertEquals(venta.ticket, ev.datos["ticket"])
        assertEquals(cliente.id, ev.datos["clienteId"])
    }

    @Test
    fun `saldar más que el saldo se rechaza`() = runTest {
        val m = Mundo()
        val cliente = m.conDeuda()
        esperaError<ErrorCuenta.TransicionInvalida> {
            m.saldar(cliente.id, Cents.of(2), MetodoPago.EFECTIVO, entregado = Cents.of(2))
        }
        assertEquals(1, m.e.ventas.ventas.size)
        assertEquals(1, m.fichas.guardados.size)
        assertEquals(Cents.of(1, 50), m.consultar.listar().single().saldo)
    }

    @Test
    fun `saldar parte del saldo deja el resto pendiente y abre el cajón`() = runTest {
        val m = Mundo()
        m.e.configurarCaja()
        val cliente = m.conDeuda()
        val venta = m.saldar(cliente.id, Cents.of(0, 50), MetodoPago.EFECTIVO, entregado = Cents.of(1)).venta
        assertEquals(MetodoPago.EFECTIVO, venta.pago.metodo)
        assertEquals(Cents.of(0, 50), venta.pago.importe)
        assertEquals(Cents.of(0, 50), venta.total)
        assertEquals(Cents.of(0, 50), venta.pago.cambio)
        assertEquals(Cents.of(1), m.consultar.listar().single().saldo)
        val pago = m.fichas.guardados.last { it.tipo == TipoMovimientoFiado.PAGO }
        assertEquals(venta.id, pago.ventaId)
        assertEquals(Cents.of(0, 50), pago.importe)
        val trabajos = m.e.trabajos.flujo.value.filter { it.origenId == venta.id }
        assertEquals(listOf(TipoTrabajo.CAJON, TipoTrabajo.TICKET), trabajos.map { it.tipo })
        val ev = m.e.auditoria.eventos.filter { it.tipo == TipoEvento.PAGO_FIADO }.single()
        assertEquals("EFECTIVO", ev.datos["metodo"])
    }

    @Test
    fun `saldar todo con tarjeta deja el saldo a cero y no abre el cajón`() = runTest {
        val m = Mundo()
        m.e.configurarCaja()
        val cliente = m.conDeuda()
        val venta = m.saldar(cliente.id, Cents.of(1, 50), MetodoPago.TARJETA).venta
        assertEquals(MetodoPago.TARJETA, venta.pago.metodo)
        assertNull(venta.pago.entregado)
        assertEquals(Cents.ZERO, m.consultar.listar().single().saldo)
        val trabajos = m.e.trabajos.flujo.value.filter { it.origenId == venta.id }
        assertEquals(listOf(TipoTrabajo.TICKET), trabajos.map { it.tipo })
        val ev = m.e.auditoria.eventos.filter { it.tipo == TipoEvento.PAGO_FIADO }.single()
        assertEquals("TARJETA", ev.datos["metodo"])
    }

    @Test
    fun `sin deuda no se puede saldar nada`() = runTest {
        val m = Mundo()
        val cliente = m.alta("Paco")
        esperaError<ErrorCuenta.TransicionInvalida> {
            m.saldar(cliente.id, Cents.of(0, 50), MetodoPago.EFECTIVO, entregado = Cents.of(1))
        }
        esperaError<ErrorCuenta.TransicionInvalida> {
            m.saldar(cliente.id, Cents.ZERO, MetodoPago.TARJETA)
        }
        assertTrue(m.e.ventas.ventas.isEmpty())
    }

    @Test
    fun `un pago sin deuda se rechaza`() = runTest {
        val m = Mundo()
        val cliente = m.alta("Paco")
        m.fichas.insertarMovimiento(
            MovimientoFiado(
                id = "m-falso",
                clienteId = cliente.id,
                tipo = TipoMovimientoFiado.PAGO,
                importe = Cents.of(1),
                ventaId = null,
                ts = Ejemplos.T0,
                empleadoId = "emp-encargado",
            ),
        )
        esperaError<ErrorCuenta> {
            m.saldar(cliente.id, Cents.of(0, 50), MetodoPago.EFECTIVO, entregado = Cents.of(1))
        }
    }

    @Test
    fun `consultar lista solo los activos con su saldo`() = runTest {
        val m = Mundo()
        val paco = m.alta("Paco")
        val ana = m.alta("Ana")
        m.fichas.darDeBaja(ana.id)
        val lista = m.consultar.listar()
        assertEquals(listOf(paco.id), lista.map { it.cliente.id })
        assertEquals(Cents.ZERO, lista.single().saldo)
        assertEquals(listOf(paco.id), m.consultar().first().map { it.cliente.id })
    }

    companion object {
        const val PIN = "1234"
    }
}
