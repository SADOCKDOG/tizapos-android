package es.laterraza.tpv.data.copias

import android.content.ContentResolver
import android.content.ContentResolver.SCHEME_FILE
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import es.laterraza.tpv.application.copias.DestinoCopia
import es.laterraza.tpv.application.copias.FicheroCopia
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.SyncFailedException
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * El fichero que eligió el encargado en «Guardar como», a través del [ContentResolver]: la app no envía nada por
 * red, escribe donde el proveedor de documentos diga. Las URI `file:` solo las usan las pruebas.
 */
class DestinoCopiaAndroid(
    private val resolver: ContentResolver,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : DestinoCopia {

    /**
     * Copia el temporal al destino, truncando lo que hubiera («wt»). Algún proveedor (p. ej. Drive) puede no admitir
     * «wt»: entonces se reintenta con «w», que es seguro porque el «Guardar como» acaba de crear el documento vacío.
     * Un fallo al escribir o al cerrar lanza.
     */
    override suspend fun escribir(destino: String, copia: FicheroCopia): Unit = withContext(io) {
        val uri = Uri.parse(destino)
        val salida = abrirSalida(uri) ?: throw IOException("No se pudo abrir el destino de la copia")
        salida.use { out ->
            copia.abrir().use { it.copyTo(out) }
            out.flush()
            // Si es un fichero de verdad, que llegue al disco antes de releerlo; un tubo (proveedor en la nube) no
            // admite sync y no pasa nada: el proveedor confirma al cerrar.
            if (out is FileOutputStream) {
                try {
                    out.fd.sync()
                } catch (e: SyncFailedException) {
                    // Sin sync: vale lo que confirme el cierre.
                }
            }
        }
    }

    private fun abrirSalida(uri: Uri): OutputStream? =
        try {
            resolver.openOutputStream(uri, "wt")
        } catch (e: IOException) {
            resolver.openOutputStream(uri, "w")
        } catch (e: RuntimeException) {
            resolver.openOutputStream(uri, "w")
        }

    override suspend fun sha256(destino: String): String = withContext(io) {
        val entrada = resolver.openInputStream(Uri.parse(destino))
            ?: throw IOException("No se pudo releer el destino de la copia")
        entrada.use { sha256Hex(it) }
    }

    /** El nombre que ve el encargado en la carpeta; null si el proveedor no lo da. */
    override suspend fun nombre(destino: String): String? = withContext(io) {
        val uri = Uri.parse(destino)
        if (uri.scheme == SCHEME_FILE) return@withContext uri.lastPathSegment
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0 && c.moveToFirst() && !c.isNull(i)) c.getString(i) else null
            }
        } catch (e: RuntimeException) {
            // El nombre no es imprescindible: sin él se apunta el propuesto.
            null
        }
    }

    /** Borra el documento; si el proveedor no lo permite, lanza (quien llama lo trata como mejor esfuerzo). */
    override suspend fun borrar(destino: String): Unit = withContext(io) {
        val uri = Uri.parse(destino)
        if (uri.scheme == SCHEME_FILE) {
            val fichero = File(requireNotNull(uri.path) { "URI de fichero sin ruta" })
            if (!fichero.delete() && fichero.exists()) throw IOException("No se pudo borrar el destino de la copia")
        } else if (!DocumentsContract.deleteDocument(resolver, uri)) {
            throw IOException("No se pudo borrar el destino de la copia")
        }
    }
}

/** SHA-256 de todo lo que queda en [entrada], en hexadecimal en minúsculas. No cierra [entrada]. */
internal fun sha256Hex(entrada: InputStream): String {
    val md = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val n = entrada.read(buffer)
        if (n < 0) break
        md.update(buffer, 0, n)
    }
    return md.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
