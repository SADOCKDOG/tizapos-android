package es.laterraza.tpv.application.web

import es.laterraza.tpv.application.tarjeta.ModoPruebasTarjeta
import es.laterraza.tpv.application.tarjeta.direccionLocal
import java.net.IDN
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

/**
 * La carta en la web de esta tablet. Sin la clave: ella va aparte y no se enseña. [apagadaPendiente]: se ha dejado de
 * enviar, pero la web todavía no lo sabe; hasta entonces se conservan la dirección y la clave para decírselo.
 */
data class ConfigWeb(val activa: Boolean = false, val direccion: String? = null, val apagadaPendiente: Boolean = false)

/** Fuera de la base, como la del datáfono: ni viaja en las copias ni cambia al importar una. */
interface AlmacenConfigWeb {
    fun observar(): Flow<ConfigWeb>

    /** [clave] null conserva la que hubiera. Con otra dirección se olvida la hora del último envío: era a otra web. */
    suspend fun guardar(c: ConfigWeb, clave: String?)

    /** null si no hay. Lanza [ClaveNoLeida] si la hay y ahora no se puede leer. */
    suspend fun clave(): String?

    /** Olvida todo, también la clave. */
    suspend fun borrar()

    /** El número del próximo envío, ya guardado: [minimo] o, si no es mayor que el último que dio, ese más uno. */
    suspend fun siguienteNumero(minimo: Long): Long

    /** Cuándo aceptó la web la última carta; null si ninguna. */
    suspend fun ultimoEnvio(): Long?

    suspend fun guardarUltimoEnvio(ts: Long)

    /** La web ya tiene la carta apagada. Si la configuración ya no es [enviada], no cambia nada. */
    suspend fun apagadaEntregada(enviada: ConfigWeb)
}

/** La clave está guardada, pero el almacén de claves del aparato no la ha dado: puede ser cosa de un momento. */
class ClaveNoLeida(causa: Throwable) : Exception("No se ha podido leer la clave de la carta en la web", causa)

/** Si este aparato deja hablar con un servidor en `http`, sin cifrar. */
fun interface HttpPermitido {
    operator fun invoke(host: String): Boolean
}

private const val ALFABETO = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
private const val AL_AZAR = 26

/** El del teclado y los que pone solo un teclado de tablet. */
private const val GUIONES = "-‐‑–—"

/** La de `web/pruebas/vector.json`, que está publicada: la web tampoco la acepta. */
private const val CLAVE_PUBLICA = "CLAVEDEPRUEBANXVALE23456787J"

/** Cuántos caracteres tiene la clave, con los 2 de comprobación. */
const val LARGO_CLAVE = AL_AZAR + 2

/** Lo escrito, sin espacios ni guiones y en mayúsculas. */
fun sinSeparar(texto: String): String = texto.filterNot { it.isWhitespace() || it in GUIONES }.uppercase(Locale.ROOT)

/** La clave como la usa la firma, sin los espacios, guiones ni minúsculas de quien la teclea; null si está mal. */
fun claveLimpia(texto: String): String? {
    val clave = sinSeparar(texto)
    if (clave.length != LARGO_CLAVE || clave.any { it !in ALFABETO } || clave == CLAVE_PUBLICA) return null
    return clave.takeIf { it.substring(AL_AZAR) == comprobacion(it.substring(0, AL_AZAR)) }
}

/** Qué le pasa a la clave, sin repetirla; null si está bien. */
fun motivoClaveMala(texto: String): String? {
    val clave = sinSeparar(texto)
    return when {
        claveLimpia(clave) != null -> null
        clave.isEmpty() -> ActivarCartaWeb.FALTA_LA_CLAVE
        clave.any { it !in ALFABETO } -> "La clave solo lleva letras y números, y no tiene Ñ, O, I, 0 ni 1. Compárala con el papel"
        clave.length != LARGO_CLAVE -> "La clave son $LARGO_CLAVE letras y números, y has escrito ${clave.length}"
        clave == CLAVE_PUBLICA -> "Esa es la clave de ejemplo: no vale para una web de verdad"
        else -> "Hay alguna letra cambiada. Compárala con el papel, grupo a grupo"
    }
}

/** Los 10 primeros bits del SHA-256 de lo que va al azar, en dos letras de 5 bits. */
private fun comprobacion(alAzar: String): String {
    val resumen = MessageDigest.getInstance("SHA-256").digest(alAzar.toByteArray(Charsets.US_ASCII))
    val bits = ((resumen[0].toInt() and 0xFF) shl 2) or ((resumen[1].toInt() and 0xFF) ushr 6)
    return "${ALFABETO[bits ushr 5]}${ALFABETO[bits and 31]}"
}

/** Los 2 últimos caracteres, como en `web/herramientas/clave.py`: detectan un error al teclear. */
fun claveBien(texto: String): Boolean = claveLimpia(texto) != null

/**
 * A qué dirección se puede enviar. En un bar de verdad, `https` y con dominio. En el bar de ejemplo y en la app de
 * pruebas, solo a la red local, también por `http`: nada de prueba puede acabar en una web de verdad.
 */
class DireccionesWeb @Inject constructor(private val pruebas: ModoPruebasTarjeta, private val http: HttpPermitido) {
    /** [texto] acabada en `/`, o null si no vale. */
    suspend operator fun invoke(texto: String): String? {
        val t = texto.trim()
        val m = DIRECCION.matchEntire(if ("://" in t) t else "https://$t") ?: return null
        val (escrito, servidor, puerto, ruta) = m.destructured
        val esquema = escrito.lowercase(Locale.ROOT)
        val host = try {
            IDN.toASCII(servidor).lowercase(Locale.ROOT)
        } catch (e: IllegalArgumentException) {
            return null
        }
        val vale = if (pruebas()) esLocal(host) && (esquema == "https" || http(host)) else esquema == "https" && DOMINIO.matches(host)
        if (!vale || (puerto.isNotEmpty() && puerto.toInt() !in 1..65_535) || ".." in ruta) return null
        return "$esquema://$host" + (if (puerto.isEmpty()) "" else ":$puerto") + ruta.ifEmpty { "/" }.let { if (it.endsWith("/")) it else "$it/" }
    }

    private fun esLocal(host: String) = host == "localhost" || LAZO.matches(host) || direccionLocal(host) == host

    suspend fun motivo(): String = if (pruebas()) SOLO_LOCAL else NO_VALIDA

    companion object {
        const val NO_VALIDA = "Escribe la dirección de la carta, como https://www.mibar.es/carta/"
        const val SOLO_LOCAL = 
            "Aquí solo se puede enviar a una web de prueba: en la red del bar, con https, como https://192.168.1.20/carta/, o en esta " +
                "misma tablet, como http://127.0.0.1:8080/carta/"

        /** Sin usuario, parámetros ni `#`: ninguno de sus caracteres cabe. */
        private val DIRECCION = Regex("""(https?)://([^/?#@:\\\s\[\]]+)(?::(\d{1,5}))?(/[A-Za-z0-9._~%/-]*)?""", RegexOption.IGNORE_CASE)

        /** Con algún punto, y acabado en letras: una IP no vale. */
        private val DOMINIO = Regex("""(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z][a-z0-9-]*[a-z0-9]""")
        private val LAZO = Regex("""127\.0\.0\.\d{1,3}""")
    }
}
