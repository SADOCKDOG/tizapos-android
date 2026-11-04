package es.laterraza.tpv.data.lan

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log

const val SERVICIO_NSD = "_laterraza._tcp."
const val ATRIBUTO_HUELLA = "huella"

private const val NOMBRE = "LaTerraza"
private const val ETIQUETA = "NsdCaja"
private const val REINTENTO_MS = 30_000L

/**
 * Anuncia la caja en la red local (spec de la entrega 4, §4.1). El anuncio no es de fiar para quien
 * lo ve: solo dice dónde probar. Un fallo no afecta a las ventas ni a las comanderas ya conectadas.
 * El servidor solo se para con el proceso, y el sistema retira el anuncio con él.
 */
class AnuncioNsd(contexto: Context) {

    private val app = contexto.applicationContext
    private val hilo = Handler(Looper.getMainLooper())

    /** Nunca lanza: un fallo se registra y se reintenta. */
    fun anunciar(huella: String) {
        try {
            val info = NsdServiceInfo().apply {
                serviceName = NOMBRE
                serviceType = SERVICIO_NSD
                port = PUERTO_LAN
                setAttribute(ATRIBUTO_HUELLA, huella.filter(Char::isLetterOrDigit).take(16))
            }
            val nsd = app.getSystemService(Context.NSD_SERVICE) as NsdManager
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, oyente(huella))
        } catch (e: Exception) {
            reintentar(huella, e.javaClass.simpleName)
        }
    }

    private fun reintentar(huella: String, motivo: String) {
        Log.w(ETIQUETA, "No se ha podido anunciar la caja ($motivo): se reintenta")
        hilo.postDelayed({ anunciar(huella) }, REINTENTO_MS)
    }

    private fun oyente(huella: String) = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) {
            Log.d(ETIQUETA, "Anuncio registrado")
        }

        override fun onRegistrationFailed(info: NsdServiceInfo, codigo: Int) = reintentar(huella, "código $codigo")

        override fun onServiceUnregistered(info: NsdServiceInfo) = Unit

        override fun onUnregistrationFailed(info: NsdServiceInfo, codigo: Int) = Unit
    }
}
