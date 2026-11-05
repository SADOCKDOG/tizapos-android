package es.laterraza.tpv.data.repo

import androidx.room.withTransaction
import es.laterraza.tpv.application.caja.TurnosRepository
import es.laterraza.tpv.data.db.CashCountEntity
import es.laterraza.tpv.data.db.CashMovementEntity
import es.laterraza.tpv.data.db.CashShiftEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.ZReportEntity
import es.laterraza.tpv.domain.caja.Cierre
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Movimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.domain.money.Cents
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
        // La foto de los totales sale del propio Z que se guarda, para que las dos cosas no puedan discrepar.
        val resumen = Json.decodeFromString(ResumenCaja.serializer(), resumenJson)
        val tarjeta = resumen.porPago.filter { it.nombre.startsWith("Tarjeta") }.sumOf { it.importe.value }
        val piezas = cierre.recuento.porDenominacion.orEmpty()
            .map { (denominacion, cantidad) -> CashCountEntity(turnoId, denominacion, cantidad) }
        dao.closeShift(
            id = turnoId,
            ts = cierre.ts,
            closedBy = cierre.porId,
            cashSales = resumen.arqueo.ventasEfectivo.value,
            cardSales = tarjeta,
            qrSales = 0,
            cashIn = resumen.arqueo.entradas.value,
            cashOut = resumen.arqueo.salidas.value,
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

    override suspend fun siguienteNumeroZ(): Int = (dao.maxZ() ?: 0) + 1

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

private fun CashShiftEntity.aDominio(piezas: List<CashCountEntity>) = Turno(
    id = id,
    jornada = LocalDate.parse(businessDate),
    abiertoTs = openedTs,
    abiertoPor = openedBy,
    fondo = Cents(initialCents),
    fondoEsperado = expectedFloatCents?.let(::Cents),
    motivoFondo = floatReason,
    cerrado = closedTs?.let { ts ->
        Cierre(
            ts = ts,
            porId = checkNotNull(closedBy) { "Turno $id cerrado sin closed_by" },
            recuento = Recuento(
                porDenominacion = piezas.takeIf { it.isNotEmpty() }?.associate { it.denominationCents to it.quantity },
                total = Cents(checkNotNull(countedCents) { "Turno $id cerrado sin recuento" }),
            ),
            esperado = Cents(checkNotNull(expectedCents) { "Turno $id cerrado sin esperado" }),
            descuadre = Cents(checkNotNull(discrepancyCents) { "Turno $id cerrado sin descuadre" }),
            motivo = discrepancyReason?.let(MotivoDescuadre::valueOf),
            nota = discrepancyNote,
            numeroZ = checkNotNull(zNumber) { "Turno $id cerrado sin número de Z" },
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
