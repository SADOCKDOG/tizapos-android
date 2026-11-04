package es.laterraza.tpv.data.lan.cliente

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import es.laterraza.tpv.application.lan.BuscadorCaja
import es.laterraza.tpv.application.lan.CandidatoCaja
import es.laterraza.tpv.data.lan.ATRIBUTO_HUELLA
import es.laterraza.tpv.data.lan.SERVICIO_NSD
import java.net.Inet4Address
import kotlin.coroutines.resume
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Si la resolución de un servicio se queda colgada, no retiene a los demás. */
private const val RESOLVER_MS = 5_000L

/** Lo que dicen los anuncios de la red. Un fallo termina el flujo sin error: se volverá a buscar. */
class BuscadorNsd(contexto: Context) : BuscadorCaja {

    private val app = contexto.applicationContext

    override fun buscar(): Flow<CandidatoCaja> = callbackFlow {
        val nsd = app.getSystemService(Context.NSD_SERVICE) as NsdManager
        val vistos = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val oyente = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(tipo: String, codigo: Int) {
                Log.w(ETIQUETA_NSD, "No se ha podido buscar la caja (código $codigo)")
                close()
            }

            override fun onServiceFound(info: NsdServiceInfo) {
                Log.d(ETIQUETA_NSD, "Candidato visto")
                vistos.trySend(info)
            }

            override fun onDiscoveryStarted(tipo: String) {
                Log.d(ETIQUETA_NSD, "Búsqueda empezada")
            }

            override fun onStopDiscoveryFailed(tipo: String, codigo: Int) = Unit
            override fun onDiscoveryStopped(tipo: String) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit
        }
        // NsdManager no admite dos resoluciones a la vez: de una en una.
        launch {
            for (info in vistos) resolver(nsd, info)?.let { send(it) }
        }
        nsd.discoverServices(SERVICIO_NSD, NsdManager.PROTOCOL_DNS_SD, oyente)
        awaitClose {
            vistos.close()
            // Si la búsqueda no llegó a empezar, el oyente no está registrado y esto lanza.
            runCatching { nsd.stopServiceDiscovery(oyente) }
        }
    }.catch { e -> Log.w(ETIQUETA_NSD, "Búsqueda terminada: ${e.javaClass.simpleName}") }

    @Suppress("DEPRECATION") // resolveService sigue funcionando hasta la API 36 y es la única de la 26 a la 33.
    private suspend fun resolver(nsd: NsdManager, info: NsdServiceInfo): CandidatoCaja? = withTimeoutOrNull(RESOLVER_MS) {
        suspendCancellableCoroutine { continuacion ->
            nsd.resolveService(
                info,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, codigo: Int) = continuacion.resume(null)
                    override fun onServiceResolved(info: NsdServiceInfo) = continuacion.resume(candidatoDe(info))
                },
            )
        }
    }

    /** Sin IPv4 o sin huella no hay nada que probar: la URL del cliente y la dirección guardada son IPv4. */
    private fun candidatoDe(info: NsdServiceInfo): CandidatoCaja? {
        val huella = info.attributes[ATRIBUTO_HUELLA]?.toString(Charsets.UTF_8) ?: return null
        val host = ipv4De(info)?.hostAddress ?: return null
        return CandidatoCaja(host, info.port, huella)
    }

    @Suppress("DEPRECATION") // `host` es lo único que hay antes de la API 34, y puede traer una IPv6 después.
    private fun ipv4De(info: NsdServiceInfo): Inet4Address? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses.filterIsInstance<Inet4Address>().firstOrNull()
        } else {
            info.host as? Inet4Address
        }
}
