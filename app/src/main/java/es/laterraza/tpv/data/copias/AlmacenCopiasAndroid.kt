package es.laterraza.tpv.data.copias

import android.content.SharedPreferences
import android.util.Base64
import es.laterraza.tpv.application.copias.AlmacenCopias
import es.laterraza.tpv.application.copias.ResultadoImportar
import es.laterraza.tpv.application.copias.UltimaCopia
import es.laterraza.tpv.data.gestion.Cifrador
import java.security.GeneralSecurityException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * La contraseña de las copias y la «Última copia», fuera de la base: en las preferencias [PREFERENCIAS].
 * La contraseña va cifrada con el Keystore y en Base64, como el PIN ([es.laterraza.tpv.data.gestion.AlmacenPinAndroid]);
 * la última copia va en claro porque no es secreta. Siempre `commit()`, para que sobreviva a un cierre brusco.
 */
class AlmacenCopiasAndroid(
    private val prefs: SharedPreferences,
    private val cifrador: Cifrador,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AlmacenCopias {

    /** Solo cuenta una contraseña que se puede descifrar: la que ya no sirve es como si no hubiera. */
    override suspend fun hayContrasena(): Boolean = contrasena() != null

    /**
     * La contraseña en claro, o null si no hay. Si lo guardado no se puede descifrar (clave del Keystore perdida,
     * datos corruptos) también es null: el encargado ve «Fija la contraseña…» y la vuelve a poner.
     */
    override suspend fun contrasena(): String? = withContext(io) {
        val guardada = prefs.getString(CONTRASENA, null) ?: return@withContext null
        try {
            String(cifrador.descifrar(Base64.decode(guardada, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: RuntimeException) {
            null
        }
    }

    /** Se guarda tal cual, en UTF-8: sin recortar espacios ni cambiar tildes. */
    override suspend fun guardarContrasena(contrasena: String): Unit = withContext(io) {
        val cifrada = cifrador.cifrar(contrasena.toByteArray(Charsets.UTF_8))
        val ok = prefs.edit().putString(CONTRASENA, Base64.encodeToString(cifrada, Base64.NO_WRAP)).commit()
        check(ok) { "No se pudo guardar la contraseña de las copias" }
    }

    override suspend fun ultima(): UltimaCopia? {
        if (!prefs.contains(ULTIMA_TS)) return null
        val fichero = prefs.getString(ULTIMA_FICHERO, null) ?: return null
        return UltimaCopia(prefs.getLong(ULTIMA_TS, 0L), fichero)
    }

    override suspend fun apuntarUltima(copia: UltimaCopia): Unit = withContext(io) {
        val ok = prefs.edit().putLong(ULTIMA_TS, copia.ts).putString(ULTIMA_FICHERO, copia.fichero).commit()
        check(ok) { "No se pudo apuntar la última copia" }
    }

    override suspend fun borrarUltima(): Unit = withContext(io) {
        val ok = prefs.edit().remove(ULTIMA_TS).remove(ULTIMA_FICHERO).commit()
        check(ok) { "No se pudo vaciar la última copia" }
    }

    override suspend fun tomarResultadoImportar(): ResultadoImportar? = withContext(io) {
        val guardado = prefs.getString(RESULTADO_IMPORTAR, null) ?: return@withContext null
        val ok = prefs.edit().remove(RESULTADO_IMPORTAR).commit()
        check(ok) { "No se pudo olvidar el resultado de la importación" }
        ResultadoImportar.entries.firstOrNull { it.name == guardado }
    }

    companion object {
        const val PREFERENCIAS = "copias"

        /**
         * Lo que pasó con el último cambio de base al arrancar (`APLICADO` o `FALLIDO`, el nombre de
         * [ResultadoCambio]); lo apunta el arranque para que la pantalla lo diga una vez y lo borre.
         */
        const val RESULTADO_IMPORTAR = "resultado_importar"
        private const val CONTRASENA = "contrasena"
        private const val ULTIMA_TS = "ultima_ts"
        private const val ULTIMA_FICHERO = "ultima_fichero"
    }
}
