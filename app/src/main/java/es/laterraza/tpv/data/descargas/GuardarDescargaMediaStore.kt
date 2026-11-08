package es.laterraza.tpv.data.descargas

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import es.laterraza.tpv.application.personal.GuardarDescarga
import es.laterraza.tpv.application.personal.NECESITA_ANDROID_10
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Guarda el CSV en Descargas con `MediaStore.Downloads` (API 29+). Devuelve el nombre
 * final: Android puede añadir « (1)» si ya había uno. En API 26–28 lanza un error claro.
 */
@Singleton
class GuardarDescargaMediaStore @Inject constructor(
    contexto: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : GuardarDescarga {
    private val app = contexto.applicationContext

    override suspend fun guardar(nombre: String, mime: String, contenido: ByteArray): String = withContext(io) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw ErrorCuenta.TransicionInvalida(NECESITA_ANDROID_10)
        }
        val valores = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, nombre)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = app.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, valores)
            ?: throw ErrorCuenta.TransicionInvalida("No se pudo guardar el CSV")
        try {
            resolver.openOutputStream(uri, "wt")?.use { salida ->
                salida.write(contenido)
                salida.flush()
            } ?: throw ErrorCuenta.TransicionInvalida("No se pudo guardar el CSV")
            valores.clear()
            valores.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, valores, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        // El nombre final es el que quedó tras el « (1)» de Android, si lo hubo.
        resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) ?: nombre else nombre
        } ?: nombre
    }
}
