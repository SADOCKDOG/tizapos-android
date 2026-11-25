package es.laterraza.tpv.data.repo

import androidx.room.withTransaction
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.caja.TurnosRepository
import es.laterraza.tpv.data.db.CashCountEntity
import es.laterraza.tpv.data.db.CashMovementEntity
import es.laterraza.tpv.data.db.CashShiftEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.SaleStatus
import es.laterraza.tpv.data.db.ZReportEntity
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.caja.Cierre
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Movimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.caja.TipoMovimiento
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.MetodoPago
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class RoomTurnosRepository @Inject constructor(private val db: PosDatabase) : TurnosRepository {

    private val dao = db.cashShifts()

    // El turno abierto no tiene recuento que leer.
    override fun observarAbierto(): Flow<Turno?> = dao.observeOpen().map { it?.aDominio(emptyList()) }

    override suspend fun abierto(): Turno? = dao.openNow()?.aDominio(emptyList())

    override suspend fun abrir(turno: Turno): Boolean {
        require(turno.cerrado == null) { "Un turno nuevo se abre sin cierre" }
        return dao.openShift(turno.aEntidad())
    }

    override suspend fun registrarMovimiento(m: Movimiento) = dao.insertMovement(m.aEntidad())

    override suspend fun movimientos(turnoId: String): List<Movimiento> =
        dao.movements(turnoId).map { it.aDominio() }

    override suspend fun cerrar(turnoId: String, cierre: Cierre, resumenJson: String) {
        val resumen = Json.decodeFromString(ResumenCaja.serializer(), resumenJson)
        // El cierre y el Z que se guardan tienen que contar lo mismo; si no, no se escribe nada.
        require(cierre.esperado == resumen.arqueo.esperado) { "El esperado del cierre no coincide con el del Z" }
        require(cierre.descuadre == cierre.recuento.total - cierre.esperado) { "El descuadre no es contado menos esperado" }
        val piezas = cierre.recuento.porDenominacion.orEmpty()
            .map { (denominacion, cantidad) -> CashCountEntity(turnoId, denominacion, cantidad) }
        db.withTransaction {
            // La foto de los totales sale de las ventas y movimientos guardados, no de lo que diga el Z.
            val pagos = db.sales().salesOfShift(turnoId, SaleStatus.COMPLETED.value)
                .flatMap { db.sales().paymentsOf(it.id) }
                .groupBy({ MetodoPago.valueOf(it.method) }, { it.amountCents })
                .mapValues { it.value.sum() }
            val movimientos = dao.movements(turnoId)
            fun total(tipo: TipoMovimiento) = movimientos.filter { it.kind == tipo.name }.sumOf { it.amountCents }
            dao.closeShift(
                id = turnoId,
                ts = cierre.ts,
                closedBy = cierre.porId,
                cashSales = pagos[MetodoPago.EFECTIVO] ?: 0L,
                // Las ventas "A cuenta" no tienen columna: no entran en ninguna.
                cardSales = (pagos[MetodoPago.TARJETA] ?: 0L) + (pagos[MetodoPago.TARJETA_MANUAL] ?: 0L),
                qrSales = 0,
                cashIn = total(TipoMovimiento.ENTRADA),
                cashOut = total(TipoMovimiento.SALIDA),
                counted = cierre.recuento.total.value,
                expected = cierre.esperado.value,
                discrepancy = cierre.descuadre.value,
                reason = cierre.motivo?.name,
                note = cierre.nota,
                zNumber = cierre.numeroZ,
                counts = piezas,
                z = ZReportEntity(turnoId, cierre.numeroZ, cierre.ts, resumenJson),
            )
        }
    }

    /**
     * Uno más que el mayor entre el último Z de los turnos y [Ajuste.ULTIMO_Z], que fija la importación de una
     * copia con los Z que se imprimieron después de ella.
     */
    override suspend fun siguienteNumeroZ(): Int {
        val fijado = db.gestion().setting(Ajuste.ULTIMO_Z)?.toIntOrNull() ?: 0
        return maxOf(fijado, dao.maxZ() ?: 0) + 1
    }

    override suspend fun turno(id: String): Turno? = db.withTransaction {
        dao.byId(id)?.aDominio(dao.counts(id))
    }

    override fun observarCerrados(limite: Int): Flow<List<Turno>> =
        dao.observeClosed(limite).map { filas -> filas.map { it.aDominio(dao.counts(it.id)) } }

    override suspend fun resumenGuardado(turnoId: String): String? = dao.zContent(turnoId)
}

private fun Turno.aEntidad() = CashShiftEntity(
    id = id,
    openedTs = abiertoTs,
    closedTs = null,
    initialCents = fondo.value,
    countedCents = null,
    discrepancyCents = null,
    notes = null,
    businessDate = jornada.toString(),
    openedBy = abiertoPor,
    expectedFloatCents = fondoEsperado?.value,
    floatReason = motivoFondo,
)

/**
 * Un turno anterior a la versión 9 no tiene jornada, quién lo abrió ni quién lo cerró, ni esperado ni Z:
 * se lee igual, con la jornada de la hora de apertura y los huecos a vacío o cero.
 */
private fun CashShiftEntity.aDominio(piezas: List<CashCountEntity>) = Turno(
    id = id,
    jornada = if (businessDate.isBlank()) {
        Instant.ofEpochMilli(openedTs).atZone(RelojDelSistema.ZONA_BAR).toLocalDate()
    } else {
        LocalDate.parse(businessDate)
    },
    abiertoTs = openedTs,
    abiertoPor = openedBy,
    fondo = Cents(initialCents),
    fondoEsperado = expectedFloatCents?.let(::Cents),
    motivoFondo = floatReason,
    cerrado = closedTs?.let { ts ->
        val contado = countedCents ?: 0L
        val descuadre = discrepancyCents ?: 0L
        Cierre(
            ts = ts,
            porId = closedBy.orEmpty(),
            recuento = Recuento(
                porDenominacion = piezas.takeIf { it.isNotEmpty() }?.associate { it.denominationCents to it.quantity },
                total = Cents(contado),
            ),
            esperado = Cents(expectedCents ?: (contado - descuadre)),
            descuadre = Cents(descuadre),
            motivo = discrepancyReason?.let(MotivoDescuadre::valueOf),
            nota = discrepancyNote,
            numeroZ = zNumber ?: 0,
        )
    },
)

private fun Movimiento.aEntidad() = CashMovementEntity(
    id = id,
    shiftId = turnoId,
    ts = ts,
    kind = motivo.tipo.name,
    reason = motivo.name,
    amountCents = importe.value,
    note = nota,
    byId = porId,
)

private fun CashMovementEntity.aDominio() = Movimiento(
    id = id,
    turnoId = shiftId,
    ts = ts,
    motivo = MotivoMovimiento.valueOf(reason),
    importe = Cents(amountCents),
    nota = note,
    porId = byId,
)
