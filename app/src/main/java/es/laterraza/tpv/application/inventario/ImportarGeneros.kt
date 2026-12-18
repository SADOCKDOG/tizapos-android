package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.FicheroGenerosNoValido
import es.laterraza.tpv.domain.inventario.GeneroFichero
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.activoConNombre
import es.laterraza.tpv.domain.inventario.claveGenero
import es.laterraza.tpv.domain.inventario.VistaPreviaGeneros
import es.laterraza.tpv.domain.inventario.vistaPreviaGeneros
import es.laterraza.tpv.domain.money.Cents
import javax.inject.Inject

/** De dónde sale el texto del fichero de géneros; `null` si no hay fichero. */
interface FuenteGeneros {
    suspend fun leer(): String?
}

/**
 * Convierte el texto del fichero en géneros, o lanza [FicheroGenerosNoValido]. Lo enlaza `di/GenerosModule`
 * con `data/inventario/leerFicheroGeneros`: `application/` no importa nada de `data/`.
 */
fun interface LectorGeneros {
    operator fun invoke(texto: String): List<GeneroFichero>
}

/** Lo que enseña la vista previa de la importación. */
sealed interface ResultadoVistaPrevia {
    /** No hay `generos.json` en la tablet. */
    data object SinFichero : ResultadoVistaPrevia

    /** El fichero no se puede importar; lleva todos los motivos. */
    data class NoValido(val errores: List<String>) : ResultadoVistaPrevia

    data class Lista(val vista: VistaPreviaGeneros) : ResultadoVistaPrevia
}

/** Lee el fichero y lo compara con el stock y los maestros de la tablet. Exige al encargado y no escribe nada. */
class PrevisualizarGeneros @Inject constructor(
    private val fuente: FuenteGeneros,
    private val stock: StockRepository,
    private val maestros: MaestrosStockRepository,
    private val sesion: SesionEncargado,
    private val lector: LectorGeneros,
) {
    suspend operator fun invoke(): ResultadoVistaPrevia {
        exigirEncargado(sesion, QUE_STOCK)
        val texto = fuente.leer() ?: return ResultadoVistaPrevia.SinFichero
        val generos = try {
            lector(texto)
        } catch (e: FicheroGenerosNoValido) {
            return ResultadoVistaPrevia.NoValido(e.errores)
        }
        return ResultadoVistaPrevia.Lista(
            vistaPreviaGeneros(
                generos, stock.todos(), maestros.todos(TipoMaestroStock.FAMILIA), maestros.todos(TipoMaestroStock.UBICACION),
            ),
        )
    }
}

/**
 * Lo que ha dado la importación: los dados de alta, los reclasificados y los que no pudieron ni una cosa ni otra, con
 * su motivo (nombre → motivo).
 */
data class ResumenImportacion(
    val importados: Int,
    val fallidos: List<Pair<String, String>>,
    val reclasificados: Int = 0,
)

/**
 * Da de alta [nuevos] como géneros a cero (coste 0, existencias 0, sin mínimo), cada uno con el alta de siempre
 * ([AltaProductoStock]: su movimiento `INICIAL` y su `STOCK_ALTA` en el Registro, en su propia transacción), con la
 * familia, el tipo y la ubicación del fichero si los trae (se buscan por nombre entre los maestros activos de ahora).
 * Y reclasifica [aReclasificar]: el producto de la tablet con ese nombre y esa unidad pasa a la familia y al tipo del
 * fichero, y a su ubicación solo si no tenía ninguna; nombre, coste, mínimo, existencias y proveedor no se tocan. La
 * reclasificación es [CambiarProductoStock] (su transacción y su apunte en el Registro por producto) y lo que ya está
 * como dice el fichero no escribe nada. Todo se comprueba contra los datos de ahora: lo que ya no encaja (un nombre
 * que se creó tras la vista previa, un producto dado de baja o con otra unidad, una familia que ya no existe) se
 * apunta en `fallidos` y se sigue con los demás. Exige al encargado antes del primero. Si el fichero nombra una familia
 * o ubicación que ya no existe o está de baja, no escribe nada y lo dice con `TransicionInvalida`.
 */
class ImportarGeneros @Inject constructor(
    private val alta: AltaProductoStock,
    private val cambiar: CambiarProductoStock,
    private val stock: StockRepository,
    private val maestros: MaestrosStockRepository,
    private val sesion: SesionEncargado,
) {
    suspend operator fun invoke(
        nuevos: List<GeneroFichero>,
        aReclasificar: List<GeneroFichero> = emptyList(),
    ): ResumenImportacion {
        exigirEncargado(sesion, QUE_STOCK)
        exigirMaestrosConocidos(nuevos + aReclasificar)
        var importados = 0
        var reclasificados = 0
        val fallidos = mutableListOf<Pair<String, String>>()
        for (g in nuevos) {
            try {
                val c = resolver(g)
                alta(
                    g.nombre, g.unidad, Cents(0), Milesimas(0), null, familiaId = c.familiaId,
                    tipo = g.tipo ?: TipoArticulo.MATERIA_PRIMA, ubicacionId = c.ubicacionId, exigirFamilia = false,
                )
                importados++
            } catch (e: ErrorCuenta.DatosNoValidos) {
                fallidos += g.nombre to e.errores.joinToString("; ") { it.texto }
            }
        }
        for (g in aReclasificar) {
            try {
                if (reclasificar(g)) reclasificados++
            } catch (e: ErrorCuenta.DatosNoValidos) {
                fallidos += g.nombre to e.errores.joinToString("; ") { it.texto }
            }
        }
        return ResumenImportacion(importados, fallidos, reclasificados)
    }

    /**
     * Antes de escribir nada: si alguna familia o ubicación del fichero no existe o está de baja, no se importa
     * nada y se dice cuáles (el mismo cálculo que la vista previa).
     */
    private suspend fun exigirMaestrosConocidos(generos: List<GeneroFichero>) {
        val vista = vistaPreviaGeneros(
            generos, emptyList(), maestros.todos(TipoMaestroStock.FAMILIA), maestros.todos(TipoMaestroStock.UBICACION),
        )
        if (!vista.hayDesconocidas) return
        fun frase(n: List<String>, uno: String, varios: String) =
            n.takeIf { it.isNotEmpty() }?.let { (if (it.size == 1) uno else varios) + " " + it.joinToString(", ") }
        val que = listOfNotNull(
            frase(vista.familiasDesconocidas, "Familia que no existe o está de baja:", "Familias que no existen o están de baja:"),
            frase(vista.ubicacionesDesconocidas, "Ubicación que no existe o está de baja:", "Ubicaciones que no existen o están de baja:"),
        )
        throw ErrorCuenta.TransicionInvalida("No se ha importado nada. ${que.joinToString(". ")}")
    }

    private class Clasificacion(val familiaId: String?, val ubicacionId: String?)

    /** La familia y la ubicación del género entre los maestros activos de ahora; si no existen, `DatosNoValidos`. */
    private suspend fun resolver(g: GeneroFichero): Clasificacion {
        val errores = mutableListOf<ErrorCampo>()
        val familia = g.familia?.let { n ->
            maestros.todos(TipoMaestroStock.FAMILIA).activoConNombre(n)
                ?: run {
                    errores += ErrorCampo("familia", "la familia «$n» no existe o está de baja")
                    null
                }
        }
        val ubicacion = g.ubicacion?.let { n ->
            maestros.todos(TipoMaestroStock.UBICACION).activoConNombre(n)
                ?: run {
                    errores += ErrorCampo("ubicacion", "la ubicación «$n» no existe o está de baja")
                    null
                }
        }
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        return Clasificacion(familia?.id, ubicacion?.id)
    }

    /** `true` si cambió algo; `false` si el producto ya estaba como dice el fichero. */
    private suspend fun reclasificar(g: GeneroFichero): Boolean {
        val p = stock.todos().filter { claveGenero(it.nombre) == claveGenero(g.nombre) }.let { l -> l.firstOrNull { it.activo } ?: l.firstOrNull() }
            ?: throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("nombre", "ya no está en la tablet")))
        if (!p.activo) throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("nombre", "está dado de baja: no se reclasifica")))
        if (p.unidad != g.unidad) throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("unidad", "ahora está en ${p.unidad.texto}, no en ${g.unidad.texto}: no se toca")))
        val c = resolver(g)
        val familiaId = c.familiaId ?: p.familiaId
        val tipo = g.tipo ?: p.tipo
        val ubicacionId = p.ubicacionId ?: c.ubicacionId
        if (familiaId == p.familiaId && tipo == p.tipo && ubicacionId == p.ubicacionId) return false
        cambiar(p.id, p.nombre, p.coste, p.minimo, familiaId, tipo, p.proveedorId, ubicacionId)
        return true
    }
}
