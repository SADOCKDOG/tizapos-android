package es.laterraza.tpv.data.tarjeta

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.tarjeta.AptitudMovil
import es.laterraza.tpv.application.tarjeta.ChargeRequest
import es.laterraza.tpv.application.tarjeta.ChargeResult
import es.laterraza.tpv.application.tarjeta.ConexionDatafono
import es.laterraza.tpv.application.tarjeta.DatosConexion
import es.laterraza.tpv.application.tarjeta.MirarAptitudMovil
import es.laterraza.tpv.application.tarjeta.PruebaConexion
import es.laterraza.tpv.domain.money.Cents
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Las preguntas del asistente, con el mismo conector que cobra. Siempre con la aplicación `dummy`: sin dinero. */
class ConexionComercia @Inject constructor(private val simulador: SimuladorComercia, private val ids: IdGenerator) : ConexionDatafono {

    override fun base(direccion: String) = "https://$direccion:$PUERTO_COMERCIA"

    override suspend fun huella(direccion: String): String? = leerHuella(direccion, PUERTO_COMERCIA)

    override suspend fun version(d: DatosConexion): PruebaConexion = con(d) { version() }

    override suspend fun modelo(d: DatosConexion): String? = con(d) { modelo() }

    override suspend fun cobroDePrueba(d: DatosConexion): ChargeResult =
        con(d) { charge(ChargeRequest(ids.nuevo(), Cents(100), "Prueba")) { } }

    override suspend fun cancelarPrueba(d: DatosConexion) {
        con(d) { cancel(null) }
    }

    override suspend fun simulado(): DatosConexion = withContext(Dispatchers.IO) {
        val puerto = simulador.arrancar()
        DatosConexion("https://127.0.0.1:$puerto", simulador.huella, simulador.clave)
    }

    private suspend fun <T> con(d: DatosConexion, bloque: suspend ComerciaRestAdapter.() -> T): T =
        clienteComercia(d.huella).use { ComerciaRestAdapter(it, d.base, d.clave, APP_DUMMY).bloque() }
}

/** Mira este aparato: Comercia pide NFC, Android 9 y 64 bits, y la huella de la firma de la app para darla de alta. */
class AptitudMovilAndroid @Inject constructor(@ApplicationContext private val contexto: Context) : MirarAptitudMovil {
    @SuppressLint("PackageManagerGetSignatures")
    override suspend fun invoke(): AptitudMovil = withContext(Dispatchers.IO) {
        val pm = contexto.packageManager
        val firmantes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(contexto.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(contexto.packageName, PackageManager.GET_SIGNATURES).signatures
        }
        val huella = firmantes?.firstOrNull()?.let { f ->
            MessageDigest.getInstance("SHA-256").digest(f.toByteArray()).joinToString(":") { "%02X".format(it) }
        }
        AptitudMovil(
            nfc = pm.hasSystemFeature(PackageManager.FEATURE_NFC),
            android = Build.VERSION.RELEASE,
            androidVale = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
            bits64 = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty(),
            huellaFirma = huella ?: "No se ha podido leer",
        )
    }
}
