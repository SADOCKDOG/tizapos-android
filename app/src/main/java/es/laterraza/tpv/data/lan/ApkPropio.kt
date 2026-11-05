package es.laterraza.tpv.data.lan

import android.content.Context
import es.laterraza.tpv.BuildConfig
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** El APK que se reparte: el instalado en esta tablet (spec de la entrega 5, §4.1). */
interface FuenteApk {
    val versionCode: Int
    val versionName: String
    fun archivo(): File
    suspend fun sha256(): String
}

class FuenteApkAndroid(private val context: Context) : FuenteApk {
    override val versionCode = BuildConfig.VERSION_CODE
    override val versionName: String = BuildConfig.VERSION_NAME
    override fun archivo() = File(context.applicationInfo.sourceDir)

    private val cerrojo = Mutex()
    private var calculado: String? = null

    /** Una vez por proceso y fuera del hilo principal: el APK no cambia sin reiniciar la app. */
    override suspend fun sha256(): String = cerrojo.withLock {
        calculado ?: withContext(Dispatchers.IO) { sha256DeArchivo(archivo()) }.also { calculado = it }
    }
}

fun sha256DeArchivo(f: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { entrada ->
        val trozo = ByteArray(64 * 1024)
        while (true) {
            val n = entrada.read(trozo)
            if (n < 0) break
            md.update(trozo, 0, n)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}
