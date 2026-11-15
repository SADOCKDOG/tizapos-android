package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.lan.VersionAppDto
import es.laterraza.tpv.data.lan.sha256DeArchivo
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface ServicioActualizacion {
    /** null si la caja es antigua y no tiene la ruta. Lanza [ErrorComandera] si no se ha podido leer. */
    suspend fun version(): VersionAppDto?

    suspend fun descargarApk(salida: OutputStream, alProgreso: (Long) -> Unit)
}

class DescargaIncorrecta : Exception("La descarga no es correcta")

class SinEspacio : Exception("No hay espacio en el móvil")

/**
 * Deja el APK en [destino] solo si coincide con lo que dice la caja; si no, no queda nada (spec §5.3). La E/S va en
 * [io] (en las pruebas, el dispositivo de pruebas).
 */
suspend fun descargarComprobado(
    servicio: ServicioActualizacion,
    esperada: VersionAppDto,
    destino: File,
    io: CoroutineDispatcher = Dispatchers.IO,
    alProgreso: (Float) -> Unit,
) {
    var bien = false
    try {
        withContext(io) {
            destino.absoluteFile.parentFile?.let { dir -> if (dir.usableSpace < esperada.tamano) throw SinEspacio() }
            destino.outputStream().use { salida ->
                servicio.descargarApk(salida) { hecho ->
                    alProgreso(if (esperada.tamano > 0) (hecho.toFloat() / esperada.tamano).coerceAtMost(1f) else 1f)
                }
            }
            if (destino.length() != esperada.tamano || sha256DeArchivo(destino) != esperada.sha256) throw DescargaIncorrecta()
        }
        bien = true
    } finally {
        // Error, corte o cancelación: nunca queda un archivo a medias.
        if (!bien) destino.delete()
    }
}
