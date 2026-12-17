package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.nuevoCliente
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.TotalFiado
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime

/** Gestión › Clientes: alta y baja, la lista con saldo y último movimiento, la ficha con sus justificantes, renombrar y anonimizar. */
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
    fun `el total pendiente suma a todos los clientes, también al dado de baja, y sigue al libro`() = runBlocking {
        val paco = e.nuevoCliente("Paco")
        val ana = e.nuevoCliente("Ana")
        e.nuevoCliente("Luis")
        deuda(paco.id, Cents.of(1, 50))
        deuda(ana.id, Cents.of(2))
        val vm = abierto()
        assertEquals(TotalFiado(Cents.of(3, 50), clientesConDeuda = 2), vm.estado.value.total)

        // Dar de baja a Paco no borra lo que debe.
        vm.darDeBaja(paco.id)
        assertEquals(TotalFiado(Cents.of(3, 50), clientesConDeuda = 2), vm.estado.value.total)

        e.reloj.ts += 1_000
        deuda(ana.id, Cents.of(1))
        assertEquals(TotalFiado(Cents.of(4, 50), clientesConDeuda = 2), vm.estado.value.total)
    }

    @Test
    fun `crear el ViewModel no consulta nada y abrir la pestaña lista con saldo y último movimiento`() = runBlocking {
        e.reloj.ts = ts("2026-11-08T20:00")
        val paco = e.nuevoCliente("Paco")
        val ana = e.nuevoCliente("Ana")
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
        val paco = e.nuevoCliente("Paco")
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

    /** Un pago de 0,50 € en efectivo de Paco, con su justificante ya impreso. */
    private fun pagoImpreso(clienteId: String): Long = runBlocking {
        e.abrirCaja()
        e.configurarCaja()
        val numero = e.saldarCliente(clienteId, Cents.of(0, 50), MetodoPago.EFECTIVO, Cents.of(1))
        e.trabajos.flujo.value.filter { it.tipo == TipoTrabajo.JUSTIFICANTE }.forEach { e.trabajos.actualizar(it.impreso("imp-caja", e.reloj.ts)) }
        numero
    }

    @Test
    fun `la ficha lista los pagos con su justificante y Reimprimir saca una copia`() = runBlocking {
        e.reloj.ts = ts("2026-11-08T20:00")
        val paco = e.nuevoCliente("Paco")
        deuda(paco.id, Cents.of(1, 50))
        val numero = pagoImpreso(paco.id)
        val vm = abierto()
        vm.verFicha(paco.id)
        val f = vm.estado.value.ficha!!
        assertEquals(EstadoSaldo.Correcto(Cents.of(1)), f.saldo)
        val pago = f.movimientos.last()
        assertEquals("Pago · 0,50 € · P-000001", pago.titulo)
        assertEquals("08/11/2026 20:00 · Efectivo · Encargado", pago.detalle)
        assertEquals(numero, pago.justificante)
        assertNull(f.movimientos.first().justificante)

        vm.reimprimir(numero)
        assertEquals("Justificante P-000001 enviado a la impresora", vm.mensaje.value)
        val copia = e.trabajos.flujo.value.last()
        assertEquals(TipoTrabajo.JUSTIFICANTE, copia.tipo)
        assertTrue(copia.esCopia)
    }

    @Test
    fun `anonimizar con saldo pendiente avisa y no cambia nada`() = runBlocking {
        val paco = e.nuevoCliente("Paco", "El del coche")
        deuda(paco.id, Cents.of(1, 50))
        val vm = abierto()
        vm.verFicha(paco.id)
        vm.pedirAnonimizar()
        assertTrue(vm.estado.value.confirmarAnonimizar)
        vm.anonimizar()
        assertEquals("Paco tiene 1,50 € pendientes: solo se anonimiza un cliente con el saldo a 0", vm.mensaje.value)
        assertFalse(vm.estado.value.confirmarAnonimizar)
        assertEquals("Paco", e.clientes.cliente(paco.id)!!.nombre)
        assertEquals("Paco", vm.estado.value.ficha!!.cliente.nombre)
    }

    @Test
    fun `anonimizar con saldo 0 deja Cliente NNNN en la lista y en la ficha`() = runBlocking {
        val paco = e.nuevoCliente("Paco", "El del coche")
        val vm = abierto()
        vm.verFicha(paco.id)
        vm.pedirAnonimizar()
        vm.anonimizar()
        assertEquals("Cliente anonimizado", vm.mensaje.value)
        assertEquals("Cliente 0001", vm.estado.value.ficha!!.cliente.nombre)
        assertNull(vm.estado.value.ficha!!.cliente.apodo)
        assertEquals(listOf("Cliente 0001"), vm.estado.value.clientes.map { it.cliente.nombre })
    }

    @Test
    fun `una ficha anonimizada se marca y ya no ofrece renombrar ni anonimizar`() = runBlocking {
        val paco = e.nuevoCliente("Paco", "El del coche")
        val vm = abierto()
        vm.verFicha(paco.id)
        assertFalse(vm.estado.value.ficha!!.anonimizada)
        vm.pedirAnonimizar()
        vm.anonimizar()
        assertTrue(vm.estado.value.ficha!!.anonimizada)

        vm.pedirRenombrar()
        assertNull(vm.estado.value.renombrar)
        vm.pedirAnonimizar()
        assertFalse(vm.estado.value.confirmarAnonimizar)

        // Al volver a abrirla, sigue marcada.
        vm.cerrarFicha()
        vm.verFicha(paco.id)
        assertTrue(vm.estado.value.ficha!!.anonimizada)
    }

    @Test
    fun `la lista se refresca al saldar y al fiar, sin reabrir la pestaña`() = runBlocking {
        val paco = e.nuevoCliente("Paco")
        deuda(paco.id, Cents.of(3))
        val vm = abierto()
        assertEquals(EstadoSaldo.Correcto(Cents.of(3)), vm.estado.value.clientes.single().saldo)

        // Fiar desde la Sala: otra deuda en el libro.
        e.reloj.ts += 1
        deuda(paco.id, Cents.of(2))
        assertEquals(EstadoSaldo.Correcto(Cents.of(5)), vm.estado.value.clientes.single().saldo)

        // Saldar desde la ficha o desde la Sala.
        e.abrirCaja()
        e.saldarCliente(paco.id, Cents.of(4), MetodoPago.TARJETA_MANUAL, null)
        val fila = vm.estado.value.clientes.single()
        assertEquals(EstadoSaldo.Correcto(Cents.of(1)), fila.saldo)
        assertTrue(fila.ultimoMovimiento!!, fila.ultimoMovimiento!!.startsWith("Pago 4,00 €"))
    }

    @Test
    fun `cambiar el nombre desde la ficha la actualiza y el duplicado queda en el diálogo`() = runBlocking {
        val paco = e.nuevoCliente("Paco")
        e.nuevoCliente("Ana")
        val vm = abierto()
        vm.verFicha(paco.id)
        vm.pedirRenombrar()
        assertEquals("Paco", vm.estado.value.renombrar!!.nombre)
        vm.cambiarRenombrar(vm.estado.value.renombrar!!.copy(nombre = "ana"))
        vm.guardarRenombrar()
        val general = vm.estado.value.renombrar!!.errores.single { it.campo == "general" }.texto
        assertTrue(general, general.startsWith("Ya existe un cliente con ese nombre"))

        vm.cambiarRenombrar(vm.estado.value.renombrar!!.copy(nombre = "Francisco", apodo = "Paquito"))
        vm.guardarRenombrar()
        assertNull(vm.estado.value.renombrar)
        assertEquals("Nombre cambiado", vm.mensaje.value)
        assertEquals("Francisco", vm.estado.value.ficha!!.cliente.nombre)
        assertEquals("Paquito", vm.estado.value.ficha!!.cliente.apodo)
    }

    @Test
    fun `sin la sesión del encargado la baja no se hace y lo dice`() = runBlocking {
        val paco = e.nuevoCliente("Paco")
        val vm = abierto()
        e.sesion.cerrar()
        vm.darDeBaja(paco.id)
        assertEquals("No tienes permiso para dar de baja un cliente", vm.mensaje.value)
        assertTrue(e.clientes.cliente(paco.id)!!.activa)
    }

    @Test
    fun `cerrar la pestaña deja de mirar las fichas y borra la ficha y los diálogos`() = runBlocking {
        val vm = abierto()
        vm.nuevo()
        vm.cerrar()
        assertNull(vm.estado.value.alta)
        runBlocking { e.nuevoCliente("Paco") }
        assertTrue(vm.estado.value.clientes.isEmpty())
    }
}
