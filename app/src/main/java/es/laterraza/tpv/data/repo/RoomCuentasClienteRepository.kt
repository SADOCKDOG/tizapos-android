package es.laterraza.tpv.data.repo

import es.laterraza.tpv.data.db.AccountMovementEntity
import es.laterraza.tpv.data.db.ClientAccountEntity
import es.laterraza.tpv.application.cuenta.CuentasClienteRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.money.Cents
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
)

/**
 * Repositorio Room de las cuentas de cliente y sus movimientos (versión 11).
 *
 * El dominio ([CuentaCliente]) no guarda cuándo ni quién dio de alta la ficha:
 * por eso [insertar] recibe además el instante y el empleado del alta, que se
 * quedan en `created_ts` y `created_by`. Actualizar la ficha solo toca el
 * nombre, el apodo y la baja lógica; los movimientos no se editan nunca. Las
 * transacciones las abre el caso de uso.
 */
class RoomCuentasClienteRepository @Inject constructor(db: PosDatabase) : CuentasClienteRepository {
    private val dao = db.cuentasCliente()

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
            ),
        )

    /** Los movimientos de un cliente, en el orden en que se dieron. */
    override suspend fun movimientos(clienteId: String): List<MovimientoFiado> =
        dao.accountMovements(clienteId).map { it.aDominio() }

    override fun observarMovimientos(clienteId: String): Flow<List<MovimientoFiado>> =
        dao.observeAccountMovements(clienteId).map { l -> l.map { it.aDominio() } }
}
