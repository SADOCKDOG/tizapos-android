package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.nuevoCliente
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.impresion.DatosJustificante
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.lineas
import es.laterraza.tpv.domain.impresion.maquetaJustificante
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Saldar un fiado es un cobro con justificante: un PAGO en el libro, sin venta (spec §4). */
class SaldarClienteTest {

    private fun escenario(camarero: Boolean = false, conCaja: Boolean = true) =
        Escenario(quien = QuienCambiable(if (camarero) Ejemplos.CAMARERO_TABLET else Ejemplos.ACTOR)).also {
            it.almacenPin.pin = PIN
            if (conCaja) runBlocking { it.abrirCaja() }
        }

    /** Da de alta a «Paco» y le fía una mesa con dos cañas: 3,00 € de deuda, con su venta «a cuenta». */
    private suspend fun Escenario.conDeuda(nombre: String = "Paco"): CuentaCliente {
        val cliente = nuevoCliente(nombre)
        var c = abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = enviar(c.id, c.version)
        CobrarACuenta(tx, cuentas, clientes, ventas, emisores, trabajos, exigirTurno, reloj, ids, quien, exigirPermiso, auditoria, descontarVenta, sinCobroTarjeta)
            .invoke(c.id, c.version, cliente.id)
        return cliente
    }

    private suspend fun Escenario.saldo(clienteId: String) =
        es.laterraza.tpv.domain.cuenta.estadoSaldo(clientes.movimientos(clienteId))

    private fun Escenario.pagos() = clientes.guardados.filter { it.tipo == TipoMovimientoFiado.PAGO }

    private fun Escenario.trabajosDe(origenId: String) = trabajos.flujo.value.filter { it.origenId == origenId }

    @Test
    fun `en efectivo guarda el pago con forma, turno, quién, cuándo y justificante, sin venta`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val cliente = e.conDeuda()
        val ventasAntes = e.ventas.ventas.toMap()
        val turno = e.turnos.abierto()!!

        val numero = e.saldarCliente(cliente.id, Cents.of(2), MetodoPago.EFECTIVO, entregado = Cents.of(5))

        assertEquals(1L, numero)
        val pago = e.pagos().single()
        assertEquals(cliente.id, pago.clienteId)
        assertEquals(Cents.of(2), pago.importe)
        assertEquals(MetodoPago.EFECTIVO, pago.formaPago)
        assertEquals(turno.id, pago.turnoId)
        assertEquals(1L, pago.justificante)
        assertEquals(Ejemplos.ACTOR.empleadoId, pago.empleadoId)
        assertEquals(Ejemplos.ACTOR.dispositivoId, pago.dispositivoId)
        assertEquals(e.reloj.ahora(), pago.ts)
        assertNull(pago.ventaId)
        // Ninguna venta nueva: solo sigue la «a cuenta» de origen, y la serie T no avanza.
        assertEquals(ventasAntes, e.ventas.ventas)
        assertEquals(2L, e.ventas.siguienteNumero("T"))
        assertEquals(EstadoSaldo.Correcto(Cents.of(1)), e.saldo(cliente.id))
    }

    @Test
    fun `en efectivo abre el cajón y encola el justificante con sus datos y el cambio`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val cliente = e.conDeuda()
        e.saldarCliente(cliente.id, Cents.of(2), MetodoPago.EFECTIVO, entregado = Cents.of(5))
        val pago = e.pagos().single()

        val trabajos = e.trabajosDe(pago.id)
        assertEquals(listOf(TipoTrabajo.CAJON, TipoTrabajo.JUSTIFICANTE), trabajos.map { it.tipo })
        val justificante = trabajos.last()
        assertEquals(false, justificante.esCopia)
        assertEquals(
            DatosJustificante(
                numero = 1, ts = pago.ts, cliente = "Paco", importe = Cents.of(2), forma = MetodoPago.EFECTIVO,
                entregado = Cents.of(5), saldoPendiente = Cents.of(1), cobradoPor = "Encargado", emisorId = e.emisores.vigente()?.id, cubre = listOf(es.laterraza.tpv.domain.impresion.DeudaCubierta("T-000001", Cents.of(2)))
            ),
            DatosJustificante.leer(justificante.textoExtra),
        )
        assertEquals(Cents.of(3), DatosJustificante.leer(justificante.textoExtra)!!.cambio)
    }

    @Test
    fun `en efectivo sin cajón en la caja solo sale el justificante`() = runTest {
        val e = escenario().also { it.configurarCaja(conCajon = false) }
        val cliente = e.conDeuda()
        e.saldarCliente(cliente.id, Cents.of(3), MetodoPago.EFECTIVO, entregado = Cents.of(3))
        assertEquals(listOf(TipoTrabajo.JUSTIFICANTE), e.trabajosDe(e.pagos().single().id).map { it.tipo })
    }

    @Test
    fun `con tarjeta manual no abre el cajón ni guarda entregado`() = runTest {
        val e = escenario().also { it.configurarCaja(conCajon = true) }
        val cliente = e.conDeuda()
        val numero = e.saldarCliente(cliente.id, Cents.of(3), MetodoPago.TARJETA_MANUAL, entregado = null)

        assertEquals(1L, numero)
        val pago = e.pagos().single()
        assertEquals(MetodoPago.TARJETA_MANUAL, pago.formaPago)
        assertEquals(listOf(TipoTrabajo.JUSTIFICANTE), e.trabajosDe(pago.id).map { it.tipo })
        assertTrue(e.trabajos.flujo.value.none { it.tipo == TipoTrabajo.CAJON })
        val datos = DatosJustificante.leer(e.trabajosDe(pago.id).single().textoExtra)!!
        assertNull(datos.entregado)
        assertEquals(Cents.ZERO, datos.saldoPendiente)
        assertEquals(EstadoSaldo.Correcto(Cents.ZERO), e.saldo(cliente.id))
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.PAGO_FIADO }
        assertEquals("TARJETA_MANUAL", ev.datos["metodo"])
        assertNull(ev.datos["entregado"])
        assertNull(ev.datos["cambio"])
    }

    @Test
    fun `deja su evento en el Registro con el id del cliente, sin nombre`() = runTest {
        val e = escenario()
        val cliente = e.conDeuda()
        e.saldarCliente(cliente.id, Cents.of(2), MetodoPago.EFECTIVO, entregado = Cents.of(5))
        val pago = e.pagos().single()
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.PAGO_FIADO }
        assertEquals(TipoEntidad.CLIENTE, ev.tipoEntidad)
        assertEquals(cliente.id, ev.entidadId)
        assertEquals("P-000001", ev.datos["justificante"])
        assertEquals(pago.id, ev.datos["movimientoId"])
        assertEquals(pago.turnoId, ev.datos["turnoId"])
        assertEquals("200", ev.datos["importe"])
        assertEquals("EFECTIVO", ev.datos["metodo"])
        assertEquals("500", ev.datos["entregado"])
        assertEquals("300", ev.datos["cambio"])
        assertNull(ev.datos["autorizadoPor"])
        assertTrue(ev.datos.values.none { it.contains("Paco") })
    }

    @Test
    fun `los justificantes son correlativos`() = runTest {
        val e = escenario()
        val paco = e.conDeuda("Paco")
        val ana = e.conDeuda("Ana")
        assertEquals(1L, e.saldarCliente(paco.id, Cents.of(1), MetodoPago.EFECTIVO, entregado = Cents.of(1)))
        assertEquals(2L, e.saldarCliente(ana.id, Cents.of(1), MetodoPago.TARJETA_MANUAL, entregado = null))
        assertEquals(3L, e.saldarCliente(paco.id, Cents.of(2), MetodoPago.TARJETA_MANUAL, entregado = null))
        assertEquals(listOf(1L, 2L, 3L), e.pagos().map { it.justificante })
    }

    @Test
    fun `un fallo dentro de la transacción no deja pago ni trabajos y el número queda libre`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val cliente = e.conDeuda()
        val falla = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) = error("Se ha caído la luz")
        }
        val caso = SaldarCliente(
            e.tx, e.clientes, e.trabajos, e.impresoras, e.ajustes, e.emisores, e.empleados, e.exigirTurno,
            e.reloj, e.ids, e.quien, e.exigirPermiso, falla, e.numerosOperacion, e.ventas,
        )
        val trabajosAntes = e.trabajos.flujo.value
        assertTrue(runCatching { caso(cliente.id, Cents.of(1), MetodoPago.EFECTIVO, Cents.of(1)) }.isFailure)
        assertTrue(e.pagos().isEmpty())
        assertEquals(trabajosAntes, e.trabajos.flujo.value)
        assertEquals(EstadoSaldo.Correcto(Cents.of(3)), e.saldo(cliente.id))
        // El siguiente pago usa el número que el fallido no llegó a gastar.
        assertEquals(1L, e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.EFECTIVO, entregado = Cents.of(1)))
    }

    @Test
    fun `un importe mayor que el saldo se rechaza y dice el saldo`() = runTest {
        val e = escenario()
        val cliente = e.conDeuda()
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> {
            e.saldarCliente(cliente.id, Cents.of(4), MetodoPago.EFECTIVO, entregado = Cents.of(5))
        }
        assertTrue(fallo.message!!.contains("3,00 €"))
        assertTrue(e.pagos().isEmpty())
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.PAGO_FIADO })
        assertEquals(1L, e.clientes.siguienteJustificante())
    }

    @Test
    fun `un importe nulo o negativo se rechaza`() = runTest {
        val e = escenario()
        val cliente = e.conDeuda()
        esperaError<ErrorCuenta.TransicionInvalida> { e.saldarCliente(cliente.id, Cents.ZERO, MetodoPago.TARJETA_MANUAL, null) }
        esperaError<ErrorCuenta.TransicionInvalida> { e.saldarCliente(cliente.id, Cents(-100), MetodoPago.TARJETA_MANUAL, null) }
        assertTrue(e.pagos().isEmpty())
    }

    @Test
    fun `un cliente con el saldo por revisar no puede saldar`() = runTest {
        val e = escenario()
        val cliente = e.nuevoCliente("Paco")
        e.clientes.insertarMovimiento(
            MovimientoFiado("m-raro", cliente.id, TipoMovimientoFiado.PAGO, Cents.of(1), null, Ejemplos.T0, "emp-encargado"),
        )
        assertEquals(EstadoSaldo.PorRevisar, e.saldo(cliente.id))
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> {
            e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.EFECTIVO, entregado = Cents.of(1))
        }
        assertTrue(fallo.message!!.contains("por revisar"))
        assertEquals(1, e.clientes.guardados.size)
    }

    @Test
    fun `solo se acepta efectivo o tarjeta manual`() = runTest {
        val e = escenario()
        val cliente = e.conDeuda()
        esperaError<ErrorCuenta.TransicionInvalida> { e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.TARJETA, null) }
        esperaError<ErrorCuenta.TransicionInvalida> { e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.A_CUENTA, null) }
        assertTrue(e.pagos().isEmpty())
    }

    @Test
    fun `en efectivo hace falta lo entregado y que llegue`() = runTest {
        val e = escenario()
        val cliente = e.conDeuda()
        esperaError<ErrorCuenta.TransicionInvalida> { e.saldarCliente(cliente.id, Cents.of(2), MetodoPago.EFECTIVO, null) }
        esperaError<ErrorCuenta.ImporteInsuficiente> { e.saldarCliente(cliente.id, Cents.of(2), MetodoPago.EFECTIVO, Cents.of(1)) }
        assertTrue(e.pagos().isEmpty())
    }

    @Test
    fun `con la caja cerrada se pide abrirla y no se guarda nada`() = runTest {
        val e = escenario(conCaja = false)
        val cliente = e.nuevoCliente("Paco")
        e.clientes.insertarMovimiento(
            MovimientoFiado("m-alta", cliente.id, TipoMovimientoFiado.ALTA, Cents.of(3), "venta-antigua", Ejemplos.T0, "emp-encargado"),
        )
        esperaError<ErrorCaja.CajaCerrada> { e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.TARJETA_MANUAL, null) }
        assertTrue(e.pagos().isEmpty())
        assertTrue(e.trabajos.flujo.value.none { it.tipo == TipoTrabajo.JUSTIFICANTE })
        assertEquals(1L, e.clientes.siguienteJustificante())
    }

    @Test
    fun `con una caja de otra jornada sin cerrar no se salda`() = runTest {
        val e = escenario()
        val cliente = e.conDeuda()
        e.reloj.ts += 24 * 3_600_000L
        esperaError<ErrorCaja.CajaDeOtraJornada> { e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.EFECTIVO, Cents.of(1)) }
        assertTrue(e.pagos().isEmpty())
    }

    @Test
    fun `con el interruptor apagado el camarero necesita el PIN del encargado`() = runTest {
        val e = escenario(camarero = true)
        val cliente = e.conDeuda()
        e.ajustes.guardar(Ajuste.CAMAREROS_COBRAN, "0")
        esperaError<ErrorCuenta.PinNecesario> { e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.TARJETA_MANUAL, null) }
        esperaError<ErrorCuenta.PinIncorrecto> { e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.TARJETA_MANUAL, null, pin = "9999") }
        assertTrue(e.pagos().isEmpty())
        e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.TARJETA_MANUAL, null, pin = PIN)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.PAGO_FIADO }
        assertEquals("emp-encargado", ev.datos["autorizadoPor"])
        assertEquals("emp-camarero", e.pagos().single().empleadoId)
    }

    @Test
    fun `con el interruptor encendido el camarero salda sin PIN`() = runTest {
        val e = escenario(camarero = true)
        val cliente = e.conDeuda()
        assertEquals(1L, e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.TARJETA_MANUAL, null))
        val datos = DatosJustificante.leer(e.trabajos.flujo.value.single { it.tipo == TipoTrabajo.JUSTIFICANTE }.textoExtra)!!
        assertEquals("Camarero", datos.cobradoPor)
    }

    @Test
    fun `un cliente dado de baja con saldo puede saldar`() = runTest {
        val e = escenario()
        val cliente = e.conDeuda()
        e.clientes.darDeBaja(cliente.id)
        assertEquals(1L, e.saldarCliente(cliente.id, Cents.of(3), MetodoPago.TARJETA_MANUAL, null))
        assertEquals(EstadoSaldo.Correcto(Cents.ZERO), e.saldo(cliente.id))
    }

    @Test
    fun `un cliente que no existe se rechaza`() = runTest {
        val e = escenario()
        esperaError<ErrorCuenta.NoEncontrado> { e.saldarCliente("nadie", Cents.of(1), MetodoPago.TARJETA_MANUAL, null) }
    }

    // --- Número de operación ---

    @Test
    fun `con tarjeta manual y número guarda la fila del pago y el justificante lo lleva`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val cliente = e.conDeuda()
        e.saldarCliente(cliente.id, Cents.of(3), MetodoPago.TARJETA_MANUAL, null, numeroOperacion = "482913")
        val pago = e.pagos().single()

        val fila = e.numerosOperacion.guardadas.single()
        assertEquals(OrigenCobroTarjeta.FIADO_PAYMENT, fila.origen)
        assertEquals(pago.id, fila.origenId)
        assertEquals("482913", fila.numero)
        assertEquals(pago.ts, fila.ts)
        assertEquals(Ejemplos.ACTOR.empleadoId, fila.empleadoId)
        val datos = DatosJustificante.leer(e.trabajosDe(pago.id).single().textoExtra)!!
        assertEquals("482913", datos.numeroOperacion)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.PAGO_FIADO }
        assertEquals("482913", ev.datos["numeroOperacion"])
        assertNull(ev.datos["sinRecibo"])
    }

    @Test
    fun `con tarjeta manual sin recibo guarda una fila sin número`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val cliente = e.conDeuda()
        e.saldarCliente(cliente.id, Cents.of(3), MetodoPago.TARJETA_MANUAL, null)
        val pago = e.pagos().single()

        val fila = e.numerosOperacion.guardadas.single()
        assertEquals(OrigenCobroTarjeta.FIADO_PAYMENT, fila.origen)
        assertEquals(pago.id, fila.origenId)
        assertNull(fila.numero)
        assertNull(DatosJustificante.leer(e.trabajosDe(pago.id).single().textoExtra)!!.numeroOperacion)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.PAGO_FIADO }
        assertEquals("true", ev.datos["sinRecibo"])
        assertNull(ev.datos["numeroOperacion"])
    }

    @Test
    fun `en efectivo no guarda fila y con número se rechaza`() = runTest {
        val e = escenario()
        val cliente = e.conDeuda()
        esperaError<ErrorCuenta.TransicionInvalida> {
            e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.EFECTIVO, Cents.of(1), numeroOperacion = "482913")
        }
        assertTrue(e.pagos().isEmpty())
        e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.EFECTIVO, Cents.of(1))
        assertTrue(e.numerosOperacion.guardadas.isEmpty())
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.PAGO_FIADO }
        assertNull(ev.datos["sinRecibo"])
        assertNull(ev.datos["numeroOperacion"])
    }

    @Test
    fun `un número no válido no salda`() = runTest {
        val e = escenario()
        val cliente = e.conDeuda()
        val fallo = esperaError<ErrorCuenta.TransicionInvalida> {
            e.saldarCliente(cliente.id, Cents.of(1), MetodoPago.TARJETA_MANUAL, null, numeroOperacion = "12-34")
        }
        assertEquals("Número de operación no válido", fallo.message)
        assertTrue(e.pagos().isEmpty())
        assertTrue(e.numerosOperacion.guardadas.isEmpty())
    }

    @Test
    fun `si saldar falla no queda ninguna fila`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val cliente = e.conDeuda()
        val falla = object : AuditLog by e.auditoria {
            override suspend fun registrar(evento: EventoAuditoria) = error("Se ha caído la luz")
        }
        val caso = SaldarCliente(
            e.tx, e.clientes, e.trabajos, e.impresoras, e.ajustes, e.emisores, e.empleados, e.exigirTurno,
            e.reloj, e.ids, e.quien, e.exigirPermiso, falla, e.numerosOperacion, e.ventas,
        )
        assertTrue(runCatching { caso(cliente.id, Cents.of(1), MetodoPago.TARJETA_MANUAL, null, "482913") }.isFailure)
        assertTrue(e.numerosOperacion.guardadas.isEmpty())
    }

    @Test
    fun `un número completado después no sale en el justificante reimpreso`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val cliente = e.conDeuda()
        e.saldarCliente(cliente.id, Cents.of(3), MetodoPago.TARJETA_MANUAL, null)
        val pago = e.pagos().single()
        val original = e.trabajosDe(pago.id).single()
        e.trabajos.actualizar(original.impreso("imp-caja", e.reloj.ahora()))

        e.anadirNumeroOperacion(OrigenCobroTarjeta.FIADO_PAYMENT, pago.id, "482913")
        e.reimprimirJustificante(cliente.id, 1L)

        val copia = e.trabajosDe(pago.id).last()
        assertTrue(copia.esCopia)
        assertEquals(original.textoExtra, copia.textoExtra)
        val datos = DatosJustificante.leer(copia.textoExtra)!!
        assertNull(datos.numeroOperacion)
        val papel = maquetaJustificante(datos, Ejemplos.EMISOR, java.time.ZoneId.of("Europe/Madrid"), 48, copia = true).lineas(48)
        assertTrue(papel.none { it.contains("Op.") })
        // El número sí está en la lista del cierre.
        assertEquals("482913", e.cobrosConTarjeta().cobros.single().numero)
    }

    // --- Reimprimir ---

    @Test
    fun `reimprimir un justificante ya impreso saca una copia igual al original`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val cliente = e.conDeuda()
        e.saldarCliente(cliente.id, Cents.of(2), MetodoPago.EFECTIVO, entregado = Cents.of(5))
        val pago = e.pagos().single()
        val original = e.trabajosDe(pago.id).single { it.tipo == TipoTrabajo.JUSTIFICANTE }
        e.trabajos.actualizar(original.impreso("imp-caja", e.reloj.ahora()))
        // Aunque la ficha cambie después, la copia sale con los datos del original.
        e.clientes.actualizar(cliente.copy(nombre = "Francisco"))

        e.reimprimirJustificante(cliente.id, 1L)

        val copia = e.trabajosDe(pago.id).filter { it.tipo == TipoTrabajo.JUSTIFICANTE }.last()
        assertTrue(copia.esCopia)
        assertEquals(EstadoTrabajo.PENDIENTE, copia.estado)
        assertEquals(original.textoExtra, copia.textoExtra)
        // Sin cajón: reimprimir no abre la caja.
        assertEquals(1, e.trabajosDe(pago.id).count { it.tipo == TipoTrabajo.CAJON })
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.JUSTIFICANTE_REIMPRESO }
        assertEquals(cliente.id, ev.entidadId)
        assertEquals("P-000001", ev.datos["justificante"])
        assertEquals("1", ev.datos["copia"])
    }

    @Test
    fun `reimprimir un justificante que no salió lo vuelve a encolar sin COPIA`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val cliente = e.conDeuda()
        e.saldarCliente(cliente.id, Cents.of(3), MetodoPago.TARJETA_MANUAL, null)
        val pago = e.pagos().single()
        val original = e.trabajosDe(pago.id).single()
        e.trabajos.actualizar(original.fallido("Sin papel"))

        e.reimprimirJustificante(cliente.id, 1L)

        val trabajos = e.trabajosDe(pago.id)
        assertEquals(1, trabajos.size)
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.single().estado)
        assertEquals(false, trabajos.single().esCopia)
    }

    @Test
    fun `reimprimir con el original aún en cola se rechaza`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val cliente = e.conDeuda()
        e.saldarCliente(cliente.id, Cents.of(3), MetodoPago.TARJETA_MANUAL, null)
        esperaError<ErrorCuenta.TransicionInvalida> { e.reimprimirJustificante(cliente.id, 1L) }
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.JUSTIFICANTE })
    }

    @Test
    fun `reimprimir un justificante que no es de ese cliente se rechaza`() = runTest {
        val e = escenario().also { it.configurarCaja() }
        val paco = e.conDeuda("Paco")
        val ana = e.nuevoCliente("Ana")
        e.saldarCliente(paco.id, Cents.of(3), MetodoPago.TARJETA_MANUAL, null)
        esperaError<ErrorCuenta.NoEncontrado> { e.reimprimirJustificante(ana.id, 1L) }
        esperaError<ErrorCuenta.NoEncontrado> { e.reimprimirJustificante(paco.id, 2L) }
    }

    companion object {
        const val PIN = "1234"
    }
}
