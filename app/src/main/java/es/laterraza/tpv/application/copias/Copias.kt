package es.laterraza.tpv.application.copias

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.esDemo
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.copias.ErrorContrasena
import es.laterraza.tpv.domain.copias.diasSinCopia
import es.laterraza.tpv.domain.copias.necesitaAviso
import es.laterraza.tpv.domain.copias.validarContrasena
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.esEncargado
import java.io.InputStream
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/*
 * Copias de seguridad (fase 7, entrega 1): la contraseña, la exportación de la foto cifrada de la base y el aviso
 * tras cerrar la caja. La contraseña y la «Última copia» viven fuera de la base ([AlmacenCopias]); nada de esto
 * toca el esquema. Solo el encargado fija la contraseña y exporta; el aviso lo ve quien cierra.
 */

private const val QUE_COPIAS = "hacer copias de seguridad"

/** La última copia exportada: cuándo (milisegundos) y con qué nombre quedó en la carpeta elegida. */
data class UltimaCopia(val ts: Long, val fichero: String)

/** Dónde se guardan la contraseña de las copias y la «Última copia»: fuera de la base. */
interface AlmacenCopias {
    suspend fun hayContrasena(): Boolean
    suspend fun contrasena(): String?
    suspend fun guardarContrasena(contrasena: String)
    suspend fun ultima(): UltimaCopia?
    suspend fun apuntarUltima(copia: UltimaCopia)

    /** Deja vacía la «Última copia»: tras importar, la copia de esta tablet ya no es la que había. */
    suspend fun borrarUltima()

    /**
     * Lo que pasó con el último cambio de base al arrancar, y lo olvida: se dice una sola vez. Null si no hubo cambio
     * o si lo apuntado no se entiende.
     */
    suspend fun tomarResultadoImportar(): ResultadoImportar?
}

/** El temporal con la copia ya hecha y comprobada; cerrarlo lo borra. */
interface FicheroCopia : AutoCloseable {
    val sha256: String
    fun abrir(): InputStream
    override fun close()
}

/** Saca la foto cifrada de la base. Lanza si no puede; lo que devuelve ya está comprobado y lleva la cabecera. */
interface FotoCifrada {
    suspend fun crear(contrasena: String): FicheroCopia
}

/** El sitio que eligió el encargado en «Guardar como»; [destino] es su URI en texto. */
interface DestinoCopia {
    suspend fun escribir(destino: String, copia: FicheroCopia)

    /** El SHA-256 de lo que ahora hay escrito en [destino], releído. */
    suspend fun sha256(destino: String): String

    /** El nombre real del fichero (el encargado pudo renombrarlo); null si no se sabe. */
    suspend fun nombre(destino: String): String?

    /** Borra lo que haya en [destino]: una escritura fallida o con otro SHA no debe quedar en la carpeta. */
    suspend fun borrar(destino: String)
}

/** Por qué no se pudo hacer algo de las copias; el mensaje es el texto de la pantalla y nunca lleva la contraseña. */
sealed class ErrorCopias(mensaje: String, causa: Throwable? = null) : Exception(mensaje, causa) {
    /** Una copia de mentira guardada junto a las buenas es una trampa. */
    class EnDemo : ErrorCopias("En la demostración no se hacen copias.")

    class SinContrasena : ErrorCopias("Fija la contraseña de las copias para poder exportar.")

    class Contrasena(val error: ErrorContrasena) : ErrorCopias(
        when (error) {
            ErrorContrasena.CORTA -> "Mínimo 8 caracteres"
            ErrorContrasena.NO_COINCIDEN -> "Las dos contraseñas no coinciden"
        },
    )

    class NoGuardada(causa: Throwable? = null) :
        ErrorCopias("No se pudo guardar la copia. Prueba otra vez o elige otra carpeta.", causa)
}

/** Lo que enseña la pestaña Copias. */
data class EstadoCopias(val hayContrasena: Boolean, val ultima: UltimaCopia?, val demo: Boolean = false)

class ConsultarCopias @Inject constructor(
    private val almacen: AlmacenCopias,
    private val sesion: SesionEncargado,
    private val ajustes: AjustesRepository,
) {
    suspend operator fun invoke(): EstadoCopias {
        exigirEncargado(sesion, QUE_COPIAS)
        return EstadoCopias(almacen.hayContrasena(), almacen.ultima(), ajustes.esDemo())
    }
}

class FijarContrasenaCopias @Inject constructor(
    private val almacen: AlmacenCopias,
    private val sesion: SesionEncargado,
) {
    /** Guarda la contraseña escrita dos veces; true si ya había una (es un cambio). Si no vale, lanza [ErrorCopias.Contrasena]. */
    suspend operator fun invoke(una: String, otra: String): Boolean {
        exigirEncargado(sesion, QUE_COPIAS)
        validarContrasena(una, otra)?.let { throw ErrorCopias.Contrasena(it) }
        val habia = almacen.hayContrasena()
        almacen.guardarContrasena(una)
        return habia
    }
}

class ExportarCopia @Inject constructor(
    private val almacen: AlmacenCopias,
    private val foto: FotoCifrada,
    private val destinos: DestinoCopia,
    private val tx: Transaccion,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val ajustes: AjustesRepository,
) {
    /**
     * Hace la foto, la escribe en [destino] y la relee para comprobarla. Solo si coincide apunta la «Última copia»
     * (con el nombre real que dé el destino, o [nombrePropuesto] si no lo sabe o no lo puede leer) y el evento.
     * Cualquier fallo de la foto o del destino es [ErrorCopias.NoGuardada]; el temporal se borra siempre.
     *
     * El «Guardar como» ya creó el documento al llegar aquí: cualquier fallo después de recibir [destino] (falta de
     * permiso, sin contraseña, la foto, la escritura o la comprobación) lo borra, para no dejar un fichero vacío o
     * a medias en la carpeta del encargado. Solo el éxito lo conserva.
     */
    suspend operator fun invoke(destino: String, nombrePropuesto: String): UltimaCopia {
        val nombre = try {
            exigirEncargado(sesion, QUE_COPIAS)
            if (ajustes.esDemo()) throw ErrorCopias.EnDemo()
            val contrasena = almacen.contrasena() ?: throw ErrorCopias.SinContrasena()
            try {
                foto.crear(contrasena).use { copia ->
                    destinos.escribir(destino, copia)
                    if (destinos.sha256(destino) != copia.sha256) throw ErrorCopias.NoGuardada()
                    // Ya verificado: no saber el nombre real no invalida una copia buena.
                    try {
                        destinos.nombre(destino)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    } ?: nombrePropuesto
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ErrorCopias) {
                throw e
            } catch (e: Exception) {
                throw ErrorCopias.NoGuardada(e)
            }
        } catch (e: Exception) {
            borrarSinFallar(destino)
            throw e
        }
        val ultima = UltimaCopia(reloj.ahora(), nombre)
        almacen.apuntarUltima(ultima)
        tx.ejecutar {
            auditoria.registrar(
                nuevoEvento(
                    ids, ultima.ts, sesion.actor(), TipoEvento.COPIA_EXPORTADA, TipoEntidad.COPIA,
                    nombre, mapOf("fichero" to nombre),
                ),
            )
        }
        return ultima
    }

    /**
     * Borra lo que quedó en [destino] aunque la corrutina esté cancelada ([NonCancellable]), sin que su propio fallo
     * tape el error original: quien llama vuelve a lanzar el suyo, también si era una cancelación.
     */
    private suspend fun borrarSinFallar(destino: String) {
        try {
            withContext(NonCancellable) { destinos.borrar(destino) }
        } catch (e: Exception) {
            // Mejor esfuerzo: el error que se cuenta es el de la escritura.
        }
    }
}

/** El aviso al cerrar la caja: [dias] sin copia (null = ninguna nunca) y si quien cierra puede exportar ya. */
data class AvisoCopia(val dias: Int?, val puedeExportar: Boolean)

class AvisoCopiaTrasCierre @Inject constructor(
    private val almacen: AlmacenCopias,
    private val reloj: Clock,
    private val quien: QuienOpera,
    private val ajustes: AjustesRepository,
) {
    /** El aviso que toca, o null si la última copia es reciente. No exige encargado: lo ve quien cierra. */
    suspend operator fun invoke(): AvisoCopia? {
        if (ajustes.esDemo()) return null
        val dias = diasSinCopia(almacen.ultima()?.ts, reloj.ahora())
        if (!necesitaAviso(dias)) return null
        val puede = try {
            esEncargado(quien.actor().empleadoId)
        } catch (e: ErrorCuenta.SinPermiso) {
            false
        }
        return AvisoCopia(dias, puede)
    }
}
