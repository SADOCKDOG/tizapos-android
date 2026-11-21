package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.cuenta.NumerosOperacionRepository
import es.laterraza.tpv.data.db.CardOpRefEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.ReferenciaOperacion
import javax.inject.Inject

private fun CardOpRefEntity.aDominio() = ReferenciaOperacion(
    id = id,
    origen = OrigenCobroTarjeta.valueOf(origin),
    origenId = originId,
    numero = opRef,
    ts = ts,
    empleadoId = employeeId,
)

private fun ReferenciaOperacion.aEntidad() = CardOpRefEntity(
    id = id,
    origin = origen.name,
    originId = origenId,
    opRef = numero,
    ts = ts,
    employeeId = empleadoId,
)

/** Repositorio Room de los números de operación (versión 16). El origen se guarda por nombre. Solo inserta. */
class RoomNumerosOperacionRepository @Inject constructor(db: PosDatabase) : NumerosOperacionRepository {
    private val dao = db.cardOpRefs()

    override suspend fun insertar(r: ReferenciaOperacion) = dao.insert(r.aEntidad())

    override suspend fun de(origen: OrigenCobroTarjeta, origenId: String): List<ReferenciaOperacion> =
        dao.of(origen.name, origenId).map { it.aDominio() }

    override suspend fun deVarios(origen: OrigenCobroTarjeta, ids: Collection<String>): Map<String, List<ReferenciaOperacion>> {
        if (ids.isEmpty()) return emptyMap()
        // Trozos, por el límite de variables de una consulta SQLite.
        return ids.distinct().chunked(500)
            .flatMap { dao.ofMany(origen.name, it) }
            .map { it.aDominio() }
            .groupBy { it.origenId }
            .mapValues { (_, filas) -> filas.sortedWith(compareBy({ it.ts }, { it.id })) }
    }
}
