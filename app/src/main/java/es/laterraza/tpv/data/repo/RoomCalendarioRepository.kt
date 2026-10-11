package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.ServiceSlotEntity
import es.laterraza.tpv.data.db.SlotUnavailableEntity
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Franja
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class RoomCalendarioRepository @Inject constructor(db: PosDatabase) : CalendarioRepository {

    private val dao = db.gestion()

    override fun observar(): Flow<Calendario> =
        combine(dao.observeSlots(), dao.observeUnavailable()) { franjas, no -> calendario(franjas, no) }

    override suspend fun calendario(): Calendario = calendario(dao.slots(), dao.unavailable().filter { it.isActive })

    override suspend fun guardarFranja(f: Franja) = dao.upsertSlot(f.aEntidad())

    override suspend fun cambiarNoDisponible(franjaId: String, productoId: String, noDisponible: Boolean) {
        dao.insertUnavailableIgnore(SlotUnavailableEntity(franjaId, productoId, noDisponible))
        dao.setUnavailable(franjaId, productoId, noDisponible)
    }

    private fun calendario(franjas: List<ServiceSlotEntity>, no: List<SlotUnavailableEntity>): Calendario {
        val porFranja = no.groupBy({ it.slotId }, { it.productId })
        return Calendario(franjas.map { it.aDominio(porFranja[it.id].orEmpty().toSet()) })
    }
}

internal fun ServiceSlotEntity.aDominio(noDisponibles: Set<String>) = Franja(
    id, name, Franja.diasDe(daysMask), startMin, endMin, hasKitchen, isDefault, noDisponibles, sortOrder,
)

internal fun Franja.aEntidad() = ServiceSlotEntity(id, nombre, mascara(), inicioMin, finMin, conCocina, fueraDeServicio, orden)
