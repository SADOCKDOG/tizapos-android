package es.laterraza.tpv.data.repo

import androidx.room.withTransaction
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.data.db.AccountMovementEntity
import es.laterraza.tpv.data.db.ClientAccountEntity
import es.laterraza.tpv.application.cuenta.CuentasClienteRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.SettingEntity
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private fun ClientAccountEntity.aDominio() = CuentaCliente(
    id = id,
    nombre = name,
    activa = active,
    apodo = nickname,
)

private fun AccountMovementEntity.aDominio() = MovimientoFiado(
    id = id,
    clienteId = clientId,
    tipo = TipoMovimientoFiado.valueOf(type),
    importe = Cents(amountCents),
    ventaId = saleId,
    ts = ts,
    empleadoId = employeeId,
    dispositivoId = deviceId,
    formaPago = paymentMethod?.let(MetodoPago::valueOf),
    turnoId = shiftId,
    justificante = receiptNumber,
)

/**
 * Repositorio Room de las cuentas de cliente y sus movimientos (versión 12).
 *
 * El dominio ([CuentaCliente]) no guarda cuándo ni quién dio de alta la ficha:
 * por eso [insertar] recibe además el instante y el empleado del alta, que se
 * quedan en `created_ts` y `created_by`. Actualizar la ficha solo toca el
 * nombre, el apodo y la baja lógica; los movimientos no se editan nunca. Las
 * transacciones las abre el caso de uso.
 *
 * El último justificante dado se guarda en `settings` ([Ajuste.ULTIMO_JUSTIFICANTE]):
 * así sobrevive a reiniciar la app y, dentro de la transacción del caso de uso,
 * se deshace con ella si el pago no llega a guardarse.
 */
class RoomCuentasClienteRepository @Inject constructor(private val db: PosDatabase) : CuentasClienteRepository {
    private val dao = db.cuentasCliente()
    private val ajustes = db.gestion()

    /** Todas las fichas, activas primero y después por nombre. */
    override fun observar(): Flow<List<CuentaCliente>> =
        dao.observeClientAccounts().map { l -> l.map { it.aDominio() } }

    override suspend fun todos(): List<CuentaCliente> = dao.clientAccounts().map { it.aDominio() }

    override suspend fun cliente(id: String): CuentaCliente? = dao.clientAccount(id)?.aDominio()

    override suspend fun insertar(cliente: CuentaCliente, creadoTs: Long, creadoPor: String) =
        dao.insertClientAccount(
            ClientAccountEntity(
                id = cliente.id,
                name = cliente.nombre,
                nickname = cliente.apodo,
                active = cliente.activa,
                createdTs = creadoTs,
                createdBy = creadoPor,
            ),
        )

    /** Solo nombre, apodo y baja lógica: el alta no cambia. */
    override suspend fun actualizar(cliente: CuentaCliente) =
        dao.updateClientAccount(cliente.id, cliente.nombre, cliente.apodo, cliente.activa)

    override suspend fun insertarMovimiento(movimiento: MovimientoFiado) =
        dao.insertAccountMovement(
            AccountMovementEntity(
                id = movimiento.id,
                clientId = movimiento.clienteId,
                type = movimiento.tipo.name,
                amountCents = movimiento.importe.value,
                saleId = movimiento.ventaId,
                ts = movimiento.ts,
                employeeId = movimiento.empleadoId,
                deviceId = movimiento.dispositivoId,
                paymentMethod = movimiento.formaPago?.name,
                shiftId = movimiento.turnoId,
                receiptNumber = movimiento.justificante,
            ),
        )

    /** Los movimientos de un cliente, en el orden en que se dieron. */
    override suspend fun movimientos(clienteId: String): List<MovimientoFiado> =
        dao.accountMovements(clienteId).map { it.aDominio() }

    override suspend fun movimiento(id: String): MovimientoFiado? = dao.accountMovement(id)?.aDominio()

    override fun observarMovimientos(clienteId: String): Flow<List<MovimientoFiado>> =
        dao.observeAccountMovements(clienteId).map { l -> l.map { it.aDominio() } }

    override fun observarTodosLosMovimientos(): Flow<List<MovimientoFiado>> =
        dao.observeAllAccountMovements().map { l -> l.map { it.aDominio() } }

    override suspend fun pagosDelTurno(turnoId: String): List<MovimientoFiado> =
        dao.paymentsOfShift(turnoId).map { it.aDominio() }

    /**
     * El siguiente número de justificante: uno más que el mayor entre el contador
     * guardado y el libro (por si el contador faltase). Reserva el número al
     * pedirlo, como `siguienteNumero` de la serie T: dos pagos seguidos sacan
     * números distintos aunque el primero aún no esté en el libro. Abre su propia
     * transacción, que Room une a la del caso de uso si ya hay una.
     */
    override suspend fun siguienteJustificante(): Long = db.withTransaction {
        val guardado = ajustes.setting(Ajuste.ULTIMO_JUSTIFICANTE)?.toLongOrNull() ?: 0L
        val siguiente = maxOf(guardado, dao.maxReceiptNumber() ?: 0L) + 1
        ajustes.upsertSetting(SettingEntity(Ajuste.ULTIMO_JUSTIFICANTE, siguiente.toString()))
        siguiente
    }
}
