package es.laterraza.tpv.data.seed

import es.laterraza.tpv.data.db.CourseEntity
import es.laterraza.tpv.data.db.DiningAreaEntity
import es.laterraza.tpv.data.db.FamilyEntity
import es.laterraza.tpv.data.db.NotePresetEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.PrepStationEntity
import es.laterraza.tpv.data.db.ProductAllergenEntity
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.data.db.ProductFormatEntity
import es.laterraza.tpv.data.db.TableEntity
import java.io.File

/**
 * La semilla de release: la carta y la sala reales, de [fichero]
 * (`carta-sala.json` en la carpeta propia de la app, que se copia por USB o
 * con adb). Sin fichero, la carta queda vacía. Con un fichero que no es
 * válido, lanza `CartaNoValida` y el arranque enseña los errores: no entra
 * una carta a medias.
 *
 * Como toda semilla, solo se lee con la base sin productos (ver `Inicializador`).
 */
class SemillaDesdeFichero(private val fichero: File) : SemillaInicial {

    override suspend fun cargar(db: PosDatabase) {
        if (!fichero.isFile) return
        val carta = leerFicheroCarta(fichero.readText())
        val c = db.catalog()
        // Barra solo hay una: si ya existe (la creó `asegurarBarra`), la del fichero sobra.
        val hayBarra = c.barArea() != null
        c.insertAreas(carta.zonas.filter { it.tieneMesas || !hayBarra }.map { DiningAreaEntity(it.id, it.nombre, it.tieneMesas, it.orden) })
        c.insertTables(carta.mesas.map { TableEntity(it.id, it.zonaId, it.nombre, it.plazas, it.orden) })
        c.insertStations(carta.puestos.map { PrepStationEntity(it.id, it.nombre, notifyBarOrders = it.avisaPedidosBarra, isKitchen = it.esCocina) })
        c.insertCourses(carta.pases.map { CourseEntity(it.id, it.nombre, it.orden, fireOnSend = it.marchaAlEnviar) })
        c.insertFamilies(carta.familias.map { FamilyEntity(it.id, it.nombre, it.orden) })
        c.insertProducts(
            carta.productos.map { ProductEntity(it.id, it.familiaId, it.nombre, it.iva.percent, it.puestoId, it.paseId, sortOrder = it.orden) },
        )
        val nombres = ResolverNombresFormato(db.gestion().formatNames())
        val filas = carta.productos.flatMap { p ->
            p.formatos.map {
                ProductFormatEntity(it.id, p.id, it.nombre, it.precio.value, it.coste?.value, sortOrder = it.orden, formatNameId = nombres.id(it.nombre))
            }
        }
        db.gestion().insertFormatNamesIgnore(nombres.nuevos)
        c.insertFormats(filas)
        c.insertAllergens(carta.productos.flatMap { p -> p.alergenos.map { ProductAllergenEntity(p.id, it.codigo) } })
        c.insertNotes(carta.notas.map { NotePresetEntity(it.id, it.familiaId, it.texto, it.orden) })
    }

    companion object {
        const val NOMBRE = "carta-sala.json"
    }
}
