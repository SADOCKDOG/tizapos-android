package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.personal.TramosRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.WorkPeriodEntity
import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.Tramo
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private fun Tramo.aEntidad() = WorkPeriodEntity(
    id = id,
    employeeId = empleadoId,
    businessDate = jornada.toString(),
    clockIn = entrada,
    clockOut = salida,
    origin = origen.name,
    clockSuspect = relojSospechoso,
    replacesId = sustituyeA,
    superseded = sustituido,
    status = estado.name,
    reason = motivo?.name,
    note = nota,
    correctedBy = corregidoPor,
    correctedTs = corregidoTs,
)

private fun WorkPeriodEntity.aDominio() = Tramo(
    id = id,
    empleadoId = employeeId,
    jornada = LocalDate.parse(businessDate),
    entrada = clockIn,
    salida = clockOut,
    origen = OrigenTramo.valueOf(origin),
    relojSospechoso = clockSuspect,
    sustituyeA = replacesId,
    sustituido = superseded,
    estado = EstadoTramo.valueOf(status),
    motivo = reason?.let { MotivoCorreccion.valueOf(it) },
    nota = note,
    corregidoPor = correctedBy,
    corregidoTs = correctedTs,
)

/** Las transacciones las abre el caso de uso. */
class RoomTramosRepository @Inject constructor(db: PosDatabase) : TramosRepository {
    private val dao = db.personal()

    override suspend fun insertar(t: Tramo) = dao.insertWorkPeriod(t.aEntidad())

    override suspend fun cerrar(id: String, salida: Long, relojSospechoso: Boolean) {
        check(dao.closeWorkPeriod(id, salida, relojSospechoso) == 1) { "El tramo $id no está abierto" }
    }

    override suspend fun marcarSustituido(id: String) {
        check(dao.supersedeWorkPeriod(id) == 1) { "El tramo $id no existe o ya está sustituido" }
    }

    override suspend fun tramo(id: String): Tramo? = dao.workPeriod(id)?.aDominio()

    override suspend fun abierto(empleadoId: String): Tramo? = dao.openWorkPeriod(empleadoId)?.aDominio()

    override suspend fun vigentes(empleadoId: String?, desde: LocalDate, hasta: LocalDate): List<Tramo> =
        dao.currentWorkPeriods(empleadoId, desde.toString(), hasta.toString()).map { it.aDominio() }

    override suspend fun historial(id: String): List<Tramo> {
        val dado = dao.workPeriod(id) ?: return emptyList()
        // Hacia atrás por replaces_id hasta la original; hacia delante, la versión que sustituye a cada una.
        val atras = mutableListOf<WorkPeriodEntity>()
        var anterior: WorkPeriodEntity? = dado
        while (anterior != null) {
            atras += anterior
            anterior = anterior.replacesId?.let { dao.workPeriod(it) }
        }
        val adelante = mutableListOf<WorkPeriodEntity>()
        var siguiente = dao.workPeriodReplacing(dado.id)
        while (siguiente != null) {
            adelante += siguiente
            siguiente = dao.workPeriodReplacing(siguiente.id)
        }
        return (atras.asReversed() + adelante).map { it.aDominio() }
    }

    override suspend fun ultimoTs(): Long? = dao.lastWorkPeriodTs()

    override fun observar(empleadoId: String?, desde: LocalDate, hasta: LocalDate): Flow<List<Tramo>> =
        dao.observeCurrentWorkPeriods(empleadoId, desde.toString(), hasta.toString()).map { l -> l.map { it.aDominio() } }
}
