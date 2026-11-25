package es.laterraza.tpv.data.inventario

import es.laterraza.tpv.application.inventario.FuenteGeneros
import java.io.File

/**
 * El fichero de géneros en la tablet: `Android/data/<paquete>/files/generos.json`, la carpeta propia de la
 * app, que se ve por USB y no pide permisos de almacenamiento.
 */
class FuenteGenerosFichero(private val fichero: File) : FuenteGeneros {
    override fun leer(): String? = if (fichero.isFile) fichero.readText(Charsets.UTF_8) else null

    companion object {
        const val NOMBRE = "generos.json"
    }
}
