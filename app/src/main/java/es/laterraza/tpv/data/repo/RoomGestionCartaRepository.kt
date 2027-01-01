package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.application.FamiliaGestion
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.PlatoGestion
import es.laterraza.tpv.data.db.CourseEntity
import es.laterraza.tpv.data.db.FamilyEntity
import es.laterraza.tpv.data.db.FormatNameEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.PrepStationEntity
import es.laterraza.tpv.data.db.ProductAllergenEntity
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.data.db.ProductFormatEntity
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.NombreFormato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.sala.Pase
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * La carta tal como la ve el encargado: también lo dado de baja. Editar no
 * borra nada: los formatos y alérgenos quitados se quedan con `is_active = 0`.
 * Las transacciones las abre el caso de uso.
 */
class RoomGestionCartaRepository @Inject constructor(db: PosDatabase) : GestionCartaRepository {

    private val dao = db.catalog()

    private val gestionDao = db.gestion()

    // combine admite cinco flujos: los cuatro primeros se agrupan en uno.
    override fun observar(): Flow<CartaGestion> = combine(
        combine(dao.observeAllFamilies(), dao.observeAllProducts(), dao.observeAllFormats(), dao.observeActiveAllergens(), ::Cuatro),
        gestionDao.observeFormatNames(),
        dao.observeStations(),
        gestionDao.observeCourses(),
    ) { (familias, productos, formatos, alergenos), nombres, puestos, pases ->
        montar(familias, productos, formatos, alergenos, puestos, pases, nombres)
    }

    override suspend fun cambiarImpresorasPuesto(id: String, principal: String?, respaldo: String?) {
        check(gestionDao.updateStationPrinters(id, principal, respaldo) == 1) { "puesto que no existe: $id" }
    }

    private data class Cuatro(
        val familias: List<FamilyEntity>,
        val productos: List<ProductEntity>,
        val formatos: List<ProductFormatEntity>,
        val alergenos: List<ProductAllergenEntity>,
    )

    override suspend fun carta(): CartaGestion = montar(
        dao.allFamilies(), dao.allProducts(), dao.allFormats(), dao.allAllergens(),
        dao.stations(), dao.courses(), gestionDao.formatNames(),
    )

    private fun montar(
        familias: List<FamilyEntity>,
        productos: List<ProductEntity>,
        formatos: List<ProductFormatEntity>,
        alergenos: List<ProductAllergenEntity>,
        puestos: List<PrepStationEntity>,
        pases: List<CourseEntity>,
        nombres: List<FormatNameEntity>,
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
            nombresFormato = nombres.map { it.aDominio() },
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
            description = p.descripcion, offMenu = p.fueraDeCarta, allergensReviewed = p.alergenosRevisados,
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
        val fila = FamilyEntity(f.id, f.nombre, f.orden, isActive = antes?.isActive ?: true, webVisible = f.enWeb)
        if (antes == null) dao.insertFamilies(listOf(fila)) else dao.updateFamily(fila)
    }

    override suspend fun activarPlato(id: String, activo: Boolean) = dao.setProductActive(id, activo)

    override suspend fun activarFamilia(id: String, activa: Boolean) = dao.setFamilyActive(id, activa)

    override suspend fun nombresFormato() = gestionDao.formatNames().map { it.aDominio() }

    override suspend fun guardarNombreFormato(n: NombreFormato) {
        gestionDao.upsertFormatName(n.aEntidad())
        gestionDao.renameFormatsOf(n.id, n.nombre)
    }

    override suspend fun activarNombreFormato(id: String, activo: Boolean) = gestionDao.setFormatNameActive(id, activo)

    override suspend fun guardarPase(p: Pase) =
        gestionDao.upsertCourse(CourseEntity(p.id, p.nombre, p.orden, p.marchaAlEnviar, p.avisoMinutos, p.activo))

    override suspend fun activarPase(id: String, activo: Boolean) = gestionDao.setCourseActive(id, activo)
}
