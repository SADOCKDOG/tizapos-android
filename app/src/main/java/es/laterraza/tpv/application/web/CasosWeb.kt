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

/** La web guardada todavía no sabe que se ha dejado de enviar, y al activar otra ya no se le podría decir. */
class WebAnteriorSinAvisar : Exception("La web anterior no sabe que se ha dejado de enviar")

/** Empieza a enviar la carta, o corrige la clave de la web a la que ya se envía. */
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
    /**
     * [clave] null conserva la guardada. Con la carta activada no se cambia de web: la de antes se quedaría sin saberlo. Si
     * hay una apagada sin entregar y la web tiene una carta, otra web lanza [WebAnteriorSinAvisar] salvo con [sinAvisarALaAnterior].
     */
    suspend operator fun invoke(direccion: String, clave: String? = null, sinAvisarALaAnterior: Boolean = false) {
        exigirEncargado(sesion, "cambiar la carta en la web")
        val destino = direcciones(direccion)
        val nueva = clave?.let(::claveLimpia)
        val claveMala = clave?.let(::motivoClaveMala)
        val errores = buildList {
            if (destino == null) add(ErrorCampo("direccion", direcciones.motivo()))
            claveMala?.let { add(ErrorCampo("clave", it)) }
            if (clave == null) errorEnLaGuardada()?.let { add(ErrorCampo("clave", it)) }
        }
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val config = ConfigWeb(activa = true, direccion = destino)
        // Empezado, acaba: a medias quedaría activada sin su apunte en el Registro.
        withContext(NonCancellable) {
            tx.ejecutar {
                val antes = almacen.observar().first()
                if (antes.direccion != null && antes.direccion != destino) {
                    if (antes.activa) throw ErrorCuenta.TransicionInvalida("Para cambiar de web, primero deja de enviar")
                    // La que nunca ha recibido nada no tiene nada que apagar: suele ser una dirección mal escrita.
                    if (antes.apagadaPendiente && !sinAvisarALaAnterior && almacen.ultimoEnvio() != null) throw WebAnteriorSinAvisar()
                }
                if (!antes.activa) auditoria.registrar(apunte(ids, reloj, sesion, activa = true, destino))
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
                    auditoria.registrar(apunte(ids, reloj, sesion, activa = false, antes.direccion))
                    almacen.guardar(antes.copy(activa = false, apagadaPendiente = true), null)
                }
            }
        }
    }
}

/** Envía ya la carta, o la apagada que esté pendiente. Ver [PublicadorCarta.enviarAhora]. */
class EnviarCartaAhora @Inject constructor(
    private val almacen: AlmacenConfigWeb,
    private val publicador: PublicadorCarta,
    private val sesion: SesionEncargado,
) {
    suspend operator fun invoke(): RespuestaEnvio {
        exigirEncargado(sesion, "enviar la carta a la web")
        val c = almacen.observar().first()
        if (!c.activa && !c.apagadaPendiente) throw ErrorCuenta.TransicionInvalida("La carta en la web no está activada")
        return publicador.enviarAhora()
    }
}

private fun apunte(ids: IdGenerator, reloj: Clock, sesion: SesionEncargado, activa: Boolean, direccion: String?) = nuevoEvento(
    ids, reloj.ahora(), sesion.actor(), TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, Ajuste.CARTA_WEB,
    mapOf("antes" to texto(!activa), "despues" to texto(activa), "direccion" to direccion.orEmpty()),
)

private fun texto(activa: Boolean) = if (activa) "activada" else "desactivada"
