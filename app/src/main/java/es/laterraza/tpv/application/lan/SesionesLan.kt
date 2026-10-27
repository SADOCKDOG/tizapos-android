package es.laterraza.tpv.application.lan

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.personal.CodificadorPin
import es.laterraza.tpv.application.personal.DispositivosRepository
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.gestion.EstadoPin
import es.laterraza.tpv.domain.personal.Dispositivo
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val DURACION_SESION_MS = 12 * 60 * 60_000L

/** El último contacto de un móvil se apunta como mucho una vez por minuto. */
private const val CONTACTO_CADA_MS = 60_000L

data class SesionLan(val token: String, val dispositivoId: String, val empleadoId: String, val expiraTs: Long) {
    override fun toString() = "SesionLan(token=***, dispositivoId=$dispositivoId, empleadoId=$empleadoId, expiraTs=$expiraTs)"
}

/**
 * Sesiones de empleado abiertas en comanderas y fallos de PIN por empleado.
 * Solo en memoria (spec §6.5): tras reiniciar el Core se vuelve a meter el PIN.
 */
@Singleton
class SesionesLan @Inject constructor() {
    internal val sesiones = ConcurrentHashMap<String, SesionLan>()
    internal val pines = HashMap<String, EstadoPin>()
    internal val cerrojo = Mutex()
}

/** El token del dispositivo, de la cabecera `Authorization`. Sin token o revocado: [ErrorLan.DispositivoRevocado]. */
class AutenticarDispositivo @Inject constructor(
    private val dispositivos: DispositivosRepository,
    private val reloj: Clock,
) {
    suspend operator fun invoke(token: String?): Dispositivo {
        if (token.isNullOrBlank()) throw ErrorLan.DispositivoRevocado()
        val d = dispositivos.porTokenHash(sha256(token))?.takeIf { it.activo } ?: throw ErrorLan.DispositivoRevocado()
        val ahora = reloj.ahora()
        if (ahora - (d.ultimoContactoTs ?: 0L) >= CONTACTO_CADA_MS) dispositivos.tocar(d.id, ahora)
        return d
    }
}

/**
 * Nombre + PIN en la comandera (spec §4.3). El encargado usa su PIN de siempre
 * ([AutorizarEncargado] cuenta sus fallos); los camareros, el suyo, con el mismo
 * bloqueo de [EstadoPin]. El genérico «Camarero» no puede entrar.
 */
class AbrirSesionEmpleado @Inject constructor(
    private val empleados: EmpleadosRepository,
    private val codificador: CodificadorPin,
    private val autorizarEncargado: AutorizarEncargado,
    private val sesiones: SesionesLan,
    private val secretos: Secretos,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(dispositivo: Dispositivo, empleadoId: String, pin: String): SesionLan {
        val e = empleados.empleado(empleadoId)?.takeIf { it.activo && it.id != SesionEncargado.CAMARERO_ID }
            ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        if (e.id == SesionEncargado.ENCARGADO_ID) {
            autorizarEncargado(pin)
        } else {
            comprobarCamarero(dispositivo, e.id, e.nombre, pin)
        }
        val s = SesionLan(secretos.nuevo(32), dispositivo.id, e.id, reloj.ahora() + DURACION_SESION_MS)
        sesiones.sesiones[s.token] = s
        return s
    }

    private suspend fun comprobarCamarero(dispositivo: Dispositivo, id: String, nombre: String, pin: String) = sesiones.cerrojo.withLock {
        val ahora = reloj.ahora()
        val estado = (sesiones.pines[id] ?: EstadoPin()).normalizado(ahora)
        if (estado.bloqueado(ahora)) throw ErrorCuenta.PinBloqueado(estado.bloqueadoHasta - ahora)
        val guardado = empleados.pinHash(id) ?: throw ErrorCuenta.TransicionInvalida("$nombre no tiene PIN: pónselo en Gestión › Personal")
        if (codificador.comprueba(pin, guardado)) {
            sesiones.pines.remove(id)
            return@withLock
        }
        val nuevo = estado.fallo(ahora)
        sesiones.pines[id] = nuevo
        auditoria.registrar(
            nuevoEvento(ids, ahora, Actor(id, dispositivo.id), TipoEvento.EMPLEADO_PIN_FALLIDO, TipoEntidad.EMPLEADO, id, mapOf("nombre" to nombre, "bloqueos" to nuevo.bloqueos.toString())),
        )
        if (nuevo.bloqueado(ahora)) throw ErrorCuenta.PinBloqueado(nuevo.bloqueadoHasta - ahora)
        throw ErrorCuenta.PinIncorrecto()
    }
}

/** La sesión de la cabecera `X-Sesion`: de este dispositivo, sin caducar y con el empleado aún activo. */
class ValidarSesion @Inject constructor(
    private val sesiones: SesionesLan,
    private val empleados: EmpleadosRepository,
    private val reloj: Clock,
) {
    suspend operator fun invoke(dispositivo: Dispositivo, token: String?): SesionLan {
        val s = token?.let { sesiones.sesiones[it] } ?: throw ErrorLan.SesionCaducada()
        val valida = s.dispositivoId == dispositivo.id &&
            reloj.ahora() < s.expiraTs &&
            empleados.empleado(s.empleadoId)?.activo == true
        if (!valida) {
            if (s.dispositivoId == dispositivo.id) sesiones.sesiones.remove(s.token)
            throw ErrorLan.SesionCaducada()
        }
        return s
    }
}

/** Cierra la sesión del token solo si es de este dispositivo. */
class CerrarSesionEmpleado @Inject constructor(private val sesiones: SesionesLan) {
    operator fun invoke(dispositivo: Dispositivo, token: String?) {
        val s = token?.let { sesiones.sesiones[it] } ?: return
        if (s.dispositivoId == dispositivo.id) sesiones.sesiones.remove(s.token, s)
    }
}
