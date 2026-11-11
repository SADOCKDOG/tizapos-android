package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.impresion.impresoraDeCaja
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.estadoSaldo
import es.laterraza.tpv.domain.cuenta.saldoDe
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Puerto de las cuentas de cliente (fiado). Lo implementa `data/repo`, en
 * memoria en las pruebas: así `application/` no sabe nada de Room.
 *
 * Los movimientos no se editan nunca: un error se corrige con otro
 * movimiento, no cambiando uno antiguo. Las transacciones las abre el caso de
 * uso, no el repositorio.
 */
interface CuentasClienteRepository {
    /** Todas las fichas, activas primero y después por nombre. */
    fun observar(): Flow<List<CuentaCliente>>

    suspend fun todos(): List<CuentaCliente>

    suspend fun cliente(id: String): CuentaCliente?

    suspend fun insertar(cliente: CuentaCliente, creadoTs: Long, creadoPor: String)

    /** Solo nombre, apodo y baja lógica: el alta no cambia. */
    suspend fun actualizar(cliente: CuentaCliente)

    suspend fun insertarMovimiento(movimiento: MovimientoFiado)

    /** Los movimientos de un cliente, en el orden en que se dieron. */
    suspend fun movimientos(clienteId: String): List<MovimientoFiado>

    fun observarMovimientos(clienteId: String): Flow<List<MovimientoFiado>>

    /**
     * El siguiente número de justificante de pago, correlativo y sin repetir. Se
     * pide dentro de la transacción del pago: si el pago no se guarda, el número
     * vuelve a quedar libre.
     */
    suspend fun siguienteJustificante(): Long
}

/** Da de alta una ficha «a cuenta» en Gestión. */
class AltaCliente @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
) {
    /**
     * Crea la ficha con el [nombre] tal cual se escribió (recortado) y el
     * [apodo] si lo hay. Un nombre vacío se rechaza y un nombre que ya existe
     * (aunque la ficha esté dada de baja) no se duplica: las fichas son una
     * lista cerrada, dada de alta a mano por el encargado.
     */
    suspend operator fun invoke(nombre: String, apodo: String? = null): CuentaCliente {
        val limpio = nombre.trim()
        if (limpio.isEmpty()) throw ErrorCuenta.TransicionInvalida("El cliente necesita un nombre")
        val apodoLimpio = apodo?.trim()?.takeIf { it.isNotEmpty() }
        val actor = quien.actor()
        return tx.ejecutar {
            if (clientes.todos().any { it.nombre.equals(limpio, ignoreCase = true) }) {
                throw ErrorCuenta.TransicionInvalida("Ya existe un cliente con ese nombre: $limpio")
            }
            val ts = reloj.ahora()
            val cliente = CuentaCliente(
                id = ids.nuevo(),
                nombre = limpio,
                activa = true,
                apodo = apodoLimpio,
            )
            clientes.insertar(cliente, ts, actor.empleadoId)
            auditoria.registrar(
                nuevoEvento(
                    ids, ts, actor, TipoEvento.CLIENTE_DADO_DE_ALTA, TipoEntidad.CLIENTE, cliente.id,
                    buildMap {
                        put("nombre", cliente.nombre)
                        apodoLimpio?.let { put("apodo", it) }
                    },
                ),
            )
            cliente
        }
    }
}

/**
 * Da de baja una ficha de cliente (baja lógica): la ficha y sus movimientos no se
 * borran, y ya no puede recibir cobros «a cuenta» nuevos, pero sí puede saldar
 * su saldo y consultar su historial. No deja evento en el Registro: el alta, el
 * cobro «a cuenta» y cada pago del saldo sí quedan.
 */
class BajaCliente @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
) {
    suspend operator fun invoke(clienteId: String) {
        tx.ejecutar {
            val cliente = clientes.cliente(clienteId)
                ?: throw ErrorCuenta.NoEncontrado("el cliente $clienteId")
            clientes.actualizar(cliente.copy(activa = false))
        }
    }
}

/** Recupera una ficha dada de baja: vuelve a poder recibir cobros «a cuenta». */
class RecuperarCliente @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
) {
    suspend operator fun invoke(clienteId: String) {
        tx.ejecutar {
            val cliente = clientes.cliente(clienteId)
                ?: throw ErrorCuenta.NoEncontrado("el cliente $clienteId")
            clientes.actualizar(cliente.copy(activa = true))
        }
    }
}

/** Una ficha de cliente con su saldo pendiente (ya calculado), o «por revisar» si su libro no cuadra. */
data class ClienteConSaldo(val cliente: CuentaCliente, val saldo: EstadoSaldo)

/** Los clientes «a cuenta» que se pueden ofrecer: solo los activos, con su saldo. */
class ConsultarClientes @Inject constructor(
    private val clientes: CuentasClienteRepository,
) {
    /** Una vez: los activos con su saldo, ordenados como los guarda el puerto. */
    suspend fun listar(): List<ClienteConSaldo> =
        clientes.todos()
            .filter { it.activa }
            .map { ClienteConSaldo(it, saldoDe(it.id, clientes.movimientos(it.id))) }

    /** Según cambian las fichas y los movimientos. */
    operator fun invoke(): Flow<List<ClienteConSaldo>> =
        clientes.observar().map { fichas ->
            fichas
                .filter { it.activa }
                .map { ClienteConSaldo(it, saldoDe(it.id, clientes.movimientos(it.id))) }
        }
}

/**
 * Cobrar «a cuenta»: como [CobrarEnEfectivo], cambiando solo el pago y sin
 * cajón. La deuda queda como un movimiento ALTA vinculado a la venta.
 */
class CobrarACuenta @Inject constructor(
    private val tx: Transaccion,
    private val cuentas: OrderRepository,
    private val clientes: CuentasClienteRepository,
    private val ventas: SaleRepository,
    private val emisores: EmisorRepository,
    private val trabajos: PrintJobRepository,
    private val exigir: ExigirTurno,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val auditoria: AuditLog,
) {
    /**
     * Cierra la cuenta en el turno abierto de hoy con el método «A cuenta»:
     * necesita turno, permiso `COBRAR` (con el PIN del encargado si el camarero
     * no lo tiene) y un cliente activo de la lista. La venta, el movimiento
     * ALTA de la deuda, la cola del ticket y el cierre de la cuenta van en una
     * sola transacción. No abre el cajón ni pide entregado.
     */
    suspend operator fun invoke(cuentaId: String, version: Long, clienteId: String, pin: String? = null): Cobro {
        val actor = quien.actor()
        exigir()
        val autorizadoPor = permiso(actor, Permiso.COBRAR, pin)
        return tx.ejecutar { cobrar(actor, cuentaId, version, clienteId, autorizadoPor) }
    }

    private suspend fun cobrar(actor: Actor, cuentaId: String, version: Long, clienteId: String, autorizadoPor: String): Cobro {
        val turno = exigir()
        val cuenta = cuentas.cuenta(cuentaId) ?: throw ErrorCuenta.NoEncontrado("la cuenta $cuentaId")
        cuenta.exigirVersion(version)
        val cliente = clientes.cliente(clienteId) ?: throw ErrorCuenta.NoEncontrado("el cliente $clienteId")
        if (!cliente.activa) {
            throw ErrorCuenta.TransicionInvalida("El cliente «${cliente.nombre}» está dado de baja: no se le puede cobrar a cuenta")
        }
        val ts = reloj.ahora()
        val ventaId = ids.nuevo()
        // Las reglas primero (nada sin enviar, cliente activo); el número, al final.
        val cobrada = cuenta.cobrar(ventaId, ts)
        val pago = Pago(MetodoPago.A_CUENTA, cuenta.total(), null, null)
        val numero = ventas.siguienteNumero(SERIE_TICKETS)
        val venta = Venta.deCuenta(cuenta, ventaId, SERIE_TICKETS, numero, ts, actor, pago, ids::nuevo)
            .copy(emisorId = emisores.vigente()?.id, turnoId = turno.id, clienteNombre = cliente.nombre)
        ventas.registrar(venta)
        clientes.insertarMovimiento(
            MovimientoFiado(
                id = ids.nuevo(),
                clienteId = cliente.id,
                tipo = TipoMovimientoFiado.ALTA,
                importe = cuenta.total(),
                ventaId = venta.id,
                ts = ts,
                empleadoId = actor.empleadoId,
                dispositivoId = actor.dispositivoId,
            ),
        )
        // Solo el ticket: «A cuenta» no abre el cajón.
        trabajos.insertar(listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.TICKET, venta.id, ts, actor.empleadoId)))
        cuentas.actualizar(cobrada, version)
        auditoria.registrar(
            nuevoEvento(
                ids, ts, actor, TipoEvento.COBRO_A_CUENTA, TipoEntidad.VENTA, venta.id,
                buildMap {
                    put("ticket", venta.ticket)
                    put("cuentaId", cuenta.id)
                    put("clienteId", cliente.id)
                    put("importe", cuenta.total().value.toString())
                    if (autorizadoPor != actor.empleadoId) put("autorizadoPor", autorizadoPor)
                },
            ),
        )
        return Cobro(venta, venta.superaLimiteSimplificada)
    }
}

/**
 * Saldar el saldo pendiente de un cliente: genera una venta normal por el
 * importe saldado (efectivo o tarjeta) y un movimiento PAGO vinculado a ella.
 */
class SaldarCliente @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
    private val ventas: SaleRepository,
    private val emisores: EmisorRepository,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val exigir: ExigirTurno,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val auditoria: AuditLog,
) {
    /**
     * Liquida [importe] del saldo de [clienteId] con [metodo] ([MetodoPago.EFECTIVO] o
     * [MetodoPago.TARJETA]) en el turno abierto de hoy. Un cliente dado de baja
     * también puede saldar: la baja solo impide cobrar «a cuenta» nuevo.
     *
     * Con efectivo, [entregado] es lo que entrega el cliente (debe cubrir el
     * importe; el resto es cambio) y se abre el cajón, salvo que la caja diga
     * que no tiene; con tarjeta, [entregado] sobra y no se abre el cajón. Un
     * importe mayor que el saldo, un saldo negativo o un importe nulo o
     * negativo se rechazan.
     */
    suspend operator fun invoke(
        clienteId: String,
        importe: Cents,
        metodo: MetodoPago,
        entregado: Cents? = null,
        pin: String? = null,
    ): Cobro {
        val actor = quien.actor()
        exigir()
        val autorizadoPor = permiso(actor, Permiso.COBRAR, pin)
        return tx.ejecutar { saldar(actor, clienteId, importe, metodo, entregado, autorizadoPor) }
    }

    private suspend fun saldar(
        actor: Actor,
        clienteId: String,
        importe: Cents,
        metodo: MetodoPago,
        entregado: Cents?,
        autorizadoPor: String,
    ): Cobro {
        val turno = exigir()
        val cliente = clientes.cliente(clienteId) ?: throw ErrorCuenta.NoEncontrado("el cliente $clienteId")
        if (!importe.isPositive()) {
            throw ErrorCuenta.TransicionInvalida("El importe a saldar tiene que ser mayor que cero")
        }
        val pendiente = when (val estado = estadoSaldo(clientes.movimientos(clienteId))) {
            is EstadoSaldo.Correcto -> estado.saldo
            EstadoSaldo.PorRevisar ->
                throw ErrorCuenta.TransicionInvalida("El saldo de «${cliente.nombre}» está por revisar: no se puede saldar")
        }
        if (importe > pendiente) {
            throw ErrorCuenta.TransicionInvalida(
                "El pago (${importe.format()}) supera el saldo pendiente (${pendiente.format()})",
            )
        }
        val pago = when (metodo) {
            MetodoPago.EFECTIVO -> Pago.efectivo(
                importe,
                entregado ?: throw ErrorCuenta.TransicionInvalida("Saldar en efectivo necesita el importe entregado"),
            )
            MetodoPago.TARJETA -> Pago(MetodoPago.TARJETA, importe, null, null)
            else -> throw ErrorCuenta.TransicionInvalida("El saldo solo se salda en efectivo o con tarjeta")
        }
        val ts = reloj.ahora()
        val ventaId = ids.nuevo()
        val numero = ventas.siguienteNumero(SERIE_TICKETS)
        // La venta de liquidación: una línea con el importe saldado y el nombre
        // del cliente, para que el total cuadre y el ticket lo explique.
        val venta = Venta(
            id = ventaId,
            serieId = SERIE_TICKETS,
            numero = numero,
            cuentaId = cliente.id,
            ts = ts,
            empleadoId = actor.empleadoId,
            dispositivoId = actor.dispositivoId,
            lineas = listOf(
                LineaVenta(
                    id = ids.nuevo(),
                    productoId = "fiado-liquidacion",
                    formatoId = "fiado-liquidacion",
                    nombre = "Liquidación fiado",
                    nombreFormato = cliente.nombre,
                    cantidad = 1,
                    precioUnitario = importe,
                    costeUnitario = null,
                    iva = VatRate.EXEMPT,
                    esInvitacion = false,
                ),
            ),
            pago = pago,
            emisorId = emisores.vigente()?.id,
            turnoId = turno.id,
        )
        ventas.registrar(venta)
        clientes.insertarMovimiento(
            MovimientoFiado(
                id = ids.nuevo(),
                clienteId = cliente.id,
                tipo = TipoMovimientoFiado.PAGO,
                importe = importe,
                ventaId = venta.id,
                ts = ts,
                empleadoId = actor.empleadoId,
                dispositivoId = actor.dispositivoId,
            ),
        )
        // Como en el cobro en efectivo: primero el cajón y luego el ticket,
        // pero solo si el pago es en efectivo (la tarjeta no lo abre).
        val ticket = TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.TICKET, venta.id, ts, actor.empleadoId)
        if (metodo == MetodoPago.EFECTIVO) {
            val sinCajon = impresoraDeCaja(impresoras, ajustes)?.tieneCajon == false
            trabajos.insertar(
                if (sinCajon) listOf(ticket)
                else listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.CAJON, venta.id, ts, actor.empleadoId), ticket),
            )
        } else {
            trabajos.insertar(listOf(ticket))
        }
        auditoria.registrar(
            nuevoEvento(
                ids, ts, actor, TipoEvento.PAGO_FIADO, TipoEntidad.VENTA, venta.id,
                buildMap {
                    put("ticket", venta.ticket)
                    put("clienteId", cliente.id)
                    put("importe", importe.value.toString())
                    put("metodo", metodo.name)
                    if (autorizadoPor != actor.empleadoId) put("autorizadoPor", autorizadoPor)
                },
            ),
        )
        return Cobro(venta, venta.superaLimiteSimplificada)
    }
}
