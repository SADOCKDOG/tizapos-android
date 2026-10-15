package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class RoomCatalogRepository @Inject constructor(db: PosDatabase) : CatalogRepository {

    private val dao = db.catalog()

    override fun observarCarta(): Flow<Carta> = combine(
        dao.observeFamilies(),
        dao.observeProducts(),
        dao.observeFormats(),
        dao.observeAllergens(),
        dao.observeNotes(),
    ) { familias, productos, formatos, alergenos, notas ->
        val formatosDe = formatos.groupBy { it.productId }
        val alergenosDe = alergenos.groupBy { it.productId }
        Carta(
            familias = familias.map { it.aDominio() },
            // Un producto sin formatos activos no se puede pedir: no sale en la carta.
            productos = productos.mapNotNull {
                it.aDominio(formatosDe[it.id].orEmpty(), alergenosDe[it.id].orEmpty())
            },
            notas = notas.map { it.aDominio() },
        )
    }

    override fun observarSala(): Flow<PlanoSala> =
        combine(dao.observeAreas(), dao.observeTables()) { zonas, mesas ->
            PlanoSala(zonas.map { it.aDominio() }, mesas.map { it.aDominio() })
        }

    override suspend fun mesa(id: String): Mesa? = dao.table(id)?.aDominio()

    override suspend fun producto(id: String): Producto? =
        dao.product(id)?.aDominio(dao.formatsOf(id), dao.allergensOf(id))

    override suspend fun familia(id: String): Familia? = dao.familyAny(id)?.aDominio()

    override suspend fun pases(): Map<String, Pase> = dao.courses().map { it.aDominio() }.associateBy { it.id }

    override fun observarPases(): Flow<Map<String, Pase>> =
        dao.observeCourses().map { l -> l.map { it.aDominio() }.associateBy { it.id } }

    override suspend fun puestos(): Map<String, Puesto> = dao.stations().map { it.aDominio() }.associateBy { it.id }

    override suspend fun motivoAnulacion(id: String): MotivoAnulacion? = dao.voidReason(id)?.aDominio()

    override suspend fun motivosAnulacion(): List<MotivoAnulacion> = dao.voidReasons().map { it.aDominio() }

    override suspend fun zonaBarra(): Zona? = dao.barArea()?.aDominio()
}
