package es.laterraza.tpv.application.lan

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.personal.ComprobarPinEmpleado
import es.laterraza.tpv.application.personal.DispositivosRepository
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.application.personal.puedeEntrarEn
import es.laterraza.tpv.domain.gestion.EstadoPin
import es.laterraza.tpv.domain.personal.Dispositivo
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex

const val DURACION_SESION_MS = 12 * 60 * 60_000L

/** El último contacto de un móvil se apunta como mucho una vez por minuto. */
private const val CONTACTO_CADA_MS = 60_000L

data class SesionLan(val token: String, val dispositivoId: String, val empleadoId: String, val expiraTs: Long) {
    override fun toString() = "SesionLan(token=***, dispositivoId=$dispositivoId, empleadoId=$empleadoId, expiraTs=$expiraTs)"
}

/**
 * Sesiones de empleado abiertas en comanderas y fallos de PIN por empleado (de la tablet y de los móviles).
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
 * Nombre + PIN en la comandera (spec §4.3). El PIN lo comprueba [ComprobarPinEmpleado], igual que en la
 * tablet y con el mismo bloqueo por empleado. El genérico «Camarero» no puede entrar.
 */
class AbrirSesionEmpleado @Inject constructor(
    private val comprobar: ComprobarPinEmpleado,
    private val sesiones: SesionesLan,
    private val secretos: Secretos,
    private val reloj: Clock,
) {
    suspend operator fun invoke(dispositivo: Dispositivo, empleadoId: String, pin: String): SesionLan {
        val e = comprobar(empleadoId, pin, dispositivo.id)
        val s = SesionLan(secretos.nuevo(32), dispositivo.id, e.empleadoId, reloj.ahora() + DURACION_SESION_MS)
        sesiones.sesiones[s.token] = s
        return s
    }
}

/**
 * La sesión de la cabecera `X-Sesion`: de este dispositivo, sin caducar y con el empleado aún activo y dentro de su
 * vigencia en la jornada en curso.
 */
class ValidarSesion @Inject constructor(
    private val sesiones: SesionesLan,
    private val empleados: EmpleadosRepository,
    private val jornada: JornadaDeNegocio,
    private val reloj: Clock,
) {
    suspend operator fun invoke(dispositivo: Dispositivo, token: String?): SesionLan {
        val s = token?.let { sesiones.sesiones[it] } ?: throw ErrorLan.SesionCaducada()
        val valida = s.dispositivoId == dispositivo.id &&
            reloj.ahora() < s.expiraTs &&
            empleados.empleado(s.empleadoId)?.puedeEntrarEn(jornada.hoy()) == true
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
