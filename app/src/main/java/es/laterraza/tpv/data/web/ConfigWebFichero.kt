package es.laterraza.tpv.data.web

import android.content.SharedPreferences
import android.util.Base64
import es.laterraza.tpv.application.web.AlmacenConfigWeb
import es.laterraza.tpv.application.web.ClaveNoLeida
import es.laterraza.tpv.application.web.ConfigWeb
import es.laterraza.tpv.data.gestion.Cifrador
import java.security.GeneralSecurityException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** La carta en la web de esta tablet, en unas preferencias privadas; la clave, cifrada con el Keystore. Una sola instancia. */
class ConfigWebFichero(
    private val prefs: SharedPreferences,
    private val cifrador: Cifrador,
    private val io: CoroutineDispatcher,
) : AlmacenConfigWeb {

    private val flujo by lazy {
        MutableStateFlow(ConfigWeb(prefs.getBoolean(ACTIVA, false), prefs.getString(DIRECCION, null), prefs.getBoolean(APAGADA_PENDIENTE, false)))
    }

    /** Lo escriben a la vez Gestión y el publicador. */
    private val turno = Mutex()

    /** La primera lectura es de disco: fuera del hilo de la pantalla. */
    override fun observar(): Flow<ConfigWeb> = flow { emitAll(flujo) }.flowOn(io)

    override suspend fun guardar(c: ConfigWeb, clave: String?) = escribir {
        val editor = prefs.edit().poner(c)
        if (c.direccion != flujo.value.direccion) editor.remove(ULTIMO_ENVIO)
        if (clave != null) {
            editor.putString(CLAVE, Base64.encodeToString(cifrador.cifrar(clave.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP))
        }
        editor.asentar()
        flujo.value = c
    }

    override suspend fun clave(): String? = withContext(io) {
        val guardada = prefs.getString(CLAVE, null) ?: return@withContext null
        try {
            String(cifrador.descifrar(Base64.decode(guardada, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            throw ClaveNoLeida(e)
        } catch (e: RuntimeException) {
            // El Keystore también falla así, y a veces solo un momento.
            throw ClaveNoLeida(e)
        }
    }

    override suspend fun borrar() = escribir {
        prefs.edit().clear().asentar()
        flujo.value = ConfigWeb()
    }

    override suspend fun siguienteNumero(minimo: Long): Long = escribir {
        maxOf(minimo, prefs.getLong(NUMERO, 0) + 1).also { prefs.edit().putLong(NUMERO, it).asentar() }
    }

    override suspend fun ultimoEnvio(): Long? = withContext(io) { prefs.getLong(ULTIMO_ENVIO, 0).takeIf { it > 0 } }

    override suspend fun guardarUltimoEnvio(ts: Long) = escribir { prefs.edit().putLong(ULTIMO_ENVIO, ts).asentar() }

    override suspend fun apagadaEntregada(enviada: ConfigWeb) = escribir {
        if (flujo.value == enviada) {
            val c = enviada.copy(apagadaPendiente = false)
            prefs.edit().poner(c).asentar()
            flujo.value = c
        }
    }

    private suspend fun <T> escribir(bloque: () -> T): T = turno.withLock { withContext(io) { bloque() } }

    private fun SharedPreferences.Editor.poner(c: ConfigWeb) =
        putBoolean(ACTIVA, c.activa).putString(DIRECCION, c.direccion).putBoolean(APAGADA_PENDIENTE, c.apagadaPendiente)

    private fun SharedPreferences.Editor.asentar() = check(commit()) { "No se pudo guardar la carta en la web" }

    companion object {
        const val PREFERENCIAS = "web"
        private const val ACTIVA = "activa"
        private const val DIRECCION = "direccion"
        private const val APAGADA_PENDIENTE = "apagada_pendiente"
        private const val CLAVE = "clave"
        private const val NUMERO = "numero"
        private const val ULTIMO_ENVIO = "ultimo_envio"
    }
}
