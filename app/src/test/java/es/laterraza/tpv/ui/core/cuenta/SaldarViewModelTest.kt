package es.laterraza.tpv.ui.core.cuenta

import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.DeudaCubierta
import es.laterraza.tpv.domain.impresion.DatosJustificante
import es.laterraza.tpv.domain.impresion.DatosDetalleFiado
import es.laterraza.tpv.application.nuevoCliente
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.estadoSaldo
import es.laterraza.tpv.application.cuenta.CuentasClienteRepository
import kotlinx.coroutines.CompletableDeferred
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

/** El diálogo común de saldar un fiado, de la Sala («Cobrar fiado») y de Gestión › Clientes (spec §4). */
class SaldarViewModelTest {

    @get:Rule val main = ReglaMain()

    private val quien = QuienCambiable(Ejemplos.CAMARERO_TABLET)
    private val e = Escenario(quien = quien).also { it.almacenPin.pin = "4321" }
    private val vm by lazy { SaldarViewModel(e.clientes, e.saldarCliente, e.detalleFiado, e.imprimirDetalleFiado, e.zona) }

    private fun cliente(nombre: String, deuda: Cents? = null, apodo: String? = null): CuentaCliente = runBlocking {
        val c = e.nuevoCliente(nombre, apodo)
        deuda?.let {
            e.clientes.insertarMovimiento(MovimientoFiado("alta-$nombre", c.id, TipoMovimientoFiado.ALTA, it, null, Ejemplos.T0, "emp-encargado"))
        }
        c
    }

    private fun pagos() = e.clientes.guardados.filter { it.tipo == TipoMovimientoFiado.PAGO }

    @Test
    fun `en la Sala se elige el cliente sin ver saldos y luego se ve su saldo`() {
        runBlocking { e.abrirCaja() }
        val paco = cliente("Paco", Cents.of(3), apodo = "El del coche")
        val ana = cliente("Ana", Cents.of(5))
        vm.abrirEnSala()
        val v = vm.estado.value
        assertTrue(v.abierto)
        assertNull(v.cliente)
        // Solo nombre y apodo: la lista no lleva saldos.
        assertEquals(listOf(OpcionCliente(paco.id, "Paco", "El del coche"), OpcionCliente(ana.id, "Ana", null)), v.clientes)

        vm.elegir(paco.id)
        val elegido = vm.estado.value
        assertEquals("Paco", elegido.cliente!!.nombre)
        assertEquals(EstadoSaldo.Correcto(Cents.of(3)), elegido.saldo)
        assertEquals("3", elegido.importe)
        assertEquals(MetodoPago.EFECTIVO, elegido.metodo)

        vm.otroCliente()
        assertNull(vm.estado.value.cliente)
        assertNull(vm.estado.value.saldo)
    }

    @Test
    fun `en efectivo pide lo entregado, cobra con cambio y dice el justificante impreso`() {
        runBlocking { e.abrirCaja() }
        val paco = cliente("Paco", Cents.of(3))
        vm.abrirEnSala()
        vm.elegir(paco.id)
        vm.saldar()
        assertEquals("Escribe lo que entrega el cliente", vm.estado.value.errorEntregado)
        assertTrue(pagos().isEmpty())

        vm.cambiarImporte("2")
        vm.cambiarEntregado("5")
        assertEquals(Cents.of(3), vm.estado.value.cambio)
        vm.saldar()
        assertFalse(vm.estado.value.abierto)
        assertEquals("Justificante P-000001 enviado a la impresora · cambio 3,00 €", vm.mensaje.value)
        val pago = pagos().single()
        assertEquals(MetodoPago.EFECTIVO, pago.formaPago)
        assertEquals(Cents.of(2), pago.importe)
        assertEquals(Ejemplos.CAMARERO_TABLET.empleadoId, pago.empleadoId)
        // Queda el resto de la deuda y no se crea ninguna venta.
        assertEquals(EstadoSaldo.Correcto(Cents.of(1)), runBlocking { estadoSaldo(e.clientes.movimientos(paco.id)) })
        assertTrue(e.ventas.ventas.isEmpty())
    }

    @Test
    fun `la Sala lista las fichas activas y las de baja con deuda, no las de baja sin deuda`() {
        val activa = cliente("Ana")
        val bajaConDeuda = cliente("Luis", Cents.of(3))
        val bajaSinDeuda = cliente("Eva")
        e.clientes.darDeBaja(bajaConDeuda.id)
        e.clientes.darDeBaja(bajaSinDeuda.id)
        vm.abrirEnSala()
        assertFalse(vm.estado.value.cargando)
        assertEquals(listOf(activa.id, bajaConDeuda.id), vm.estado.value.clientes!!.map { it.id })
    }

    @Test
    fun `mientras carga la lista no dice que no hay clientes`() {
        val puerta = CompletableDeferred<Unit>()
        val lento = object : CuentasClienteRepository by e.clientes {
            override suspend fun todos(): List<CuentaCliente> {
                puerta.await()
                return e.clientes.todos()
            }
        }
        cliente("Ana")
        val conEspera = SaldarViewModel(lento, e.saldarCliente, e.detalleFiado, e.imprimirDetalleFiado, e.zona)
        conEspera.abrirEnSala()
        assertTrue(conEspera.estado.value.cargando)
        puerta.complete(Unit)
        assertFalse(conEspera.estado.value.cargando)
        assertEquals(listOf("Ana"), conEspera.estado.value.clientes!!.map { it.nombre })
    }

    @Test
    fun `con tarjeta manual no pide entregado y el aviso es el del justificante`() {
        runBlocking { e.abrirCaja() }
        val paco = cliente("Paco", Cents.of(3))
        vm.abrirPara(paco.id)
        assertNull(vm.estado.value.clientes)
        vm.cambiarImporte("1")
        vm.todo()
        assertEquals("3", vm.estado.value.importe)
        vm.cambiarMetodo(MetodoPago.TARJETA_MANUAL)
        vm.saldar()
        assertEquals("Justificante P-000001 enviado a la impresora", vm.mensaje.value)
        assertEquals(MetodoPago.TARJETA_MANUAL, pagos().single().formaPago)
        assertTrue(e.ventas.ventas.isEmpty())
    }

    private fun numeroDelPago() = e.numerosOperacion.guardadas.single { it.origenId == pagos().single().id }.numero

    @Test
    fun `saldar con tarjeta manual pasa el número escrito al caso de uso`() {
        runBlocking { e.abrirCaja() }
        val paco = cliente("Paco", Cents.of(3))
        vm.abrirPara(paco.id)
        vm.cambiarMetodo(MetodoPago.TARJETA_MANUAL)
        assertFalse(vm.estado.value.numeroDecidido)
        vm.saldarConTarjeta("482913")
        assertEquals("Justificante P-000001 enviado a la impresora", vm.mensaje.value)
        assertEquals("482913", numeroDelPago())
    }

    @Test
    fun `saldar con tarjeta manual sin recibo pasa null al caso de uso`() {
        runBlocking { e.abrirCaja() }
        val paco = cliente("Paco", Cents.of(3))
        vm.abrirPara(paco.id)
        vm.cambiarMetodo(MetodoPago.TARJETA_MANUAL)
        vm.saldarConTarjeta(null)
        assertFalse(vm.estado.value.abierto)
        assertNull(numeroDelPago())
    }

    @Test
    fun `el número sigue tras el PIN y se olvida si cambia el importe`() {
        runBlocking {
            e.abrirCaja()
            e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        }
        val paco = cliente("Paco", Cents.of(3))
        vm.abrirPara(paco.id)
        vm.cambiarMetodo(MetodoPago.TARJETA_MANUAL)
        vm.saldarConTarjeta("111")
        assertTrue(vm.estado.value.pidePin)
        assertTrue(vm.estado.value.numeroDecidido)
        // Otro importe es otro cobro en el datáfono: hay que volver a decir el número.
        vm.cambiarImporte("2")
        assertFalse(vm.estado.value.numeroDecidido)
        assertNull(vm.estado.value.numeroOperacion)
        vm.saldarConTarjeta("222")
        vm.saldar(pin = "4321")
        assertEquals("222", numeroDelPago())
    }

    @Test
    fun `el camarero sin permiso de cobrar pone el PIN del encargado`() {
        runBlocking {
            e.abrirCaja()
            e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        }
        val paco = cliente("Paco", Cents.of(3))
        vm.abrirEnSala()
        vm.elegir(paco.id)
        vm.cambiarMetodo(MetodoPago.TARJETA_MANUAL)
        vm.saldar()
        assertTrue(vm.estado.value.pidePin)
        assertNull(vm.estado.value.errorPin)
        assertTrue(pagos().isEmpty())

        vm.saldar(pin = "0000")
        assertTrue(vm.estado.value.errorPin != null)
        assertTrue(pagos().isEmpty())

        vm.saldar(pin = "4321")
        assertFalse(vm.estado.value.abierto)
        assertEquals(1, pagos().size)
    }

    @Test
    fun `con la caja cerrada ofrece abrirla y al abrirla cobra una sola vez`() {
        val paco = cliente("Paco", Cents.of(3))
        vm.abrirPara(paco.id)
        vm.cambiarMetodo(MetodoPago.TARJETA_MANUAL)
        vm.saldar()
        assertTrue(vm.estado.value.pideCaja)
        assertTrue(vm.estado.value.abierto)
        assertTrue(pagos().isEmpty())

        vm.descartarCaja()
        assertFalse(vm.estado.value.pideCaja)
        vm.saldar()
        assertTrue(vm.estado.value.pideCaja)

        runBlocking { e.abrirCaja() }
        vm.saldarTrasAbrirCaja()
        assertFalse(vm.estado.value.pideCaja)
        assertEquals(1, pagos().size)
        assertEquals("Justificante P-000001 enviado a la impresora", vm.mensaje.value)
    }

    @Test
    fun `si tras abrir la caja sigue cerrada avisa sin volver a pedirla`() {
        val paco = cliente("Paco", Cents.of(3))
        vm.abrirPara(paco.id)
        vm.cambiarMetodo(MetodoPago.TARJETA_MANUAL)
        vm.saldar()
        vm.saldarTrasAbrirCaja()
        assertFalse(vm.estado.value.pideCaja)
        assertTrue(vm.estado.value.error != null)
        assertTrue(pagos().isEmpty())
    }

    @Test
    fun `más que el saldo se rechaza dentro del diálogo`() {
        runBlocking { e.abrirCaja() }
        val paco = cliente("Paco", Cents.of(3))
        vm.abrirPara(paco.id)
        vm.cambiarImporte("4")
        vm.cambiarMetodo(MetodoPago.TARJETA_MANUAL)
        vm.saldar()
        assertTrue(vm.estado.value.abierto)
        assertEquals("El pago (4,00 €) supera el saldo pendiente (3,00 €)", vm.estado.value.error)
        assertTrue(pagos().isEmpty())
    }

    @Test
    fun `con el saldo por revisar o sin deuda no se puede saldar`() {
        runBlocking { e.abrirCaja() }
        val ana = cliente("Ana")
        e.clientes.let { runBlocking { it.insertarMovimiento(MovimientoFiado("raro", ana.id, TipoMovimientoFiado.PAGO, Cents.of(1), null, Ejemplos.T0, "x")) } }
        val luis = cliente("Luis")
        vm.abrirEnSala()
        vm.elegir(ana.id)
        assertEquals(EstadoSaldo.PorRevisar, vm.estado.value.saldo)
        assertFalse(vm.estado.value.puedeSaldar)
        vm.saldar()
        assertTrue(pagos().none { it.id != "raro" })

        vm.elegir(luis.id)
        assertEquals(EstadoSaldo.Correcto(Cents.ZERO), vm.estado.value.saldo)
        assertFalse(vm.estado.value.puedeSaldar)
    }

    @Test
    fun `cerrar olvida el cliente, lo tecleado y el PIN`() {
        runBlocking { e.abrirCaja() }
        val paco = cliente("Paco", Cents.of(3))
        vm.abrirPara(paco.id)
        vm.cambiarEntregado("10")
        vm.cerrar()
        assertFalse(vm.estado.value.abierto)
        vm.abrirEnSala()
        assertNull(vm.estado.value.cliente)
        assertEquals("", vm.estado.value.entregado)
        assertFalse(vm.estado.value.pidePin)
    }

    /** Fía de verdad [cantidad] cañas (1,50 € cada una) en una cuenta de barra. */
    private fun fiar(c: CuentaCliente, cantidad: Int) = runBlocking {
        var cuenta = e.abrirBarra(c.nombre)
        cuenta = e.anadir(cuenta.id, cuenta.version, Ejemplos.CANA.id, "fmt-cana", cantidad = cantidad)
        cuenta = e.enviar(cuenta.id, cuenta.version)
        e.cobrarACuenta(cuenta.id, cuenta.version, c.id)
    }

    @Test
    fun `al elegir el cliente se ve de qué es la deuda, con fecha, ticket y productos`() {
        e.reloj.ts = java.time.LocalDateTime.parse("2026-12-17T19:36").atZone(e.zona).toInstant().toEpochMilli()
        runBlocking { e.abrirCaja() }
        val pepe = cliente("Pepe")
        fiar(pepe, 1)
        e.reloj.ts += 60_000
        fiar(pepe, 2)
        e.reloj.ts += 60_000
        runBlocking { e.saldarCliente(pepe.id, Cents.of(2), MetodoPago.EFECTIVO, entregado = Cents.of(2)) }

        vm.abrirEnSala()
        vm.elegir(pepe.id)

        val yo = es.laterraza.tpv.application.impresion.nombreParaPapel(Ejemplos.CAMARERO_TABLET.empleadoId)
        assertEquals(
            listOf(
                FilaFiado("17/12/2026 19:38 · Pago P-000001 · Efectivo", "-2,00 €", "Cobró $yo", emptyList(), null, pendiente = false),
                FilaFiado("17/12/2026 19:37 · T-000002", "3,00 €", "Barra · Atendió $yo · Fió $yo", listOf("2 × Caña" to "3,00 €"), "Quedan 2,50 €", pendiente = true),
                FilaFiado("17/12/2026 19:36 · T-000001", "1,50 €", "Barra · Atendió $yo · Fió $yo", listOf("1 × Caña" to "1,50 €"), "Pagado", pendiente = false),
            ),
            vm.estado.value.detalle,
        )
    }

    @Test
    fun `una deuda sin venta sale sin productos, y si el detalle no se lee se puede saldar igual`() {
        runBlocking { e.abrirCaja() }
        val ana = cliente("Ana", Cents.of(5))
        vm.abrirEnSala()
        vm.elegir(ana.id)
        assertEquals(listOf("5,00 €"), vm.estado.value.detalle!!.map { it.importe })
        assertTrue(vm.estado.value.detalle!!.single().productos.isEmpty())

        val rotas = object : es.laterraza.tpv.application.SaleRepository by e.ventas {
            override suspend fun venta(id: String) = throw IllegalStateException("base rota")
        }
        fiar(ana, 1)
        val otro = SaldarViewModel(e.clientes, e.saldarCliente, es.laterraza.tpv.application.cuenta.ConsultarDetalleFiado(e.clientes, rotas, e.cuentas, e.empleados), e.imprimirDetalleFiado, e.zona)
        otro.abrirPara(ana.id)
        assertNull(otro.estado.value.detalle)
        assertTrue(otro.estado.value.puedeSaldar)
    }

    @Test
    fun `la lista solo lleva lo que debe cada uno si se pide, que es para el encargado`() {
        cliente("Paco", Cents.of(3))
        vm.abrirEnSala()
        assertNull(vm.estado.value.clientes!!.single().saldo)
        vm.abrirEnSala(conSaldos = true)
        assertEquals(EstadoSaldo.Correcto(Cents.of(3)), vm.estado.value.clientes!!.single().saldo)
    }

    @Test
    fun `una mesa la atiende uno y la fía otro, y salen los dos con su nombre`() {
        runBlocking {
            e.abrirCaja()
            e.empleados.insertar(es.laterraza.tpv.domain.personal.Empleado("emp-luis", "Luis", es.laterraza.tpv.domain.personal.RolEmpleado.CAMARERO), "x")
        }
        val pepe = cliente("Pepe")
        runBlocking {
            var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2, por = Ejemplos.CAMARERO_TABLET.copy(empleadoId = "emp-luis"))
            c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 1)
            c = e.enviar(c.id, c.version)
            e.cobrarACuenta(c.id, c.version, pepe.id)
        }
        vm.abrirPara(pepe.id)
        val yo = es.laterraza.tpv.application.impresion.nombreParaPapel(Ejemplos.CAMARERO_TABLET.empleadoId)
        assertEquals("Mesa I1 · Atendió Luis · Fió $yo", vm.estado.value.detalle!!.single().contexto)
    }

    @Test
    fun `imprimir el detalle saca lo pendiente sin cobrar ni abrir el cajón`() {
        runBlocking { e.configurarCaja(); e.abrirCaja() }
        val pepe = cliente("Pepe")
        fiar(pepe, 1)
        fiar(pepe, 2)
        runBlocking { e.saldarCliente(pepe.id, Cents.of(2), MetodoPago.EFECTIVO, entregado = Cents.of(2)) }
        val antes = runBlocking { e.trabajos.pendientes() }
        // El justificante dice de qué tickets era el pago: el primero entero y parte del segundo.
        val justificante = antes.single { it.tipo == TipoTrabajo.JUSTIFICANTE }
        assertEquals(
            listOf(DeudaCubierta("T-000001", Cents.of(1, 50)), DeudaCubierta("T-000002", Cents.of(0, 50))),
            DatosJustificante.leer(justificante.textoExtra)!!.cubre,
        )

        vm.abrirPara(pepe.id)
        vm.imprimirDetalle()

        assertTrue(vm.estado.value.detalleEnviado)
        val nuevo = (runBlocking { e.trabajos.pendientes() } - antes.toSet()).single()
        assertEquals(TipoTrabajo.DETALLE_FIADO, nuevo.tipo)
        val papel = DatosDetalleFiado.leer(nuevo.textoExtra)!!
        assertEquals("Pepe", papel.cliente)
        assertEquals(listOf("T-000002" to Cents.of(2, 50)), papel.deudas.map { it.ticket to it.pendiente })
        assertEquals(1, pagos().size)
    }

    @Test
    fun `sin impresora de caja el detalle no se pide y se dice en el diálogo`() {
        val ana = cliente("Ana", Cents.of(5))
        vm.abrirPara(ana.id)
        vm.imprimirDetalle()
        assertFalse(vm.estado.value.detalleEnviado)
        assertEquals(es.laterraza.tpv.application.impresion.SIN_IMPRESORA_CAJA, vm.estado.value.error)
    }
}
