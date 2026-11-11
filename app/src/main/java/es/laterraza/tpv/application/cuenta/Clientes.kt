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
import es.laterraza.tpv.application.impresion.SIN_IMPRESORA_CAJA
import es.laterraza.tpv.application.impresion.impresoraDeCaja
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.nombresParaPapel
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoSaldo
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.cuenta.estadoSaldo
import es.laterraza.tpv.domain.cuenta.saldoDe
import es.laterraza.tpv.domain.impresion.DatosJustificante
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.numeroJustificante
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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

    /** Los pagos de deudas que entraron en el turno de caja [turnoId], de todos los clientes, en el orden en que se dieron. */
    suspend fun pagosDelTurno(turnoId: String): List<MovimientoFiado>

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
 * Saldar (todo o parte de) la deuda de fiado de un cliente: es un **cobro**, no una venta (spec §4). Guarda un
 * movimiento PAGO en el libro del cliente, con su forma de pago, el turno de caja de hoy, quién, cuándo y su
 * número de justificante (`P-000001`…), y encola el justificante de pago. No crea venta ni pasa por la cola
 * fiscal: el consumo ya se facturó al fiar.
 */
class SaldarCliente @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val emisores: EmisorRepository,
    private val empleados: EmpleadosRepository,
    private val exigir: ExigirTurno,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val auditoria: AuditLog,
) {
    /**
     * Cobra [importe] (no más que el saldo) de la deuda de [clienteId] en [forma]: [MetodoPago.EFECTIVO] o
     * [MetodoPago.TARJETA_MANUAL]; cualquier otra se rechaza. Necesita la caja abierta de hoy y el permiso de
     * cobrar (con el PIN del encargado si el camarero no lo tiene). Un cliente dado de baja también puede saldar:
     * la baja solo impide fiarle más. Uno con el saldo «por revisar», no.
     *
     * Con efectivo, [entregado] es lo que da el cliente (cubre el importe; el resto es cambio) y se abre el cajón,
     * salvo que la caja diga que no tiene; con tarjeta manual, [entregado] no se usa y no se abre el cajón.
     *
     * El pago, su número de justificante, el cajón, el justificante y el Registro van en una sola transacción: si
     * algo falla no queda nada y el número vuelve a quedar libre. Devuelve el número de justificante.
     */
    suspend operator fun invoke(
        clienteId: String,
        importe: Cents,
        forma: MetodoPago,
        entregado: Cents?,
        pin: String? = null,
    ): Long {
        if (forma != MetodoPago.EFECTIVO && forma != MetodoPago.TARJETA_MANUAL) {
            throw ErrorCuenta.TransicionInvalida("El fiado solo se paga en efectivo o con tarjeta (manual)")
        }
        if (!importe.isPositive()) {
            throw ErrorCuenta.TransicionInvalida("El importe a saldar tiene que ser mayor que cero")
        }
        val actor = quien.actor()
        // Antes del PIN: sin la caja abierta de hoy no se gasta un intento.
        exigir()
        val autorizadoPor = permiso(actor, Permiso.COBRAR, pin)
        return tx.ejecutar { saldar(actor, clienteId, importe, forma, entregado, autorizadoPor) }
    }

    private suspend fun saldar(
        actor: Actor,
        clienteId: String,
        importe: Cents,
        forma: MetodoPago,
        entregado: Cents?,
        autorizadoPor: String,
    ): Long {
        val turno = exigir()
        val cliente = clientes.cliente(clienteId) ?: throw ErrorCuenta.NoEncontrado("el cliente $clienteId")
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
        // Con efectivo, lo entregado tiene que cubrir el importe; con tarjeta manual no hay entregado ni cambio.
        val pago = when (forma) {
            MetodoPago.EFECTIVO -> Pago.efectivo(
                importe,
                entregado ?: throw ErrorCuenta.TransicionInvalida("Saldar en efectivo necesita el importe entregado"),
            )
            else -> Pago(forma, importe, null, null)
        }
        val ts = reloj.ahora()
        // Las reglas primero; el número, al final y dentro de la transacción: si algo falla, vuelve a quedar libre.
        val numero = clientes.siguienteJustificante()
        val movimiento = MovimientoFiado(
            id = ids.nuevo(),
            clienteId = cliente.id,
            tipo = TipoMovimientoFiado.PAGO,
            importe = importe,
            ventaId = null,
            ts = ts,
            empleadoId = actor.empleadoId,
            dispositivoId = actor.dispositivoId,
            formaPago = forma,
            turnoId = turno.id,
            justificante = numero,
        )
        clientes.insertarMovimiento(movimiento)
        // El papel lleva el nombre del cliente y de quien cobra, y el saldo que queda, tal como son ahora.
        val datos = DatosJustificante(
            numero = numero,
            ts = ts,
            cliente = cliente.nombre,
            importe = importe,
            forma = forma,
            entregado = pago.entregado,
            saldoPendiente = pendiente - importe,
            cobradoPor = nombresParaPapel(empleados.todos())(actor.empleadoId),
            emisorId = emisores.vigente()?.id,
        )
        val justificante = TrabajoImpresion.deCaja(
            ids.nuevo(), TipoTrabajo.JUSTIFICANTE, movimiento.id, ts, actor.empleadoId, textoExtra = datos.comoTexto(),
        )
        // Como en el cobro en efectivo: primero el cajón y luego el papel; la tarjeta manual no lo abre.
        val abreCajon = forma == MetodoPago.EFECTIVO && impresoraDeCaja(impresoras, ajustes)?.tieneCajon != false
        trabajos.insertar(
            if (abreCajon) listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.CAJON, movimiento.id, ts, actor.empleadoId), justificante)
            else listOf(justificante),
        )
        auditoria.registrar(
            nuevoEvento(
                ids, ts, actor, TipoEvento.PAGO_FIADO, TipoEntidad.CLIENTE, cliente.id,
                buildMap {
                    put("justificante", numeroJustificante(numero))
                    put("movimientoId", movimiento.id)
                    put("turnoId", turno.id)
                    put("importe", importe.value.toString())
                    put("metodo", forma.name)
                    pago.entregado?.let { put("entregado", it.value.toString()) }
                    pago.cambio?.let { put("cambio", it.value.toString()) }
                    if (autorizadoPor != actor.empleadoId) put("autorizadoPor", autorizadoPor)
                },
            ),
        )
        return numero
    }
}

/** El justificante aún no ha salido: reimprimirlo ahora lo sacaría dos veces. */
const val JUSTIFICANTE_AUN_IMPRIMIENDO = "El justificante aún se está imprimiendo"

/**
 * Vuelve a sacar el justificante de pago [justificante] de un cliente, como
 * [es.laterraza.tpv.application.impresion.Reimprimir] con los tickets: si el original salió, una COPIA con los
 * mismos datos; si falló, el mismo trabajo otra vez. Lo puede hacer quien pueda reimprimir un ticket, y queda en
 * el Registro.
 */
class ReimprimirJustificante @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
) {
    suspend operator fun invoke(clienteId: String, justificante: Long) {
        val actor = quien.actor()
        permiso(actor, Permiso.REIMPRIMIR_TICKET, null)
        impresoraDeCaja(impresoras, ajustes) ?: throw ErrorCuenta.TransicionInvalida(SIN_IMPRESORA_CAJA)
        val pago = clientes.movimientos(clienteId)
            .firstOrNull { it.tipo == TipoMovimientoFiado.PAGO && it.justificante == justificante }
            ?: throw ErrorCuenta.NoEncontrado("el justificante ${numeroJustificante(justificante)}")
        val papeles = trabajos.observarDe(pago.id).first().filter { it.tipo == TipoTrabajo.JUSTIFICANTE }
        val original = papeles.firstOrNull { !it.esCopia }
            ?: throw ErrorCuenta.NoEncontrado("el justificante ${numeroJustificante(justificante)}")
        // Con el original aún en cola no se encola otro: saldría dos veces o una COPIA antes que el original.
        if (papeles.any { it.estado == EstadoTrabajo.PENDIENTE }) throw ErrorCuenta.TransicionInvalida(JUSTIFICANTE_AUN_IMPRIMIENDO)
        val fallido = papeles.lastOrNull()?.takeIf { it.estado == EstadoTrabajo.FALLIDO }
        val copia = fallido?.esCopia ?: papeles.any { it.estado == EstadoTrabajo.IMPRESO }
        val ts = reloj.ahora()
        // El trabajo y el evento del Registro, juntos: no sale papel sin su entrada.
        tx.ejecutar {
            if (fallido != null) {
                trabajos.actualizar(fallido.reencolar(ts))
            } else {
                trabajos.insertar(
                    listOf(
                        TrabajoImpresion.deCaja(
                            ids.nuevo(), TipoTrabajo.JUSTIFICANTE, pago.id, ts, actor.empleadoId,
                            esCopia = copia, textoExtra = original.textoExtra,
                        ),
                    ),
                )
            }
            auditoria.registrar(
                nuevoEvento(
                    ids, ts, actor, TipoEvento.JUSTIFICANTE_REIMPRESO, TipoEntidad.CLIENTE, clienteId,
                    mapOf("justificante" to numeroJustificante(justificante), "copia" to if (copia) "1" else "0"),
                ),
            )
        }
    }
}
