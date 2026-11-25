package es.laterraza.tpv.data.inventario

import es.laterraza.tpv.application.inventario.FuenteGeneros
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * El fichero de géneros en la tablet: `Android/data/<paquete>/files/generos.json`, la carpeta propia de la
 * app, que se ve por USB y no pide permisos de almacenamiento.
 */
class FuenteGenerosFichero(private val fichero: File) : FuenteGeneros {
    override suspend fun leer(): String? = withContext(Dispatchers.IO) {
        if (fichero.isFile) fichero.readText(Charsets.UTF_8) else null
    }

    companion object {
        const val NOMBRE = "generos.json"
    }
}
