package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.application.FamiliaGestion
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.PlatoGestion
import es.laterraza.tpv.data.db.CourseEntity
import es.laterraza.tpv.data.db.FamilyEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.PrepStationEntity
import es.laterraza.tpv.data.db.ProductAllergenEntity
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.data.db.ProductFormatEntity
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow

/**
 * La carta tal como la ve el encargado: también lo dado de baja. Editar no
 * borra nada: los formatos y alérgenos quitados se quedan con `is_active = 0`.
 * Las transacciones las abre el caso de uso.
 */
class RoomGestionCartaRepository @Inject constructor(db: PosDatabase) : GestionCartaRepository {

    private val dao = db.catalog()

    override fun observar(): Flow<CartaGestion> = combine(
        dao.observeAllFamilies(),
        dao.observeAllProducts(),
        dao.observeAllFormats(),
        dao.observeActiveAllergens(),
        flow { emit(dao.stations() to dao.courses()) },
    ) { familias, productos, formatos, alergenos, (puestos, pases) ->
        montar(familias, productos, formatos, alergenos, puestos, pases)
    }

    override suspend fun carta(): CartaGestion =
        montar(dao.allFamilies(), dao.allProducts(), dao.allFormats(), dao.allAllergens(), dao.stations(), dao.courses())

    private fun montar(
        familias: List<FamilyEntity>,
        productos: List<ProductEntity>,
        formatos: List<ProductFormatEntity>,
        alergenos: List<ProductAllergenEntity>,
        puestos: List<PrepStationEntity>,
        pases: List<CourseEntity>,
    ): CartaGestion {
        val formatosDe = formatos.groupBy { it.productId }.mapValues { (_, todos) ->
            // Un plato sin ningún formato activo sigue a la vista con los suyos dados de baja,
            // para que el encargado pueda editarlo y recuperarlos al guardar.
            todos.filter { it.isActive }.ifEmpty { todos }
        }
        val alergenosDe = alergenos.groupBy { it.productId }
        return CartaGestion(
            familias = familias.map { FamiliaGestion(it.aDominio(), it.isActive) },
            platos = productos.mapNotNull { p ->
                p.aDominio(formatosDe[p.id].orEmpty(), alergenosDe[p.id].orEmpty())?.let { PlatoGestion(it, p.isActive, formatosDeBaja = formatosDe[p.id].orEmpty().none { f -> f.isActive }) }
            },
            puestos = puestos.map { it.aDominio() },
            pases = pases.map { it.aDominio() },
        )
    }

    override suspend fun guardarPlato(p: Producto) {
        // Segunda línea de defensa (el caso de uso ya valida): un formato con el id de otro plato
        // no se reasigna, ni siquiera dado de baja; se rechaza antes de escribir nada.
        val ajenos = p.formatos.mapIndexedNotNull { i, f ->
            val previo = dao.formatAny(f.id)
            if (previo != null && previo.productId != p.id) ErrorCampo("formato.$i", "el formato ${f.id} es de otro plato") else null
        }
        if (ajenos.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(ajenos)
        val antes = dao.productAny(p.id)
        val fila = ProductEntity(
            id = p.id, familyId = p.familiaId, name = p.nombre, vatRate = p.iva.percent,
            stationId = p.puestoId, defaultCourseId = p.paseId,
            barcode = antes?.barcode, qrCode = antes?.qrCode,
            sortOrder = p.orden, isActive = antes?.isActive ?: true,
        )
        if (antes == null) dao.insertProducts(listOf(fila)) else dao.updateProduct(fila)

        val quedan = p.formatos.map { it.id }.toSet()
        dao.formatsOf(p.id).filter { it.id !in quedan }.forEach { dao.updateFormat(it.copy(isActive = false)) }
        p.formatos.forEach { f ->
            val previo = dao.formatAny(f.id)
            val nueva = ProductFormatEntity(
                f.id, p.id, f.nombre, f.precio.value, f.coste?.value,
                stockRatioMilli = previo?.stockRatioMilli, sortOrder = f.orden, isActive = true,
                formatNameId = f.nombreId,
            )
            if (previo == null) dao.insertFormats(listOf(nueva)) else dao.updateFormat(nueva)
        }

        val codigos = p.alergenos.map { it.codigo }
        dao.insertAllergensIgnore(codigos.map { ProductAllergenEntity(p.id, it) })
        dao.setAllergensActive(p.id, codigos)
    }

    override suspend fun guardarFamilia(f: Familia) {
        val antes = dao.familyAny(f.id)
        val fila = FamilyEntity(f.id, f.nombre, f.orden, isActive = antes?.isActive ?: true)
        if (antes == null) dao.insertFamilies(listOf(fila)) else dao.updateFamily(fila)
    }

    override suspend fun activarPlato(id: String, activo: Boolean) = dao.setProductActive(id, activo)

    override suspend fun activarFamilia(id: String, activa: Boolean) = dao.setFamilyActive(id, activa)
}
