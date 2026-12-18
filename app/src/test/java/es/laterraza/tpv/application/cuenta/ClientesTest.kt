package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.FakeCuentasCliente
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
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

class ClientesTest {

    /** Los casos cableados con fakes en memoria. */
    private class Mundo(conCaja: Boolean = true, camarero: Boolean = false) {
        val quien = QuienCambiable(if (camarero) Ejemplos.CAMARERO_TABLET else Ejemplos.ACTOR)
        val e = Escenario(quien = quien).also {
            it.almacenPin.pin = "1234"
            if (conCaja) runBlocking { it.abrirCaja() }
        }
        val fichas = FakeCuentasCliente().also { e.tx.participan(it) }
        private val altaCaso = AltaCliente(e.tx, fichas, e.sesion, e.auditoria, e.reloj, e.ids)

        /** El alta es de Gestión: como el encargado. */
        suspend fun alta(nombre: String, apodo: String? = null) = e.comoEncargado { altaCaso(nombre, apodo) }
        val consultar = ConsultarClientes(fichas)
        val altaAlFiar = AltaClienteAlFiar(e.tx, fichas, quien, e.exigirPermiso, e.auditoria, e.reloj, e.ids)
        val cobrarACuenta = CobrarACuenta(e.tx, e.cuentas, fichas, e.ventas, e.emisores, e.trabajos, e.exigirTurno, e.reloj, e.ids, quien, e.exigirPermiso, e.auditoria, e.descontarVenta, e.sinCobroTarjeta)
        val saldar = SaldarCliente(e.tx, fichas, e.trabajos, e.impresoras, e.ajustes, e.emisores, e.empleados, e.exigirTurno, e.reloj, e.ids, quien, e.exigirPermiso, e.auditoria, e.numerosOperacion, e.ventas)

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
        // El Registro guarda solo el id: el nombre vive en la ficha (spec §5).
        assertNull(ev.datos["nombre"])
        assertNull(ev.datos["apodo"])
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
        // La venta guarda el id del cliente; el nombre de la ficha va en el trabajo del ticket, para las copias.
        assertEquals(cliente.id, venta.clienteId)
        assertEquals(cliente.id, m.e.ventas.venta(venta.id)!!.clienteId)
        assertEquals("Paco", trabajos.single().textoExtra)
        assertEquals(EstadoSaldo.Correcto(Cents.of(1, 50)), m.consultar.listar().single().saldo)
        val ev = m.e.auditoria.eventos.filter { it.tipo == TipoEvento.COBRO_A_CUENTA }.single()
        assertEquals(venta.ticket, ev.datos["ticket"])
        assertEquals(cliente.id, ev.datos["clienteId"])
    }

    @Test
    fun `a un cliente con el saldo por revisar no se le fía`() = runTest {
        val m = Mundo()
        val cliente = m.alta("Paco")
        m.fichas.insertarMovimiento(
            MovimientoFiado("pago-raro", cliente.id, TipoMovimientoFiado.PAGO, Cents.of(1), null, Ejemplos.T0, "emp-encargado"),
        )
        val c = m.mesaEnviada()
        val err = esperaError<ErrorCuenta.TransicionInvalida> { m.cobrarACuenta(c.id, c.version, cliente.id) }
        assertEquals("Saldo por revisar: a «Paco» no se le puede fiar hasta que el encargado lo revise", err.message)
        assertTrue(m.e.ventas.ventas.isEmpty())
        assertEquals(1, m.fichas.guardados.size)
        assertEquals(EstadoCuenta.ABIERTA, m.e.cuenta(c.id).estado)
    }

    @Test
    fun `sin deuda no se puede saldar nada`() = runTest {
        val m = Mundo()
        val cliente = m.alta("Paco")
        esperaError<ErrorCuenta.TransicionInvalida> {
            m.saldar(cliente.id, Cents.of(0, 50), MetodoPago.EFECTIVO, entregado = Cents.of(1))
        }
        esperaError<ErrorCuenta.TransicionInvalida> {
            m.saldar(cliente.id, Cents.ZERO, MetodoPago.TARJETA_MANUAL, null)
        }
        assertTrue(m.fichas.guardados.isEmpty())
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
        assertEquals(EstadoSaldo.Correcto(Cents.ZERO), lista.single().saldo)
        assertEquals(listOf(paco.id), m.consultar().first().map { it.cliente.id })
    }

    @Test
    fun `al fiar, el encargado crea el cliente sin PIN`() = runTest {
        val m = Mundo()
        val cliente = m.altaAlFiar("  Luis ", pin = null)
        assertEquals("Luis", cliente.nombre)
        assertNull(cliente.apodo)
        assertTrue(cliente.activa)
        val ev = m.e.auditoria.eventos.single { it.tipo == TipoEvento.CLIENTE_DADO_DE_ALTA }
        assertEquals(cliente.id, ev.entidadId)
        assertNull(ev.datos["nombre"])
        assertNull(ev.datos["autorizadoPor"])
    }

    @Test
    fun `al fiar, un camarero necesita el PIN del encargado y queda quién lo autorizó`() = runTest {
        val m = Mundo(camarero = true)
        esperaError<ErrorCuenta.PinNecesario> { m.altaAlFiar("Luis", pin = null) }
        esperaError<ErrorCuenta.PinIncorrecto> { m.altaAlFiar("Luis", pin = "9999") }
        assertTrue(m.fichas.todos().isEmpty())
        assertTrue(m.e.auditoria.eventos.none { it.tipo == TipoEvento.CLIENTE_DADO_DE_ALTA })
        val cliente = m.altaAlFiar("Luis", pin = PIN)
        assertEquals(listOf(cliente), m.fichas.todos())
        val ev = m.e.auditoria.eventos.single { it.tipo == TipoEvento.CLIENTE_DADO_DE_ALTA }
        assertEquals(Ejemplos.CAMARERO_TABLET.empleadoId, ev.empleadoId)
        assertEquals("emp-encargado", ev.datos["autorizadoPor"])
    }

    @Test
    fun `al fiar, las reglas del nombre son las del alta de Gestión`() = runTest {
        val m = Mundo()
        m.alta("Paco")
        m.fichas.darDeBaja(m.fichas.todos().single().id)
        esperaError<ErrorCuenta.TransicionInvalida> { m.altaAlFiar("  ", pin = null) }
        esperaError<ErrorCuenta.TransicionInvalida> { m.altaAlFiar("PACO", pin = null) }
        assertEquals(1, m.fichas.todos().size)
    }

    companion object {
        const val PIN = "1234"
    }
}
