package es.laterraza.tpv.application.copias

import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.esDemo
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.inicio.SinEstrenar
import es.laterraza.tpv.domain.MARCA
import es.laterraza.tpv.domain.copias.CampoNumeracion
import es.laterraza.tpv.domain.copias.Numeracion
import es.laterraza.tpv.domain.copias.camposMenores
import es.laterraza.tpv.domain.copias.numerosPerdidos
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/*
 * Importar una copia de seguridad (fase 7, entrega 2). La copia se lee y se comprueba en un temporal; solo al
 * confirmar se prepara el cambio de la base, que se hace al arrancar de nuevo. Solo el encargado, o cualquiera en una
 * caja sin estrenar ([PermisoImportar]), y solo en una caja sin ventas. La contraseña nunca va en un evento ni en un mensaje.
 */

private const val QUE_IMPORTAR = "importar una copia de seguridad"

/**
 * Lo que se sabe de la copia ya leída y descifrada en un temporal. [id] identifica los temporales; [fichero] es su
 * nombre si se conoce; [datosHasta] es el evento más reciente de su Registro (milisegundos), null si no tiene;
 * [numeracion] son los últimos números que trae.
 */
data class CopiaLeida(val id: String, val fichero: String?, val datosHasta: Long?, val numeracion: Numeracion)

/** Lo que hace falta de la base y de los ficheros para importar; lo implementa la capa de datos. */
interface Restauracion {
    /** Si la caja no tiene ventas, movimientos de cuenta, registros fiscales ni Z cerrados. */
    suspend fun cajaVacia(): Boolean

    /** Copia [origen] a un temporal, la abre con [contrasena] y la comprueba. Lanza [ErrorImportar]. */
    suspend fun leer(origen: String, contrasena: String): CopiaLeida

    /** Deja listo el cambio de la base con la numeración [escrita] y los [eventos] del Registro, que se aplica al arrancar. */
    suspend fun preparar(copia: CopiaLeida, escrita: Numeracion, eventos: List<EventoAuditoria>)

    /** Borra los temporales de [copia] y todo lo que dejó [preparar], incluida la marca de cambio lista; la base no cambia. */
    suspend fun descartar(copia: CopiaLeida)

    /** Reinicia la app para que el cambio de ficheros se haga al arrancar. */
    fun reiniciar()
}

/** Por qué no se pudo importar; el mensaje es el texto de la pantalla y nunca lleva la contraseña. */
sealed class ErrorImportar(mensaje: String, causa: Throwable? = null) : Exception(mensaje, causa) {
    class CajaConVentas : ErrorImportar("Solo se puede importar en una caja sin ventas.")

    /** El PIN del ejemplo lo sabe cualquiera: una copia de verdad no puede quedarse con él. */
    class EnDemo : ErrorImportar("Borra antes la demostración.")

    class NoEsCopia : ErrorImportar("Este fichero no es una copia de $MARCA.")

    class MasNueva : ErrorImportar("La copia es de una versión más nueva de la app: actualiza la app primero.")

    class ContrasenaMala : ErrorImportar("La contraseña no abre la copia.")

    class Danada(causa: Throwable? = null) : ErrorImportar("La copia está dañada.", causa)

    class NumerosMenores(val campos: Set<CampoNumeracion>) : ErrorImportar("No puede ser menor que el de la copia.")
}

/**
 * Quién puede importar: el encargado identificado o, en una caja sin estrenar, cualquiera. Ahí no hay nada que proteger
 * ni un PIN que pedir, y la copia ya lleva su contraseña.
 */
class PermisoImportar @Inject constructor(
    private val sesion: SesionEncargado,
    private val sinEstrenar: SinEstrenar,
    private val ajustes: AjustesRepository,
) {
    /** Lanza si no se puede. Devuelve quién lo firma en el Registro: siempre el encargado. */
    suspend fun exigir(): Actor {
        if (!sesion.activa() && !sinEstrenar()) throw ErrorCuenta.SinPermiso(QUE_IMPORTAR)
        return sesion.actor().copy(empleadoId = SesionEncargado.ENCARGADO_ID)
    }

    suspend fun enDemo(): Boolean = ajustes.esDemo()
}

class PuedeImportar @Inject constructor(
    private val restauracion: Restauracion,
    private val permiso: PermisoImportar,
) {
    /** True si la caja está vacía y se puede importar. */
    suspend operator fun invoke(): Boolean {
        permiso.exigir()
        return !permiso.enDemo() && restauracion.cajaVacia()
    }
}

class LeerCopia @Inject constructor(
    private val restauracion: Restauracion,
    private val permiso: PermisoImportar,
) {
    /** Lee y comprueba la copia de [origen]. Con ventas en la caja lanza [ErrorImportar.CajaConVentas] sin leer. */
    suspend operator fun invoke(origen: String, contrasena: String): CopiaLeida {
        permiso.exigir()
        if (permiso.enDemo()) throw ErrorImportar.EnDemo()
        if (!restauracion.cajaVacia()) throw ErrorImportar.CajaConVentas()
        return restauracion.leer(origen, contrasena)
    }
}

class ImportarCopia @Inject constructor(
    private val restauracion: Restauracion,
    private val almacen: AlmacenCopias,
    private val permiso: PermisoImportar,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    /**
     * Prepara el cambio con la numeración [escrita] (lo último emitido, que puede ser más que lo de la copia),
     * fija [contrasena] como la de las copias, vacía la «Última copia» y reinicia. Un número menor que el de la
     * copia es [ErrorImportar.NumerosMenores] y no se toca nada (la copia sigue leída, para corregirlo). Si
     * [Restauracion.preparar] o guardar la contraseña falla antes de reiniciar se descartan los temporales y se relanza ese error.
     */
    suspend operator fun invoke(copia: CopiaLeida, escrita: Numeracion, contrasena: String) {
        val actor = permiso.exigir()
        if (permiso.enDemo()) throw ErrorImportar.EnDemo()
        if (!restauracion.cajaVacia()) throw ErrorImportar.CajaConVentas()
        val menores = camposMenores(copia.numeracion, escrita)
        if (menores.isNotEmpty()) throw ErrorImportar.NumerosMenores(menores)
        val ts = reloj.ahora()
        val eventos = listOf(
            nuevoEvento(
                ids, ts, actor, TipoEvento.COPIA_IMPORTADA, TipoEntidad.COPIA, copia.fichero ?: "copia",
                mapOf("fichero" to (copia.fichero ?: ""), "datosHasta" to (copia.datosHasta?.toString() ?: "")),
            ),
            nuevoEvento(
                ids, ts, actor, TipoEvento.NUMEROS_PERDIDOS, TipoEntidad.COPIA, copia.fichero ?: "copia",
                mapOf("rangos" to numerosPerdidos(copia.numeracion, escrita).joinToString(" · ")),
            ),
        )
        try {
            restauracion.preparar(copia, escrita, eventos)
            almacen.guardarContrasena(contrasena)
            almacen.borrarUltima()
        } catch (e: Throwable) {
            // Cualquier fallo antes de reiniciar deja la base como estaba: se quita también la marca de cambio.
            descartarSinFallar(copia)
            throw e
        }
        restauracion.reiniciar()
    }

    /** Borra los temporales aunque la corrutina esté cancelada, sin que su fallo tape el error original. */
    private suspend fun descartarSinFallar(copia: CopiaLeida) {
        try {
            withContext(NonCancellable) { restauracion.descartar(copia) }
        } catch (e: Exception) {
            // Mejor esfuerzo: el error que se cuenta es el de preparar.
        }
    }
}

class DescartarCopia @Inject constructor(private val restauracion: Restauracion) {
    /** Cancelar o salir tras leer la copia: se borran los temporales y la base no cambia. */
    suspend operator fun invoke(copia: CopiaLeida) {
        restauracion.descartar(copia)
    }
}

/** Cómo acabó el cambio de base de una importación al arrancar de nuevo. */
enum class ResultadoImportar { APLICADO, FALLIDO }

class TomarResultadoImportar @Inject constructor(
    private val almacen: AlmacenCopias,
    private val permiso: PermisoImportar,
) {
    /** El resultado del último arranque con un cambio de base, una sola vez; null si no lo hubo. */
    suspend operator fun invoke(): ResultadoImportar? {
        permiso.exigir()
        return almacen.tomarResultadoImportar()
    }
}
