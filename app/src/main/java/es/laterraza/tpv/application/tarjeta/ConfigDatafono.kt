package es.laterraza.tpv.application.tarjeta

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.esDemo
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Cómo se cobra con tarjeta en este bar. Se guarda por nombre. */
enum class FormaTarjeta(val texto: String) {
    /** El datáfono va por su cuenta: «Tarjeta (manual)». */
    APARTE("Datáfono o móvil aparte"),
    COMERCIA("Datáfono de Comercia"),
    SIMULADO("Datáfono simulado"),
}

/** Sin la clave: ella va aparte y no se enseña. [huella], la del certificado que confirmó el encargado. */
data class ConfigDatafono(
    val forma: FormaTarjeta = FormaTarjeta.APARTE,
    val direccion: String? = null,
    val huella: String? = null,
    val modelo: String? = null,
)

/** La configuración del datáfono de esta tablet: fuera de la base, así que no viaja en las copias. */
interface AlmacenConfigDatafono {
    fun observar(): Flow<ConfigDatafono>

    /** [clave] null conserva la que hubiera. */
    suspend fun guardar(c: ConfigDatafono, clave: String?)

    suspend fun clave(): String?

    /** Olvida todo, también la clave: queda [FormaTarjeta.APARTE]. */
    suspend fun borrar()
}

/** Lo que se sabe al preguntar su versión a lo que hay en una dirección. */
sealed interface PruebaConexion {
    data class Ok(val version: String) : PruebaConexion
    data object ClaveMala : PruebaConexion
    data object CertificadoDistinto : PruebaConexion
    data object SinRespuesta : PruebaConexion
    data object NoEsUnDatafono : PruebaConexion
}

/**
 * Se puede jugar con pantallas de prueba: en la app de pruebas y en el bar de ejemplo. Ahí, y solo ahí, vale el
 * datáfono simulado, y uno de verdad se usa con su aplicación `dummy`, sin dinero. En un bar de verdad, nunca: un
 * cobro simulado cerraría una cuenta sin haberla cobrado.
 */
class ModoPruebasTarjeta @Inject constructor(
    private val ajustes: AjustesRepository,
    @Named(APP_DE_PRUEBAS) private val appDePruebas: Boolean,
) {
    suspend operator fun invoke(): Boolean = appDePruebas || ajustes.esDemo()

    companion object {
        const val APP_DE_PRUEBAS = "appDePruebas"
    }
}

/** Una IPv4 de red privada, sin `https://` ni puerto; null si no lo es. La clave no debe salir del bar. */
fun direccionLocal(texto: String): String? {
    val ip = texto.trim().removePrefix("https://").removeSuffix("/").removeSuffix(":3000")
    val n = ip.split(".").map { parte -> parte.toIntOrNull()?.takeIf { it in 0..255 && it.toString() == parte } ?: return null }
    if (n.size != 4) return null
    val privada = n[0] == 10 || (n[0] == 172 && n[1] in 16..31) || (n[0] == 192 && n[1] == 168)
    return ip.takeIf { privada }
}

/** Cambia la forma de cobrar con tarjeta: el encargado, sin cobros a medias. */
class GuardarConfigDatafono @Inject constructor(
    private val tx: Transaccion,
    private val almacen: AlmacenConfigDatafono,
    private val intentos: IntentosCobroRepository,
    private val pruebas: ModoPruebasTarjeta,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(c: ConfigDatafono, clave: String? = null) {
        exigirEncargado(sesion, "cambiar el datáfono")
        val nueva = clave?.trim()
        when (c.forma) {
            FormaTarjeta.APARTE -> Unit
            FormaTarjeta.SIMULADO -> if (!pruebas()) throw ErrorCuenta.TransicionInvalida(SIMULADO_SOLO_EN_PRUEBAS)
            FormaTarjeta.COMERCIA -> {
                val errores = buildList {
                    if (c.direccion == null || direccionLocal(c.direccion) != c.direccion) add(ErrorCampo("direccion", DIRECCION_NO_VALIDA))
                    if (c.huella.isNullOrBlank()) add(ErrorCampo("certificado", "Falta confirmar el certificado del datáfono"))
                    if ((nueva ?: almacen.clave()).isNullOrBlank()) add(ErrorCampo("clave", "Falta la clave que da Comercia"))
                }
                if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
            }
        }
        // Empezado, acaba: a medias quedaría el datáfono cambiado sin su apunte en el Registro.
        withContext(NonCancellable) { aplicar(c, nueva) }
    }

    private suspend fun aplicar(c: ConfigDatafono, nueva: String?) {
        tx.ejecutar {
            val antes = almacen.observar().first()
            // Un cobro sin resolver se consulta en el terminal que lo empezó: con otro no se sabría si se cobró. El mismo
            // (su certificado lo dice) sí puede tener otra dirección u otra clave: sin corregirlas no se podría consultar.
            val elMismo = c.forma == FormaTarjeta.COMERCIA && antes.forma == c.forma && antes.huella == c.huella
            if (!elMismo && intentos.pendientes().isNotEmpty()) throw ErrorCuenta.TransicionInvalida(COBRO_PENDIENTE)
            if (antes.forma != c.forma) {
                auditoria.registrar(
                    nuevoEvento(
                        ids, reloj.ahora(), sesion.actor(), TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, Ajuste.DATAFONO,
                        mapOf("antes" to antes.forma.texto, "despues" to c.forma.texto),
                    ),
                )
            }
            if (c.forma == FormaTarjeta.APARTE) almacen.borrar() else almacen.guardar(c, nueva)
        }
    }

    companion object {
        const val SIMULADO_SOLO_EN_PRUEBAS = "El datáfono simulado solo se puede usar en el bar de ejemplo"
        const val DIRECCION_NO_VALIDA = "Escribe la dirección del datáfono en la red del bar, como 192.168.1.60"
        const val COBRO_PENDIENTE = 
            "Hay un cobro con tarjeta sin resolver. Abre esa cuenta y toca Cobrar, o resuélvelo al cerrar la caja. Hasta entonces " +
                "solo se puede corregir la dirección o la clave del mismo datáfono"
    }
}
