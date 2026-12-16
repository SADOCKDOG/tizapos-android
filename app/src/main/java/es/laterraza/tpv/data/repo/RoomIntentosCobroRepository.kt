package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.tarjeta.IntentosCobroRepository
import es.laterraza.tpv.data.db.CardPaymentAttemptEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.TipoIdOtroAeat
import javax.inject.Inject
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private fun DatosFactura.aJson(): String = Json.encodeToString(
    buildJsonObject {
        put("tipoDocumento", tipoDocumento.name)
        put("numeroAcuerdoFacturacion", numeroAcuerdoFacturacion)
        put("facturaSinIdentifDestinatarioArt61d", facturaSinIdentifDestinatarioArt61d)
        val d = destinatario
        if (d == null) {
            put("destinatario", JsonNull)
        } else {
            put(
                "destinatario",
                buildJsonObject {
                    put("nombreRazon", d.nombreRazon)
                    put("domicilio", d.domicilio)
                    val i = d.identificacion
                    if (i == null) {
                        put("identificacion", JsonNull)
                    } else {
                        put(
                            "identificacion",
                            buildJsonObject {
                                put("nif", i.nif)
                                put("codigoPais", i.codigoPais)
                                put("idFiscalAlternativo", i.idFiscalAlternativo)
                                put("tipoIdOtro", i.tipoIdOtro?.name)
                            },
                        )
                    }
                },
            )
        }
    },
)

private fun String.aDatosFactura(): DatosFactura {
    val root = Json.parseToJsonElement(this).jsonObject
    val destinatario = root["destinatario"]?.takeUnless { it is JsonNull }?.jsonObject?.let { d ->
        val identificacion = d["identificacion"]?.takeUnless { it is JsonNull }?.jsonObject?.let { i ->
            IdentificacionDestinatario(
                nif = i["nif"]?.jsonPrimitive?.contentOrNull,
                codigoPais = i["codigoPais"]?.jsonPrimitive?.contentOrNull,
                idFiscalAlternativo = i["idFiscalAlternativo"]?.jsonPrimitive?.contentOrNull,
                tipoIdOtro = i["tipoIdOtro"]?.jsonPrimitive?.contentOrNull?.let(TipoIdOtroAeat::valueOf),
            )
        }
        DestinatarioFiscal(
            nombreRazon = d.getValue("nombreRazon").jsonPrimitive.content,
            domicilio = d.getValue("domicilio").jsonPrimitive.content,
            identificacion = identificacion,
        )
    }
    return DatosFactura(
        tipoDocumento = TipoDocumentoFactura.valueOf(root.getValue("tipoDocumento").jsonPrimitive.content),
        destinatario = destinatario,
        numeroAcuerdoFacturacion = root["numeroAcuerdoFacturacion"]?.jsonPrimitive?.contentOrNull,
        facturaSinIdentifDestinatarioArt61d =
            root["facturaSinIdentifDestinatarioArt61d"]?.jsonPrimitive?.booleanOrNull ?: false,
    )
}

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
    datosFactura = invoiceDataJson?.aDatosFactura(),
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
    invoiceDataJson = datosFactura?.aJson(),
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
