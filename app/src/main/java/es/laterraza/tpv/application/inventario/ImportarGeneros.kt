package es.laterraza.tpv.application.inventario

import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.FicheroGenerosNoValido
import es.laterraza.tpv.domain.inventario.GeneroFichero
import es.laterraza.tpv.domain.inventario.Milesimas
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

/** Lee el fichero y lo compara con el stock de la tablet. Exige al encargado y no escribe nada. */
class PrevisualizarGeneros @Inject constructor(
    private val fuente: FuenteGeneros,
    private val stock: StockRepository,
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
        return ResultadoVistaPrevia.Lista(vistaPreviaGeneros(generos, stock.todos()))
    }
}

/** Lo que ha dado la importación: los dados de alta y los que no, con su motivo (nombre → motivo). */
data class ResumenImportacion(val importados: Int, val fallidos: List<Pair<String, String>>)

/**
 * Da de alta [nuevos] como géneros a cero (coste 0, existencias 0, sin mínimo), cada uno con el alta de siempre
 * ([AltaProductoStock]: su movimiento `INICIAL` y su `STOCK_ALTA` en el Registro, en su propia transacción).
 * Exige al encargado antes del primer alta. Si un alta no pasa la validación (por ejemplo, un nombre que ya
 * existe porque se creó tras la vista previa), lo apunta en `fallidos` y sigue con los demás.
 */
class ImportarGeneros @Inject constructor(
    private val alta: AltaProductoStock,
    private val sesion: SesionEncargado,
) {
    suspend operator fun invoke(nuevos: List<GeneroFichero>): ResumenImportacion {
        exigirEncargado(sesion, QUE_STOCK)
        var importados = 0
        val fallidos = mutableListOf<Pair<String, String>>()
        for (g in nuevos) {
            try {
                alta(g.nombre, g.unidad, Cents(0), Milesimas(0), null, familiaId = null, exigirFamilia = false)
                importados++
            } catch (e: ErrorCuenta.DatosNoValidos) {
                fallidos += g.nombre to e.errores.joinToString("; ") { it.texto }
            }
        }
        return ResumenImportacion(importados, fallidos)
    }
}
