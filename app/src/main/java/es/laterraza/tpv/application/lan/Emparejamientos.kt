package es.laterraza.tpv.application.lan

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.personal.DispositivosRepository
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.application.personal.puedeEntrarEn
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.lan.CodigoEmparejamiento
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.domain.personal.errorNombreDispositivo
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** El QR vale 5 minutos; la solicitud que llega con él, otros 5 para que el encargado la acepte. */
const val VIGENCIA_EMPAREJAMIENTO_MS = 5 * 60_000L

/** Códigos malos contra una misma invitación antes de anularla. */
const val FALLOS_CODIGO = 5

/** Lo que muestra el QR del Core, salvo la dirección y la huella, que pone el servidor. */
data class Invitacion(val codigo: String, val nombre: String, val empleadoId: String, val expiraTs: Long, val codigoCorto: String = "") {
    override fun toString() = "Invitacion(codigo=***, nombre=$nombre, empleadoId=$empleadoId, expiraTs=$expiraTs, codigoCorto=***)"
}

/** Un móvil que ha leído el QR y espera el «Aceptar». */
data class Solicitud(val id: String, val codigo: String, val nombre: String, val empleadoId: String, val modelo: String, val expiraTs: Long) {
    override fun toString() = "Solicitud(id=$id, codigo=***, nombre=$nombre, empleadoId=$empleadoId, modelo=$modelo, expiraTs=$expiraTs)"
}

sealed interface EstadoEmparejamiento {
    data object Pendiente : EstadoEmparejamiento
    data class Aceptado(val dispositivoId: String, val token: String) : EstadoEmparejamiento {
        override fun toString() = "Aceptado(dispositivoId=$dispositivoId, token=***)"
    }
    data object Rechazado : EstadoEmparejamiento
    data object Caducado : EstadoEmparejamiento
}

private fun iguales(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

/** El código de sondeo vale tal cual o normalizado: así da igual cómo lo reenvíe el móvil. */
private fun igualesCodigo(guardado: String, recibido: String) =
    iguales(guardado, recibido) || iguales(guardado, CodigoEmparejamiento.normalizar(recibido))

/**
 * El emparejamiento en curso, solo en memoria (spec §5.2): una invitación y una
 * solicitud a la vez. Si el Core se reinicia, se vuelve a generar el QR.
 */
@Singleton
class Emparejamientos @Inject constructor() {
    private val cerrojo = Any()
    private val _invitacion = MutableStateFlow<Invitacion?>(null)
    val invitacion: StateFlow<Invitacion?> = _invitacion.asStateFlow()
    private val _solicitud = MutableStateFlow<Solicitud?>(null)
    val solicitud: StateFlow<Solicitud?> = _solicitud.asStateFlow()

    /** Resultado de cada solicitud resuelta: código, estado y hasta cuándo se guarda; se entrega una vez. */
    private val resueltas = HashMap<String, Triple<String, EstadoEmparejamiento, Long>>()

    /** Solicitud que un «Aceptar» o «Rechazar» ya ha reclamado y está terminando. */
    private var reclamada: String? = null

    /** Códigos malos contra la invitación vigente; a los [FALLOS_CODIGO] se anula. */
    private var fallos = 0

    internal fun invitar(i: Invitacion) = synchronized(cerrojo) {
        fallos = 0
        _invitacion.value = i
        _solicitud.value = null
    }

    fun cancelar() = synchronized(cerrojo) {
        _invitacion.value = null
        _solicitud.value = null
    }

    /** Gasta el código: vale una sola vez. Vale el del QR o el corto tecleado. */
    internal fun pedir(codigo: String, modelo: String, id: String, ahora: Long): Solicitud = synchronized(cerrojo) {
        val i = _invitacion.value
        if (i == null || ahora >= i.expiraTs) throw ErrorLan.CodigoCaducado()
        val normalizado = CodigoEmparejamiento.normalizar(codigo)
        // La solicitud guarda la forma canónica del código con el que se acertó.
        val canonico = when {
            iguales(i.codigo, codigo) -> codigo
            i.codigoCorto.isNotEmpty() && iguales(i.codigoCorto, normalizado) -> normalizado
            else -> null
        }
        if (canonico == null) {
            // Ocho caracteres se pueden adivinar a fuerza de intentos: a los cinco, otra invitación.
            if (++fallos >= FALLOS_CODIGO) _invitacion.value = null
            throw ErrorLan.CodigoCaducado()
        }
        _invitacion.value = null
        Solicitud(id, canonico, i.nombre, i.empleadoId, modelo.trim().take(60), ahora + VIGENCIA_EMPAREJAMIENTO_MS).also { _solicitud.value = it }
    }

    internal fun estado(id: String, codigo: String, ahora: Long): EstadoEmparejamiento = synchronized(cerrojo) {
        val propia = resueltas[id]
        resueltas.values.removeAll { it.third <= ahora }
        if (propia != null) {
            if (!igualesCodigo(propia.first, codigo)) throw ErrorLan.CodigoCaducado()
            resueltas.remove(id)
            return if (propia.third <= ahora) EstadoEmparejamiento.Caducado else propia.second
        }
        val s = _solicitud.value?.takeIf { it.id == id && igualesCodigo(it.codigo, codigo) } ?: throw ErrorLan.CodigoCaducado()
        if (ahora >= s.expiraTs && reclamada != id) {
            _solicitud.value = null
            return EstadoEmparejamiento.Caducado
        }
        EstadoEmparejamiento.Pendiente
    }

    /**
     * Reclama la solicitud para aceptarla o rechazarla: solo una llamada lo consigue.
     * Devuelve null si ya no existe, ha caducado o ya la tiene otra llamada.
     */
    internal fun reclamar(id: String, ahora: Long): Solicitud? = synchronized(cerrojo) {
        val s = _solicitud.value?.takeIf { it.id == id && ahora < it.expiraTs && reclamada != id } ?: return null
        reclamada = id
        s
    }

    /** Cierra una solicitud reclamada con su resultado. */
    internal fun resolver(id: String, estado: EstadoEmparejamiento, ahora: Long) = synchronized(cerrojo) {
        if (reclamada != id) return
        val s = _solicitud.value?.takeIf { it.id == id } ?: return
        resueltas[id] = Triple(s.codigo, estado, ahora + VIGENCIA_EMPAREJAMIENTO_MS)
        _solicitud.value = null
        reclamada = null
    }
}

/** «Emparejar comandera» en el Core: genera el código del QR. */
class CrearInvitacion @Inject constructor(
    private val emparejamientos: Emparejamientos,
    private val empleados: EmpleadosRepository,
    private val jornada: JornadaDeNegocio,
    private val secretos: Secretos,
    private val sesion: SesionEncargado,
    private val reloj: Clock,
) {
    suspend operator fun invoke(nombre: String, empleadoId: String): Invitacion {
        exigirEncargado(sesion, "emparejar comanderas")
        errorNombreDispositivo(nombre)?.let { throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("nombre", it))) }
        empleados.empleado(empleadoId)?.takeIf { it.puedeEntrarEn(jornada.hoy()) }
            ?: throw ErrorCuenta.TransicionInvalida("Elige un empleado activo")
        return Invitacion(secretos.nuevo(16), nombre.trim(), empleadoId, reloj.ahora() + VIGENCIA_EMPAREJAMIENTO_MS, secretos.codigoCorto())
            .also { emparejamientos.invitar(it) }
    }
}

/** El móvil ha leído el QR. Devuelve el id de la solicitud. */
class PedirEmparejamiento @Inject constructor(
    private val emparejamientos: Emparejamientos,
    private val ids: IdGenerator,
    private val reloj: Clock,
) {
    operator fun invoke(codigo: String, modelo: String): String = emparejamientos.pedir(codigo, modelo, ids.nuevo(), reloj.ahora()).id
}

class ConsultarEmparejamiento @Inject constructor(
    private val emparejamientos: Emparejamientos,
    private val reloj: Clock,
) {
    operator fun invoke(solicitudId: String, codigo: String): EstadoEmparejamiento = emparejamientos.estado(solicitudId, codigo, reloj.ahora())
}

class AceptarEmparejamiento @Inject constructor(
    private val tx: Transaccion,
    private val emparejamientos: Emparejamientos,
    private val dispositivos: DispositivosRepository,
    private val secretos: Secretos,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(solicitudId: String): Dispositivo {
        exigirEncargado(sesion, "emparejar comanderas")
        val ahora = reloj.ahora()
        val s = emparejamientos.reclamar(solicitudId, ahora) ?: throw ErrorCuenta.NoEncontrado("esa solicitud")
        val token = secretos.nuevo(32)
        val d = Dispositivo(ids.nuevo(), s.nombre, s.empleadoId, ahora)
        try {
            tx.ejecutar {
                dispositivos.insertar(d, sha256(token))
                auditoria.registrar(
                    nuevoEvento(ids, ahora, sesion.actor(), TipoEvento.DISPOSITIVO_EMPAREJADO, TipoEntidad.DISPOSITIVO, d.id, mapOf("nombre" to d.nombre, "modelo" to s.modelo)),
                )
            }
        } catch (e: Throwable) {
            // La solicitud ya no se puede aceptar: el móvil debe pedir un código nuevo.
            emparejamientos.resolver(solicitudId, EstadoEmparejamiento.Caducado, ahora)
            throw e
        }
        emparejamientos.resolver(solicitudId, EstadoEmparejamiento.Aceptado(d.id, token), ahora)
        return d
    }
}

class RechazarEmparejamiento @Inject constructor(
    private val emparejamientos: Emparejamientos,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(solicitudId: String) {
        exigirEncargado(sesion, "emparejar comanderas")
        val ahora = reloj.ahora()
        val s = emparejamientos.reclamar(solicitudId, ahora) ?: throw ErrorCuenta.NoEncontrado("esa solicitud")
        try {
            auditoria.registrar(
                nuevoEvento(ids, ahora, sesion.actor(), TipoEvento.EMPAREJAMIENTO_RECHAZADO, TipoEntidad.DISPOSITIVO, solicitudId, mapOf("nombre" to s.nombre, "modelo" to s.modelo)),
            )
        } catch (e: Throwable) {
            emparejamientos.resolver(solicitudId, EstadoEmparejamiento.Caducado, ahora)
            throw e
        }
        emparejamientos.resolver(solicitudId, EstadoEmparejamiento.Rechazado, ahora)
    }
}
