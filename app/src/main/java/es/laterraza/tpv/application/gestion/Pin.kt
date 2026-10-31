package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.gestion.ReglasPin
import javax.inject.Inject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal fun validarNuevo(pin: String, repetido: String) {
    ReglasPin.errorDeFormato(pin)?.let { throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("pin", it))) }
    if (pin != repetido) throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("repetido", "Los dos PIN no coinciden")))
}

/** Un solo cerrojo para crear y para verificar: «comprobar y guardar» no se parte entre dos llamadas. */
private val cerrojoVerificacion = Mutex()

/** La primera vez que se entra en Gestión. El PIN nunca va a la auditoría. */
class CrearPin @Inject constructor(
    private val almacen: AlmacenPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(pin: String, repetido: String) {
        // Dos creaciones a la vez no pueden pasar las dos la comprobación de «ya hay PIN».
        cerrojoVerificacion.withLock {
            if (almacen.hayPin()) throw ErrorCuenta.SinPermiso("crear otro PIN: ya hay uno")
            validarNuevo(pin, repetido)
            almacen.guardar(pin)
        }
        sesion.abrir()
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.PIN_CREADO, TipoEntidad.PIN, "encargado", emptyMap()))
    }
}

/**
 * Verifica el PIN contando los fallos. Estando bloqueado se rechaza con
 * [ErrorCuenta.PinBloqueado] sin verificar ni tocar el estado (`fallo` no mira
 * el bloqueo y reiniciaría la espera). Un cerrojo serializa toda
 * la secuencia (leer estado, derivar, escribir) para que dos intentos a la vez
 * cuenten los dos. Sin transacción a propósito: el fallo tiene que quedar en la auditoría aunque el caso termine con error.
 */
private suspend fun verificar(
    pin: String,
    almacen: AlmacenPin,
    sesion: SesionEncargado,
    auditoria: AuditLog,
    reloj: Clock,
    ids: IdGenerator,
    por: Actor? = null,
) {
    cerrojoVerificacion.withLock {
        val ahora = reloj.ahora()
        val guardado = almacen.estado()
        val estado = guardado.normalizado(ahora)
        if (estado != guardado) almacen.guardarEstado(estado)
        if (estado.bloqueado(ahora)) throw ErrorCuenta.PinBloqueado(estado.bloqueadoHasta - ahora)
        if (almacen.comprueba(pin)) {
            almacen.guardarEstado(estado.acierto())
            return
        }
        val nuevo = estado.fallo(ahora)
        almacen.guardarEstado(nuevo)
        auditoria.registrar(
            nuevoEvento(ids, ahora, por ?: sesion.actor(), TipoEvento.PIN_FALLIDO, TipoEntidad.PIN, "encargado",
                mapOf("bloqueos" to nuevo.bloqueos.toString())),
        )
        if (nuevo.bloqueado(ahora)) throw ErrorCuenta.PinBloqueado(nuevo.bloqueadoHasta - ahora)
        throw ErrorCuenta.PinIncorrecto()
    }
}

/** Comprueba el PIN y abre la sesión. */
class ComprobarPin @Inject constructor(
    private val almacen: AlmacenPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(pin: String) {
        verificar(pin, almacen, sesion, auditoria, reloj, ids)
        sesion.abrir()
    }
}

/**
 * El PIN del encargado para que un camarero anule lo enviado o invite. Cuenta
 * los fallos como al entrar en Gestión, pero no abre la sesión. Devuelve quién autorizó.
 */
class AutorizarEncargado @Inject constructor(
    private val almacen: AlmacenPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(pin: String, por: Actor? = null): String {
        // Sin PIN creado no hay nada que comprobar: no cuenta como fallo.
        if (!almacen.hayPin()) throw ErrorCuenta.PinSinCrear()
        verificar(pin, almacen, sesion, auditoria, reloj, ids, por)
        return SesionEncargado.ENCARGADO_ID
    }
}

/** Desde Permisos: con la sesión abierta y el PIN actual. */
class CambiarPin @Inject constructor(
    private val almacen: AlmacenPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(actual: String, nuevo: String, repetido: String) {
        exigirEncargado(sesion, "cambiar el PIN")
        verificar(actual, almacen, sesion, auditoria, reloj, ids)
        validarNuevo(nuevo, repetido)
        almacen.guardar(nuevo)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.PIN_CAMBIADO, TipoEntidad.PIN, "encargado", emptyMap()))
    }
}
