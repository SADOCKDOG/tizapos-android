package es.laterraza.tpv.data.tarjeta

import android.content.SharedPreferences
import android.util.Base64
import es.laterraza.tpv.application.tarjeta.AlmacenConfigDatafono
import es.laterraza.tpv.application.tarjeta.ConfigDatafono
import es.laterraza.tpv.application.tarjeta.FormaTarjeta
import es.laterraza.tpv.data.gestion.Cifrador
import java.security.GeneralSecurityException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/** El datáfono de esta tablet, en unas preferencias privadas; la clave, cifrada con el Keystore. Una sola instancia. */
class ConfigDatafonoFichero(
    private val prefs: SharedPreferences,
    private val cifrador: Cifrador,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AlmacenConfigDatafono {

    private val flujo by lazy { MutableStateFlow(leer()) }

    private fun leer(): ConfigDatafono {
        val forma = FormaTarjeta.entries.firstOrNull { it.name == prefs.getString(FORMA, null) } ?: return ConfigDatafono()
        return ConfigDatafono(forma, prefs.getString(DIRECCION, null), prefs.getString(HUELLA, null), prefs.getString(MODELO, null))
    }

    /** La primera lectura es de disco: fuera del hilo de la pantalla. */
    override fun observar(): Flow<ConfigDatafono> = flow { emitAll(flujo) }.flowOn(io)

    override suspend fun guardar(c: ConfigDatafono, clave: String?): Unit = withContext(io) {
        val editor = prefs.edit()
            .putString(FORMA, c.forma.name).putString(DIRECCION, c.direccion).putString(HUELLA, c.huella).putString(MODELO, c.modelo)
        if (clave != null) {
            editor.putString(CLAVE, Base64.encodeToString(cifrador.cifrar(clave.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP))
        }
        check(editor.commit()) { "No se pudo guardar el datáfono" }
        flujo.value = c
    }

    /** null si no hay o si ya no se puede descifrar: hay que volver a escribirla. */
    override suspend fun clave(): String? = withContext(io) {
        val guardada = prefs.getString(CLAVE, null) ?: return@withContext null
        try {
            String(cifrador.descifrar(Base64.decode(guardada, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: RuntimeException) {
            null
        }
    }

    override suspend fun borrar(): Unit = withContext(io) {
        check(prefs.edit().clear().commit()) { "No se pudo olvidar el datáfono" }
        flujo.value = ConfigDatafono()
    }

    companion object {
        const val PREFERENCIAS = "datafono"
        private const val FORMA = "forma"
        private const val DIRECCION = "direccion"
        private const val HUELLA = "huella"
        private const val MODELO = "modelo"
        private const val CLAVE = "clave"
    }
}
