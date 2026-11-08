package es.laterraza.tpv.data.repo

import androidx.room.withTransaction
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.StationTicketEntity
import es.laterraza.tpv.data.db.StationTicketLineEntity
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class RoomOrderRepository @Inject constructor(
    private val db: PosDatabase,
    private val reloj: Clock,
) : OrderRepository {

    private val dao = db.orders()

    override fun observarAbiertas(): Flow<List<Cuenta>> =
        combine(dao.observeOpen(), dao.observeOpenLines()) { cuentas, lineas ->
            val lineasDe = lineas.groupBy { it.orderId }
            cuentas.map { it.aDominio(lineasDe[it.id].orEmpty()) }
        }

    override fun observarCuenta(id: String): Flow<Cuenta?> =
        combine(dao.observeOrder(id), dao.observeLines(id)) { cuenta, lineas -> cuenta?.aDominio(lineas) }

    override suspend fun cuenta(id: String): Cuenta? =
        db.withTransaction { dao.order(id)?.aDominio(dao.lines(id)) }

    override suspend fun abiertaDeMesa(mesaId: String): Cuenta? =
        db.withTransaction { dao.openOfTable(mesaId)?.let { it.aDominio(dao.lines(it.id)) } }

    override suspend fun insertar(cuenta: Cuenta): Unit = db.withTransaction {
        // Comprobar y escribir en la misma transacción: Room no deja que otra
        // escritura se cuele entre las dos.
        if (dao.version(cuenta.id) != null) throw ErrorCuenta.IdRepetido(cuenta.id)
        val mesaId = cuenta.mesaId
        if (mesaId != null && dao.openOfTable(mesaId) != null) {
            throw ErrorCuenta.MesaOcupada(db.catalog().table(mesaId)?.name ?: mesaId)
        }
        dao.insertOrder(cuenta.aEntidad())
        dao.upsertLines(cuenta.lineas.map { it.aEntidad(cuenta.id) })
    }

    override suspend fun actualizar(cuenta: Cuenta, versionEsperada: Long): Unit = db.withTransaction {
        val actual = dao.version(cuenta.id) ?: throw ErrorCuenta.NoEncontrado("la cuenta ${cuenta.id}")
        if (actual != versionEsperada) throw ErrorCuenta.CuentaModificada(versionEsperada, actual)
        dao.updateOrder(cuenta.aEntidad())
        // Upsert y no REPLACE: REPLACE borra la fila antes de insertarla y
        // chocaría con las comandas que ya apuntan a la línea.
        dao.upsertLines(cuenta.lineas.map { it.aEntidad(cuenta.id) })
    }

    override suspend fun cuentaDeLinea(lineaId: String): String? = dao.orderOfLine(lineaId)

    // SQLite no admite más de 999 parámetros por consulta en las versiones antiguas: se pregunta por lotes.
    override suspend fun quienAbrio(cuentaIds: Collection<String>): Map<String, String> = db.withTransaction {
        cuentaIds.distinct().chunked(LOTE_IDS).flatMap { dao.openedBy(it) }.associate { it.id to it.empleadoId }
    }

    override suspend fun abiertas(): List<Cuenta> = db.withTransaction {
        val lineas = dao.openLines().groupBy { it.orderId }
        dao.openOrders().map { it.aDominio(lineas[it.id].orEmpty()) }
    }

    override suspend fun insertarComandas(comandas: List<ComandaPuesto>): Unit = db.withTransaction {
        // De una en una: la segunda comanda del mismo puesto tiene que ver ya la
        // primera para llevar el número siguiente.
        for (c in comandas) {
            val seq = dao.lastSeq(c.puestoId, reloj.inicioDelDia(c.ts)) + 1
            dao.insertTickets(
                listOf(
                    StationTicketEntity(
                        id = c.id,
                        orderId = c.cuentaId,
                        stationId = c.puestoId,
                        kind = c.tipo.name,
                        seq = seq,
                        createdTs = c.ts,
                        createdByEmployeeId = c.empleadoId,
                    ),
                ),
            )
            dao.insertTicketLines(
                c.lineas.map { StationTicketLineEntity(c.id, it.lineaId, it.cantidad, it.nota) },
            )
        }
    }
}

/** Ids por consulta en [RoomOrderRepository.quienAbrio]: por debajo del límite de 999 parámetros de SQLite. */
private const val LOTE_IDS = 500
