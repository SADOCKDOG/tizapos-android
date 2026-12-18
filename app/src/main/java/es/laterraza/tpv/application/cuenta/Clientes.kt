package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.domain.impresion.DeudaCubierta
import es.laterraza.tpv.domain.cuenta.repartoDelPago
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
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.impresion.SIN_IMPRESORA_CAJA
import es.laterraza.tpv.application.impresion.impresoraDeCaja
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.nombresParaPapel
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.application.inventario.lineasVendidas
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
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.ReferenciaOperacion
import es.laterraza.tpv.domain.venta.Venta
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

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

    /** Un movimiento del libro por su id, de cualquier cliente; null si no existe. */
    suspend fun movimiento(id: String): MovimientoFiado?

    fun observarMovimientos(clienteId: String): Flow<List<MovimientoFiado>>

    /**
     * El libro entero, de todos los clientes, en el orden en que se dio. Para las listas con saldo, que tienen que
     * cambiar al fiar o saldar aunque no cambie ninguna ficha.
     */
    fun observarTodosLosMovimientos(): Flow<List<MovimientoFiado>>

    /** Los pagos de deudas que entraron en el turno de caja [turnoId], de todos los clientes, en el orden en que se dieron. */
    suspend fun pagosDelTurno(turnoId: String): List<MovimientoFiado>

    /**
     * El siguiente número de justificante de pago, correlativo y sin repetir. Se
     * pide dentro de la transacción del pago: si el pago no se guarda, el número
     * vuelve a quedar libre.
     */
    suspend fun siguienteJustificante(): Long
}

/** Da de alta una ficha «a cuenta» en Gestión. Solo el encargado. */
class AltaCliente @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    /**
     * Crea la ficha con el [nombre] tal cual se escribió (recortado) y el
     * [apodo] si lo hay. Un nombre vacío se rechaza y un nombre que ya existe
     * (aunque la ficha esté dada de baja) no se duplica: las fichas son una
     * lista cerrada, dada de alta a mano por el encargado. El Registro guarda
     * solo el id: el nombre y el apodo viven en la ficha, que se puede anonimizar.
     */
    suspend operator fun invoke(nombre: String, apodo: String? = null): CuentaCliente {
        val limpio = nombre.trim()
        if (limpio.isEmpty()) throw ErrorCuenta.TransicionInvalida("El cliente necesita un nombre")
        val apodoLimpio = apodo?.trim()?.takeIf { it.isNotEmpty() }
        return tx.ejecutar {
            exigirEncargado(sesion, "dar de alta un cliente")
            clientes.crearFicha(limpio, apodoLimpio, sesion.actor(), null, auditoria, reloj, ids)
        }
    }
}

/**
 * Da de alta un cliente al cobrar «A cuenta», sin salir del cobro (spec 2026-12-18): el encargado sin más; un
 * camarero, con el PIN del encargado ([Permiso.ALTA_CLIENTE]). Las mismas reglas que [AltaCliente]; solo el nombre.
 * En el Registro, quién lo autorizó si no fue quien opera.
 */
class AltaClienteAlFiar @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
    private val quien: QuienOpera,
    private val permiso: ExigirPermiso,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(nombre: String, pin: String?): CuentaCliente {
        val limpio = nombre.trim()
        if (limpio.isEmpty()) throw ErrorCuenta.TransicionInvalida("El cliente necesita un nombre")
        val actor = quien.actor()
        val autorizadoPor = permiso(actor, Permiso.ALTA_CLIENTE, pin)
        return tx.ejecutar {
            clientes.crearFicha(limpio, null, actor, autorizadoPor.takeIf { it != actor.empleadoId }, auditoria, reloj, ids)
        }
    }
}

/** La ficha nueva, con su alta en el Registro (solo el id, y quién lo autorizó si hizo falta). Nombre sin repetir. */
private suspend fun CuentasClienteRepository.crearFicha(
    nombre: String,
    apodo: String?,
    actor: Actor,
    autorizadoPor: String?,
    auditoria: AuditLog,
    reloj: Clock,
    ids: IdGenerator,
): CuentaCliente {
    if (nombreOcupado(nombre)) throw ErrorCuenta.TransicionInvalida("Ya existe un cliente con ese nombre: $nombre")
    val ts = reloj.ahora()
    val cliente = CuentaCliente(id = ids.nuevo(), nombre = nombre, activa = true, apodo = apodo)
    insertar(cliente, ts, actor.empleadoId)
    auditoria.registrar(
        nuevoEvento(
            ids, ts, actor, TipoEvento.CLIENTE_DADO_DE_ALTA, TipoEntidad.CLIENTE, cliente.id,
            autorizadoPor?.let { mapOf("autorizadoPor" to it) } ?: emptyMap(),
        ),
    )
    return cliente
}

/** Un nombre de cliente que ya usa otra ficha (aunque esté dada de baja), sin distinguir mayúsculas. */
private suspend fun CuentasClienteRepository.nombreOcupado(nombre: String, salvo: String? = null): Boolean =
    todos().any { it.id != salvo && it.nombre.equals(nombre, ignoreCase = true) }

/** Con el encargado en Gestión, lee la ficha dentro de la transacción; si no existe, [ErrorCuenta.NoEncontrado]. */
private suspend fun CuentasClienteRepository.fichaParaGestion(sesion: SesionEncargado, clienteId: String, que: String): CuentaCliente {
    exigirEncargado(sesion, que)
    return cliente(clienteId) ?: throw ErrorCuenta.NoEncontrado("el cliente $clienteId")
}

/**
 * Da de baja una ficha de cliente (baja lógica): la ficha y sus movimientos no se
 * borran, y ya no puede recibir cobros «a cuenta» nuevos, pero sí puede saldar
 * su saldo y consultar su historial. Solo el encargado; queda en el Registro por id.
 */
class BajaCliente @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(clienteId: String) {
        tx.ejecutar {
            val cliente = clientes.fichaParaGestion(sesion, clienteId, "dar de baja un cliente")
            if (!cliente.activa) return@ejecutar
            clientes.actualizar(cliente.copy(activa = false))
            auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.CLIENTE_BAJA, TipoEntidad.CLIENTE, cliente.id, emptyMap()))
        }
    }
}

/** Recupera una ficha dada de baja: vuelve a poder recibir cobros «a cuenta». Solo el encargado; queda en el Registro. */
class RecuperarCliente @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(clienteId: String) {
        tx.ejecutar {
            val cliente = clientes.fichaParaGestion(sesion, clienteId, "recuperar un cliente")
            if (cliente.activa) return@ejecutar
            clientes.actualizar(cliente.copy(activa = true))
            auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.CLIENTE_RECUPERADO, TipoEntidad.CLIENTE, cliente.id, emptyMap()))
        }
    }
}

/**
 * Cambia el nombre y el apodo de una ficha, con las reglas del alta (nombre no vacío y sin repetir). Solo el
 * encargado, y nunca en una ficha anonimizada. El Registro guarda el id, no el nombre de antes ni el de después. Lo ya impreso (tickets «a cuenta»,
 * justificantes) no cambia: sus copias salen con el nombre del original.
 */
class RenombrarCliente @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(clienteId: String, nombre: String, apodo: String?) {
        val limpio = nombre.trim()
        val apodoLimpio = apodo?.trim()?.takeIf { it.isNotEmpty() }
        tx.ejecutar {
            val cliente = clientes.fichaParaGestion(sesion, clienteId, "cambiar el nombre de un cliente")
            // Una ficha anonimizada no vuelve a tener nombre: anonimizar otra vez no haría nada y quedaría con datos
            // personales sin forma de borrarlos.
            if (auditoria.clienteAnonimizado(cliente.id)) {
                throw ErrorCuenta.TransicionInvalida("Una ficha anonimizada no se puede renombrar")
            }
            if (limpio.isEmpty()) throw ErrorCuenta.TransicionInvalida("El cliente necesita un nombre")
            if (clientes.nombreOcupado(limpio, salvo = cliente.id)) {
                throw ErrorCuenta.TransicionInvalida("Ya existe un cliente con ese nombre: $limpio")
            }
            if (cliente.nombre == limpio && cliente.apodo == apodoLimpio) return@ejecutar
            clientes.actualizar(cliente.copy(nombre = limpio, apodo = apodoLimpio))
            auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.CLIENTE_RENOMBRADO, TipoEntidad.CLIENTE, cliente.id, emptyMap()))
        }
    }
}

/**
 * Si la ficha [clienteId] ya se anonimizó. La marca es su evento `CLIENTE_ANONIMIZADO` en el Registro, no el texto
 * del nombre: un cliente dado de alta como «Cliente 0003» no está anonimizado.
 */
suspend fun AuditLog.clienteAnonimizado(clienteId: String): Boolean =
    eventosDe(TipoEntidad.CLIENTE, clienteId).any { it.tipo == TipoEvento.CLIENTE_ANONIMIZADO }

/** Cómo se llama una ficha anonimizada: «Cliente 0001». Solo para elegir el número siguiente. */
private val ANONIMO = Regex("""Cliente (\d{4,})""")

/** Los datos personales que guardaban las altas antiguas en el Registro (antes de guardar solo el id). */
private val DATOS_PERSONALES_CLIENTE = setOf("nombre", "apodo")

/**
 * Borra los datos personales de un cliente (spec §5): con el saldo a 0, el nombre pasa a «Cliente NNNN» (el
 * siguiente número libre) y el apodo desaparece. El libro y los justificantes siguen cuadrando, porque van por id.
 * Con saldo pendiente o «por revisar» no se deja y no se cambia nada. Solo el encargado; queda en el Registro.
 *
 * Los trabajos de impresión ya guardados (tickets «a cuenta» y justificantes) no se tocan: sus copias salen igual
 * que el original.
 */
class AnonimizarCliente @Inject constructor(
    private val tx: Transaccion,
    private val clientes: CuentasClienteRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(clienteId: String) {
        tx.ejecutar {
            val cliente = clientes.fichaParaGestion(sesion, clienteId, "anonimizar un cliente")
            when (val estado = estadoSaldo(clientes.movimientos(cliente.id))) {
                EstadoSaldo.PorRevisar -> throw ErrorCuenta.TransicionInvalida(
                    "El saldo de ${cliente.nombre} está por revisar: solo se anonimiza un cliente con el saldo a 0",
                )
                is EstadoSaldo.Correcto -> if (estado.saldo.isPositive()) {
                    throw ErrorCuenta.TransicionInvalida(
                        "${cliente.nombre} tiene ${estado.saldo.format()} pendientes: solo se anonimiza un cliente con el saldo a 0",
                    )
                }
            }
            // La marca de «ya anonimizada» es su evento en el Registro, no el texto del nombre: un cliente dado de
            // alta como «Cliente 0003» sí se anonimiza. Una ya anonimizada no cambia de número ni deja otro evento.
            if (auditoria.clienteAnonimizado(cliente.id)) return@ejecutar
            val ultimo = clientes.todos().mapNotNull { ANONIMO.matchEntire(it.nombre)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0
            clientes.actualizar(cliente.copy(nombre = "Cliente " + (ultimo + 1).toString().padStart(4, '0'), apodo = null))
            // Las altas antiguas guardaban el nombre y el apodo: se quitan de esos eventos, que siguen existiendo.
            val limpiados = auditoria.quitarDatosPersonales(TipoEntidad.CLIENTE, cliente.id, DATOS_PERSONALES_CLIENTE)
            auditoria.registrar(
                nuevoEvento(
                    ids, reloj.ahora(), sesion.actor(), TipoEvento.CLIENTE_ANONIMIZADO, TipoEntidad.CLIENTE, cliente.id,
                    mapOf("eventosLimpiados" to limpiados.toString()),
                ),
            )
        }
    }
}

/** El aviso de un cliente cuyo libro no cuadra: no se le fía ni se le salda hasta revisarlo. */
const val SALDO_POR_REVISAR = "Saldo por revisar"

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
        combine(clientes.observar(), clientes.observarTodosLosMovimientos()) { fichas, libro ->
            val porCliente = libro.groupBy { it.clienteId }
            fichas
                .filter { it.activa }
                .map { ClienteConSaldo(it, saldoDe(it.id, porCliente[it.id].orEmpty())) }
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
    private val descontar: DescontarVenta,
    private val sinCobroTarjeta: ExigirSinCobroTarjeta,
) {
    /**
     * Cierra la cuenta en el turno abierto de hoy con el método «A cuenta»:
     * necesita turno, permiso `COBRAR` (con el PIN del encargado si el camarero
     * no lo tiene) y un cliente activo de la lista. La venta, el movimiento
     * ALTA de la deuda, el descuento de existencias, la cola del ticket y el cierre de la cuenta van en una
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
        sinCobroTarjeta(cuentaId)
        val cuenta = cuentas.cuenta(cuentaId) ?: throw ErrorCuenta.NoEncontrado("la cuenta $cuentaId")
        cuenta.exigirVersion(version)
        val cliente = clientes.cliente(clienteId) ?: throw ErrorCuenta.NoEncontrado("el cliente $clienteId")
        if (!cliente.activa) {
            throw ErrorCuenta.TransicionInvalida("El cliente «${cliente.nombre}» está dado de baja: no se le puede cobrar a cuenta")
        }
        // Con el libro descuadrado no se le fía más hasta que el encargado lo revise (spec §5).
        if (estadoSaldo(clientes.movimientos(cliente.id)) == EstadoSaldo.PorRevisar) {
            throw ErrorCuenta.TransicionInvalida("$SALDO_POR_REVISAR: a «${cliente.nombre}» no se le puede fiar hasta que el encargado lo revise")
        }
        val ts = reloj.ahora()
        val ventaId = ids.nuevo()
        // Las reglas primero (nada sin enviar, cliente activo); el número, al final.
        val cobrada = cuenta.cobrar(ventaId, ts)
        val pago = Pago(MetodoPago.A_CUENTA, cuenta.total(), null, null)
        val numero = ventas.siguienteNumero(SERIE_TICKETS)
        val venta = Venta.deCuenta(cuenta, ventaId, SERIE_TICKETS, numero, ts, actor, pago, ids::nuevo)
            .copy(emisorId = emisores.vigente()?.id, turnoId = turno.id, clienteId = cliente.id, clienteNombre = cliente.nombre)
        ventas.registrar(venta)
        descontar(venta, cuenta.lineasVendidas(), ts, turno.jornada, actor.empleadoId)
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
        // Solo el ticket: «A cuenta» no abre el cajón. El papel lleva el nombre de la ficha de ahora, guardado en el
        // trabajo: las copias salen igual aunque luego se renombre o se anonimice la ficha.
        trabajos.insertar(
            listOf(TrabajoImpresion.deCaja(ids.nuevo(), TipoTrabajo.TICKET, venta.id, ts, actor.empleadoId, textoExtra = cliente.nombre)),
        )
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
    private val numeros: NumerosOperacionRepository,
    private val ventas: SaleRepository,
) {
    /**
     * Cobra [importe] (no más que el saldo) de la deuda de [clienteId] en [forma]: [MetodoPago.EFECTIVO] o
     * [MetodoPago.TARJETA_MANUAL]; cualquier otra se rechaza. Necesita la caja abierta de hoy y el permiso de
     * cobrar (con el PIN del encargado si el camarero no lo tiene). Un cliente dado de baja también puede saldar:
     * la baja solo impide fiarle más. Uno con el saldo «por revisar», no.
     *
     * Con efectivo, [entregado] es lo que da el cliente (cubre el importe; el resto es cambio) y se abre el cajón,
     * salvo que la caja diga que no tiene; con tarjeta manual, [entregado] no se usa y no se abre el cajón.
     * [numeroOperacion] es el del recibo del datáfono, solo con tarjeta manual (null es «Sin recibo»); con efectivo
     * tiene que ser null.
     *
     * El pago, su número de justificante, la fila del número de operación (con tarjeta manual), el cajón, el
     * justificante y el Registro van en una sola transacción: si algo falla no queda nada y el número vuelve a quedar
     * libre. Devuelve el número de justificante.
     */
    suspend operator fun invoke(
        clienteId: String,
        importe: Cents,
        forma: MetodoPago,
        entregado: Cents?,
        numeroOperacion: String? = null,
        pin: String? = null,
    ): Long {
        if (forma != MetodoPago.EFECTIVO && forma != MetodoPago.TARJETA_MANUAL) {
            throw ErrorCuenta.TransicionInvalida("El fiado solo se paga en efectivo o con tarjeta (manual)")
        }
        if (!importe.isPositive()) {
            throw ErrorCuenta.TransicionInvalida("El importe a saldar tiene que ser mayor que cero")
        }
        if (forma != MetodoPago.TARJETA_MANUAL && numeroOperacion != null) {
            throw ErrorCuenta.TransicionInvalida("El número de operación solo va con tarjeta (manual)")
        }
        val numero = numeroOperacionValido(numeroOperacion)
        val actor = quien.actor()
        // Antes del PIN: sin la caja abierta de hoy no se gasta un intento.
        exigir()
        val autorizadoPor = permiso(actor, Permiso.COBRAR, pin)
        return tx.ejecutar { saldar(actor, clienteId, importe, forma, entregado, numero, autorizadoPor) }
    }

    private suspend fun saldar(
        actor: Actor,
        clienteId: String,
        importe: Cents,
        forma: MetodoPago,
        entregado: Cents?,
        numeroOperacion: String?,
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
        // Antes de guardar el pago: de qué tickets se descuenta.
        val libro = clientes.movimientos(cliente.id)
        val cubiertas = repartoDelPago(libro, importe).map { (deudaId, cubierto) ->
            val venta = libro.first { it.id == deudaId }.ventaId?.let { ventas.venta(it) }
            DeudaCubierta(venta?.ticket ?: "Sin ticket", cubierto)
        }
        clientes.insertarMovimiento(movimiento)
        val conTarjeta = forma == MetodoPago.TARJETA_MANUAL
        if (conTarjeta) {
            numeros.insertar(
                ReferenciaOperacion(ids.nuevo(), OrigenCobroTarjeta.FIADO_PAYMENT, movimiento.id, numeroOperacion, ts, actor.empleadoId),
            )
        }
        // El papel lleva el nombre del cliente y de quien cobra, el saldo que queda y el número de operación, tal como
        // son ahora: un número completado después no sale en su copia.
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
            numeroOperacion = numeroOperacion,
            cubre = cubiertas,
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
                    if (conTarjeta) ponerNumeroOperacion(numeroOperacion)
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
