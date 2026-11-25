package es.laterraza.tpv.data.repo

import androidx.room.withTransaction
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.data.db.FiscalRecordEntity
import es.laterraza.tpv.data.db.OutboxEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.SaleStatus
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.venta.Venta
import javax.inject.Inject
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** [reloj] da el momento de generar el registro fiscal; por defecto el del sistema, como el que inyecta Hilt. */
class RoomSaleRepository @Inject constructor(
    private val db: PosDatabase,
    private val reloj: Clock = RelojDelSistema(),
) : SaleRepository {

    private val dao = db.sales()

    override suspend fun siguienteNumero(serieId: String): Long = db.withTransaction {
        val numero = dao.nextNumber(serieId) ?: throw ErrorCuenta.NoEncontrado("la serie $serieId")
        dao.advanceSeries(serieId)
        numero
    }

    /**
     * Es el único punto que escribe una venta, así que aquí se engancha su registro fiscal de ensayo (fase 8),
     * en la misma transacción. Un fallo corriente del registro deja la venta guardada; uno grave de la base
     * (ver [anotarRegistroFiscal]) se relanza y deshace el cobro entero.
     */
    override suspend fun registrar(venta: Venta) = db.withTransaction {
        dao.recordSaleWithOutbox(
            sale = venta.aEntidad(),
            lines = venta.lineas.map { it.aEntidad(venta.id) },
            payments = listOf(venta.pagoAEntidad()),
            outbox = OutboxEntity(
                id = "venta-${venta.id}",
                entityType = "sale",
                entityId = venta.id,
                payloadJson = cuerpo(venta).toString(),
                createdTs = venta.ts,
                nextAttemptTs = venta.ts,
            ),
        )
        val escribir = escrituraFiscalDePrueba
        if (escribir == null) anotarRegistroFiscal(db, venta, reloj) else anotarRegistroFiscal(db, venta, reloj, escribir)
    }

    /** Solo para pruebas: sustituye la escritura del registro fiscal para inyectar fallos. Nulo en la app. */
    internal var escrituraFiscalDePrueba: ((FiscalRecordEntity) -> Unit)? = null

    override suspend fun ultimaVentaTs(): Long? = db.sales().lastSaleTs()

    override suspend fun venta(id: String): Venta? = db.withTransaction {
        dao.findById(id)?.aDominio(dao.linesOf(id), dao.paymentsOf(id))
    }

    override suspend fun ventasEntre(desde: Long, hasta: Long): List<Venta> = db.withTransaction {
        dao.salesBetween(desde, hasta).map { it.aDominio(dao.linesOf(it.id), dao.paymentsOf(it.id)) }
    }

    override suspend fun completadasEntre(desde: Long, hasta: Long): List<Venta> = db.withTransaction {
        dao.salesBetweenWithStatus(desde, hasta, SaleStatus.COMPLETED.value).map { it.aDominio(dao.linesOf(it.id), dao.paymentsOf(it.id)) }
    }

    override suspend fun ventasDelTurno(turnoId: String): List<Venta> = db.withTransaction {
        dao.salesOfShift(turnoId, SaleStatus.COMPLETED.value).map { it.aDominio(dao.linesOf(it.id), dao.paymentsOf(it.id)) }
    }

    /**
     * Lo que se subirá al servidor cuando lo haya (fase 3). Lleva lo mismo que
     * el ticket impreso; nunca el nombre de barra, que no está en la venta.
     */
    private fun cuerpo(venta: Venta): JsonObject = buildJsonObject {
        put("id", venta.id)
        put("ticket", venta.ticket)
        put("serie", venta.serieId)
        put("numero", venta.numero)
        put("cuentaId", venta.cuentaId)
        put("ts", venta.ts)
        put("empleadoId", venta.empleadoId)
        put("dispositivoId", venta.dispositivoId)
        put("emisorId", venta.emisorId)
        put("totalCents", venta.total.value)
        put("baseCents", venta.base.value)
        put("cuotaCents", venta.cuota.value)
        putJsonArray("lineas") {
            venta.lineas.forEach { l ->
                addJsonObject {
                    put("id", l.id)
                    put("productoId", l.productoId)
                    put("formatoId", l.formatoId)
                    put("nombre", l.nombre)
                    put("formato", l.nombreFormato)
                    put("cantidad", l.cantidad)
                    put("precioCents", l.precioUnitario.value)
                    put("iva", l.iva.percent)
                    put("invitacion", l.esInvitacion)
                }
            }
        }
        putJsonObject("pago") {
            put("metodo", venta.pago.metodo.name)
            put("importeCents", venta.pago.importe.value)
            put("entregadoCents", venta.pago.entregado?.value)
            put("cambioCents", venta.pago.cambio?.value)
        }
    }
}
