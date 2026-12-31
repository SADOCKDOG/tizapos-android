package es.laterraza.tpv.application.web

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

// Gestión › Carta en la web: solo el encargado. En el Registro queda que se activa o se desactiva, nunca la clave.

/** Empieza a enviar la carta, o corrige la dirección o la clave de la que ya se envía. */
class ActivarCartaWeb @Inject constructor(
    private val tx: Transaccion,
    private val almacen: AlmacenConfigWeb,
    private val direcciones: DireccionesWeb,
    private val publicador: PublicadorCarta,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    /** [clave] null conserva la guardada. */
    suspend operator fun invoke(direccion: String, clave: String? = null) {
        exigirEncargado(sesion, "cambiar la carta en la web")
        val destino = direcciones(direccion)
        val nueva = clave?.let(::claveLimpia)
        val errores = buildList {
            if (destino == null) add(ErrorCampo("direccion", direcciones.motivo()))
            if (clave != null && nueva == null) add(ErrorCampo("clave", CLAVE_MAL_ESCRITA))
            if (clave == null) errorEnLaGuardada()?.let { add(ErrorCampo("clave", it)) }
        }
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val config = ConfigWeb(activa = true, direccion = destino)
        // Empezado, acaba: a medias quedaría activada sin su apunte en el Registro.
        withContext(NonCancellable) {
            tx.ejecutar {
                val antes = almacen.observar().first()
                if (!antes.activa) auditoria.registrar(apunte(ids, reloj, sesion, activa = true))
                almacen.guardar(config, nueva)
                // Si solo cambia la clave, la configuración es la misma y el publicador no se entera.
                if (antes == config) publicador.avisar()
            }
        }
    }

    private suspend fun errorEnLaGuardada(): String? = try {
        if (almacen.clave()?.let(::claveBien) == true) null else FALTA_LA_CLAVE
    } catch (e: ClaveNoLeida) {
        CLAVE_NO_LEIDA
    }

    companion object {
        const val CLAVE_MAL_ESCRITA = "La clave no está bien escrita. Son 28 letras y números, en 7 grupos de 4"
        const val CLAVE_NO_LEIDA = "No se ha podido leer la clave guardada. Escríbela otra vez"
        const val FALTA_LA_CLAVE = "Escribe la clave de la carta en la web"
    }
}

/** Deja de enviar: lo último que recibe la web es una carta apagada, que queda pendiente hasta que llegue. */
class DejarDeEnviarCarta @Inject constructor(
    private val tx: Transaccion,
    private val almacen: AlmacenConfigWeb,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke() {
        exigirEncargado(sesion, "cambiar la carta en la web")
        withContext(NonCancellable) {
            tx.ejecutar {
                val antes = almacen.observar().first()
                if (antes.activa) {
                    auditoria.registrar(apunte(ids, reloj, sesion, activa = false))
                    almacen.guardar(antes.copy(activa = false, apagadaPendiente = true), null)
                }
            }
        }
    }
}

/** Envía ya la carta, o la apagada que esté pendiente, y devuelve cómo ha quedado. */
class EnviarCartaAhora @Inject constructor(
    private val almacen: AlmacenConfigWeb,
    private val publicador: PublicadorCarta,
    private val sesion: SesionEncargado,
) {
    suspend operator fun invoke(): EstadoWeb {
        exigirEncargado(sesion, "enviar la carta a la web")
        val c = almacen.observar().first()
        if (!c.activa && !c.apagadaPendiente) throw ErrorCuenta.TransicionInvalida("La carta en la web no está activada")
        return publicador.enviarAhora()
    }
}

private fun apunte(ids: IdGenerator, reloj: Clock, sesion: SesionEncargado, activa: Boolean) = nuevoEvento(
    ids, reloj.ahora(), sesion.actor(), TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, Ajuste.CARTA_WEB,
    mapOf("antes" to texto(!activa), "despues" to texto(activa)),
)

private fun texto(activa: Boolean) = if (activa) "activada" else "desactivada"
