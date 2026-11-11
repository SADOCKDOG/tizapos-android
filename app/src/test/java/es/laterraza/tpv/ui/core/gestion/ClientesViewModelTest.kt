package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime

/** Gestión › Clientes: alta y baja, la lista con saldo y último movimiento, la ficha y saldar. */
class ClientesViewModelTest {

    @get:Rule val main = ReglaMain()

    private val e = Escenario()

    private fun ts(texto: String) = LocalDateTime.parse(texto).atZone(e.zona).toInstant().toEpochMilli()

    private fun deuda(clienteId: String, importe: Cents, ventaId: String? = null) = runBlocking {
        e.clientes.insertarMovimiento(
            MovimientoFiado(
                id = "m-${e.reloj.ts}",
                clienteId = clienteId,
                tipo = TipoMovimientoFiado.ALTA,
                importe = importe,
                ventaId = ventaId,
                ts = e.reloj.ts,
                empleadoId = "emp-encargado",
            ),
        )
    }

    private fun abierto(): ClientesViewModel {
        e.sesion.abrir()
        return ClientesViewModel(casosGestion(e)).also { it.abrir() }
    }

    @Test
    fun `crear el ViewModel no consulta nada y abrir la pestaña lista con saldo y último movimiento`() = runBlocking {
        e.reloj.ts = ts("2026-11-08T20:00")
        val paco = e.altaCliente("Paco")
        val ana = e.altaCliente("Ana")
        deuda(paco.id, Cents.of(1, 50))
        e.sesion.abrir()

        val vm = ClientesViewModel(casosGestion(e))
        assertTrue(vm.estado.value.clientes.isEmpty())

        vm.abrir()
        assertEquals(listOf("Paco", "Ana"), vm.estado.value.clientes.map { it.cliente.nombre })
        val fila = vm.estado.value.clientes.single { it.cliente.id == paco.id }
        assertEquals(EstadoSaldo.Correcto(Cents.of(1, 50)), fila.saldo)
        assertEquals("Alta 1,50 € · 08/11/2026 20:00", fila.ultimoMovimiento)
        assertEquals(EstadoSaldo.Correcto(Cents.ZERO), vm.estado.value.clientes.single { it.cliente.id == ana.id }.saldo)
        assertNull(vm.estado.value.clientes.single { it.cliente.id == ana.id }.ultimoMovimiento)
    }

    @Test
    fun `sin nombre no se da de alta y el duplicado queda en el diálogo`() = runBlocking {
        val vm = abierto()
        vm.nuevo()
        vm.guardarAlta()
        assertEquals("El cliente necesita un nombre", vm.estado.value.alta!!.errores.single { it.campo == "nombre" }.texto)
        assertTrue(e.clientes.todos().isEmpty())

        vm.cambiarAlta(vm.estado.value.alta!!.copy(nombre = "Paco", apodo = "El del coche"))
        vm.guardarAlta()
        assertNull(vm.estado.value.alta)
        assertEquals("Cliente dado de alta", vm.mensaje.value)
        assertEquals(listOf("Paco"), vm.estado.value.clientes.map { it.cliente.nombre })
        assertEquals("El del coche", vm.estado.value.clientes.single().cliente.apodo)

        vm.nuevo()
        vm.cambiarAlta(vm.estado.value.alta!!.copy(nombre = "paco"))
        vm.guardarAlta()
        val general = vm.estado.value.alta!!.errores.single { it.campo == "general" }.texto
        assertTrue(general, general.startsWith("Ya existe un cliente con ese nombre"))
        assertEquals(1, e.clientes.todos().size)
    }

    @Test
    fun `la baja es lógica y la ficha se puede recuperar`() = runBlocking {
        val vm = abierto()
        vm.nuevo()
        vm.cambiarAlta(vm.estado.value.alta!!.copy(nombre = "Paco"))
        vm.guardarAlta()
        val id = vm.estado.value.clientes.single().cliente.id

        vm.darDeBaja(id)
        assertEquals("Cliente dado de baja", vm.mensaje.value)
        runBlocking { assertEquals(false, e.clientes.cliente(id)!!.activa) }
        assertEquals(1, vm.estado.value.clientes.size)

        vm.recuperar(id)
        assertEquals("Cliente recuperado", vm.mensaje.value)
        runBlocking { assertEquals(true, e.clientes.cliente(id)!!.activa) }
    }

    @Test
    fun `la ficha enseña el saldo y los movimientos con fecha, tipo, importe y empleado`() = runBlocking {
        e.reloj.ts = ts("2026-11-08T20:00")
        val paco = e.altaCliente("Paco")
        deuda(paco.id, Cents.of(1, 50), ventaId = "v-1")
        val vm = abierto()
        vm.verFicha(paco.id)
        val f = vm.estado.value.ficha!!
        assertEquals(EstadoSaldo.Correcto(Cents.of(1, 50)), f.saldo)
        val m = f.movimientos.single()
        assertEquals("Alta de deuda · 1,50 €", m.titulo)
        assertEquals("08/11/2026 20:00 · Encargado", m.detalle)

        vm.cerrarFicha()
        assertNull(vm.estado.value.ficha)
    }

    @Test
    fun `saldar parte en efectivo deja el resto, no crea venta y dice el justificante y el cambio`() = runBlocking {
        val paco = e.altaCliente("Paco")
        deuda(paco.id, Cents.of(1, 50))
        e.abrirCaja()
        val vm = abierto()
        vm.verFicha(paco.id)
        vm.pedirSaldar()
        var d = vm.estado.value.saldar!!
        assertEquals("1,50", d.importe)

        vm.cambiarSaldar(d.copy(importe = "0,50", entregado = "1"))
        vm.guardarSaldar()
        assertNull(vm.estado.value.saldar)
        assertEquals("Cobrado con el justificante P-000001 · cambio 0,50 €", vm.mensaje.value)
        assertEquals(EstadoSaldo.Correcto(Cents.of(1)), vm.estado.value.ficha!!.saldo)
        assertTrue(e.ventas.ventas.isEmpty())
        val pago = e.clientes.guardados.single { it.tipo == TipoMovimientoFiado.PAGO }
        assertEquals(MetodoPago.EFECTIVO, pago.formaPago)
        assertEquals(Cents.of(0, 50), pago.importe)
    }

    @Test
    fun `saldar todo con tarjeta manual deja el saldo a cero`() = runBlocking {
        val paco = e.altaCliente("Paco")
        deuda(paco.id, Cents.of(1, 50))
        e.abrirCaja()
        val vm = abierto()
        vm.verFicha(paco.id)
        vm.pedirSaldar()
        vm.cambiarSaldar(vm.estado.value.saldar!!.copy(importe = "0,50"))
        vm.todoSaldar()
        var d = vm.estado.value.saldar!!
        assertEquals("1,50", d.importe)
        vm.cambiarSaldar(d.copy(metodo = MetodoPago.TARJETA_MANUAL))
        vm.guardarSaldar()
        assertNull(vm.estado.value.saldar)
        assertEquals("Cobrado con el justificante P-000001", vm.mensaje.value)
        assertEquals(EstadoSaldo.Correcto(Cents.ZERO), vm.estado.value.ficha!!.saldo)
        assertTrue(e.ventas.ventas.isEmpty())
        val pago = e.clientes.guardados.single { it.tipo == TipoMovimientoFiado.PAGO }
        assertEquals(MetodoPago.TARJETA_MANUAL, pago.formaPago)
        assertEquals(Cents.of(1, 50), pago.importe)
    }

    @Test
    fun `saldar más que el saldo se rechaza y queda en el diálogo`() = runBlocking {
        val paco = e.altaCliente("Paco")
        deuda(paco.id, Cents.of(1, 50))
        e.abrirCaja()
        val vm = abierto()
        vm.verFicha(paco.id)
        vm.pedirSaldar()
        vm.cambiarSaldar(vm.estado.value.saldar!!.copy(importe = "2", entregado = "2"))
        vm.guardarSaldar()
        val general = vm.estado.value.saldar!!.errores.single { it.campo == "general" }.texto
        assertTrue(general, general.startsWith("El pago (2,00 €) supera el saldo pendiente (1,50 €)"))
        assertTrue(e.clientes.guardados.none { it.tipo == TipoMovimientoFiado.PAGO })
        assertEquals(EstadoSaldo.Correcto(Cents.of(1, 50)), vm.estado.value.ficha!!.saldo)
    }

    @Test
    fun `cerrar la pestaña deja de mirar las fichas y borra la ficha y los diálogos`() = runBlocking {
        val vm = abierto()
        vm.nuevo()
        vm.cerrar()
        assertNull(vm.estado.value.alta)
        runBlocking { e.altaCliente("Paco") }
        assertTrue(vm.estado.value.clientes.isEmpty())
    }
}
