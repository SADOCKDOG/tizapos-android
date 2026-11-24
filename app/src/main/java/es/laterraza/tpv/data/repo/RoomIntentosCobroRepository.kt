package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.tarjeta.IntentosCobroRepository
import es.laterraza.tpv.data.db.CardPaymentAttemptEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private fun CardPaymentAttemptEntity.aDominio() = IntentoCobroTarjeta(
    id = id,
    cuentaId = orderId,
    versionCuenta = orderVersion,
    importe = Cents(amountCents),
    proveedor = ProveedorTarjeta.valueOf(provider),
    referenciaCliente = clientRef,
    referenciaProveedor = providerRef,
    estado = EstadoIntento.valueOf(status),
    codigoTransaccion = transactionCode,
    motivoDenegacion = declineReason,
    resolucion = resolution?.let { ResolucionIntento.valueOf(it) },
    ventaId = saleId,
    creadoTs = createdTs,
    actualizadoTs = updatedTs,
    empleadoId = employeeId,
    resueltoPor = resolvedBy,
)

private fun IntentoCobroTarjeta.aEntidad() = CardPaymentAttemptEntity(
    id = id,
    orderId = cuentaId,
    orderVersion = versionCuenta,
    amountCents = importe.value,
    provider = proveedor.name,
    clientRef = referenciaCliente,
    providerRef = referenciaProveedor,
    status = estado.name,
    transactionCode = codigoTransaccion,
    declineReason = motivoDenegacion,
    resolution = resolucion?.name,
    saleId = ventaId,
    createdTs = creadoTs,
    updatedTs = actualizadoTs,
    employeeId = empleadoId,
    resolvedBy = resueltoPor,
)

/** Repositorio Room de los intentos de cobro con tarjeta (versión 17). Enums por nombre; nunca borra. */
class RoomIntentosCobroRepository @Inject constructor(db: PosDatabase) : IntentosCobroRepository {
    private val dao = db.cardPaymentAttempts()

    override suspend fun insertar(i: IntentoCobroTarjeta) = dao.insert(i.aEntidad())

    override suspend fun actualizar(i: IntentoCobroTarjeta) = dao.update(i.aEntidad())

    override suspend fun intento(id: String): IntentoCobroTarjeta? = dao.byId(id)?.aDominio()

    override suspend fun pendienteDeCuenta(cuentaId: String): IntentoCobroTarjeta? = dao.pendingOf(cuentaId)?.aDominio()

    override suspend fun pendientes(): List<IntentoCobroTarjeta> = dao.pending().map { it.aDominio() }

    override fun observarDeCuenta(cuentaId: String): Flow<IntentoCobroTarjeta?> =
        dao.latestOf(cuentaId).map { it?.aDominio() }

    override suspend fun aprobadosSinVenta(desdeTs: Long): List<IntentoCobroTarjeta> =
        dao.approvedWithoutSale(desdeTs).map { it.aDominio() }

    override suspend fun noCobradosAMano(desdeTs: Long): List<IntentoCobroTarjeta> =
        dao.failedByHand(desdeTs).map { it.aDominio() }

    override suspend fun deVentas(ventaIds: Collection<String>): Map<String, IntentoCobroTarjeta> {
        if (ventaIds.isEmpty()) return emptyMap()
        // Trozos, por el límite de variables de una consulta SQLite.
        return ventaIds.distinct().chunked(500)
            .flatMap { dao.ofSales(it) }
            .map { it.aDominio() }
            .associateBy { it.ventaId!! }
    }
}
