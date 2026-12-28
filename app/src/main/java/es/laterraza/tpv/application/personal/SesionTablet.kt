package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.lan.SesionesLan
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.gestion.EstadoPin
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.esEncargado
import es.laterraza.tpv.domain.personal.rolDe
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.withLock

/** Quién hace lo que se pide. En la tablet, la sesión; en las pruebas, uno fijo. */
fun interface QuienOpera {
    fun actor(): Actor
}

/** Quien se ha identificado con su PIN. */
data class Operador(val empleadoId: String, val nombre: String, val rol: RolEmpleado)

/** Por qué terminó una sesión de la tablet: va en `datos["motivo"]` del evento de salida. */
object MotivoSalidaTablet {
    /** «Salir» del TPV: cerrar la app. */
    const val SALIDA = "salida"
    const val CAMBIO = "cambio"
    const val INACTIVIDAD = "inactividad"
    const val BAJA = "baja"

    /** Quedó fuera de su vigencia (spec §4): lo expulsa [SesionTablet.comprobar]. */
    const val VENCIDO = "vencido"
}

/**
 * Comprueba el PIN de un empleado que puede entrar ([puedeEntrarEn]: activo y, salvo el encargado, dentro de su
 * vigencia en la jornada en curso): el encargado ([SesionEncargado.ENCARGADO_ID]), con el de Gestión ›
 * Permisos ([AutorizarEncargado] cuenta sus fallos); los demás, con el de su ficha, y entran como camareros.
 * Los fallos de un camarero se cuentan por empleado en [SesionesLan], así que el bloqueo es el mismo en la
 * tablet y en el móvil. El genérico «Camarero» no entra.
 */
class ComprobarPinEmpleado @Inject constructor(
    private val empleados: EmpleadosRepository,
    private val codificador: CodificadorPin,
    private val autorizarEncargado: AutorizarEncargado,
    private val sesiones: SesionesLan,
    private val jornada: JornadaDeNegocio,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(empleadoId: String, pin: String, dispositivoId: String): Operador {
        val e = empleados.empleado(empleadoId)?.takeIf { it.puedeEntrarEn(jornada.hoy()) }
            ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        // Un solo criterio para el PIN, el rol y Gestión: esEncargado, por el id (hay un encargado). Un fallo
        // queda a nombre de quien se eligió y en su dispositivo, no de quien tenga Gestión abierta.
        if (esEncargado(e.id)) autorizarEncargado(pin, Actor(e.id, dispositivoId)) else comprobarCamarero(dispositivoId, e.id, e.nombre, pin)
        return Operador(e.id, e.nombre, rolDe(e.id))
    }

    private suspend fun comprobarCamarero(dispositivoId: String, id: String, nombre: String, pin: String) = sesiones.cerrojo.withLock {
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
            nuevoEvento(ids, ahora, Actor(id, dispositivoId), TipoEvento.EMPLEADO_PIN_FALLIDO, TipoEntidad.EMPLEADO, id, mapOf("nombre" to nombre, "bloqueos" to nuevo.bloqueos.toString())),
        )
        if (nuevo.bloqueado(ahora)) throw ErrorCuenta.PinBloqueado(nuevo.bloqueadoHasta - ahora)
        throw ErrorCuenta.PinIncorrecto()
    }
}

/**
 * Quién está en la tablet (especificación de la entrega, §3): entra con su nombre y su PIN y firma lo que
 * se hace en la caja. El encargado abre a la vez la sesión de Gestión y la mantiene mientras siga aquí: sus
 * toques la alargan y [abrirGestion] la vuelve a abrir sin PIN. Se cierra tras unos minutos sin tocar nada
 * (10 de partida), pero no mientras haya un cobro o un diálogo abierto ([retener]). Solo en
 * memoria: al reiniciar la app, o al cerrarla con «Salir», se vuelve a pedir. La entrada, la salida y el cambio de persona van al Registro.
 *
 * Las órdenes del móvil no pasan por aquí: llevan su propio camarero (`por`).
 */
@Singleton
class SesionTablet @Inject constructor(
    private val comprobar: ComprobarPinEmpleado,
    private val empleados: EmpleadosRepository,
    private val jornada: JornadaDeNegocio,
    private val sesionGestion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    @Named(ACTOR_CORE) private val base: Actor,
) : QuienOpera {

    // Un cerrojo para el operador, el último toque, las retenciones y la apertura y el cierre de Gestión:
    // tocar no resucita una sesión recién cerrada, y nunca queda un camarero con Gestión abierta.
    private val cerrojo = Any()
    private var ultimoToque = 0L
    private var retenidos = 0

    @Volatile private var duracionMs = MINUTOS_POR_DEFECTO * 60_000L

    private val _operador = MutableStateFlow<Operador?>(null)

    /** Quien está; null tras salir, tras una baja o cuando [comprobar] ve que ha caducado. */
    val operador: StateFlow<Operador?> = _operador.asStateFlow()

    /** Con el PIN de quien entra. Si había otro, su salida queda como cambio de persona. */
    suspend fun entrar(empleadoId: String, pin: String): Operador {
        val op = comprobar(empleadoId, pin, base.dispositivoId)
        val anterior = synchronized(cerrojo) {
            val previo = _operador.value?.let { it to vigente() }
            ultimoToque = reloj.ahora()
            // Un diálogo que no se soltó no deja sin caducar la sesión de quien entra.
            retenidos = 0
            _operador.value = op
            if (esEncargado(op.empleadoId)) sesionGestion.abrir() else sesionGestion.cerrar()
            previo
        }
        anterior?.let { (quien, seguia) -> anotarSalida(quien, if (seguia) MotivoSalidaTablet.CAMBIO else MotivoSalidaTablet.INACTIVIDAD) }
        anotar(TipoEvento.TABLET_ENTRADA, op, emptyMap())
        return op
    }

    /**
     * Cierra la sesión de la tablet y la de Gestión, con su [motivo] en el Registro: [MotivoSalidaTablet.CAMBIO]
     * («Cambiar de persona») o [MotivoSalidaTablet.SALIDA] (cerrar la app).
     */
    suspend fun salir(motivo: String) {
        val op = synchronized(cerrojo) {
            retenidos = 0
            sesionGestion.cerrar()
            _operador.value.also { _operador.value = null }
        }
        op?.let { anotarSalida(it, motivo) }
    }

    /** Un empleado dado de baja pierde la sesión si es quien está en la tablet. */
    suspend fun expulsar(empleadoId: String) {
        val op = synchronized(cerrojo) {
            _operador.value?.takeIf { it.empleadoId == empleadoId }?.also {
                retenidos = 0
                if (esEncargado(it.empleadoId)) sesionGestion.cerrar()
                _operador.value = null
            }
        } ?: return
        anotarSalida(op, MotivoSalidaTablet.BAJA)
    }

    /**
     * Cuenta desde el último toque; con el encargado, alarga también Gestión. Si ya ha pasado el tiempo, el toque
     * no la alarga aunque esté retenida: la cierra (spec §3, cuenta desde el último toque) y devuelve false, y
     * quien toca no opera con la sesión del anterior. La retención solo evita que se cierre sola mientras dura.
     */
    fun tocar(): Boolean = synchronized(cerrojo) {
        val op = _operador.value ?: return true
        if (!enTiempo()) {
            retenidos = 0
            return false
        }
        ultimoToque = reloj.ahora()
        if (esEncargado(op.empleadoId)) sesionGestion.tocar()
        true
    }

    /**
     * Con el encargado identificado y la sesión vigente, abre (o reabre) Gestión sin pedir el PIN (spec §3) y
     * devuelve true; si no, false y Gestión queda como estaba. No cuenta como un toque: Gestión lo llama sola cada
     * vez que vence, y si contara, la sesión del encargado no caducaría nunca con Gestión abierta.
     */
    fun abrirGestion(): Boolean = synchronized(cerrojo) {
        _operador.value?.takeIf { enTiempo() && esEncargado(it.empleadoId) } ?: return false
        sesionGestion.abrir()
        true
    }

    /** Un cobro o un diálogo abierto: no caduca mientras haya alguno sin [soltar]. */
    fun retener() {
        synchronized(cerrojo) { retenidos++ }
    }

    fun soltar() {
        synchronized(cerrojo) { if (retenidos > 0) retenidos-- }
    }

    /** Los minutos sin uso que aguanta la sesión, también la que ya está abierta. */
    fun fijarMinutos(minutos: Int) {
        require(minutos in SesionEncargado.MINUTOS_POSIBLES) { "Minutos de cierre no válidos: $minutos" }
        duracionMs = minutos * 60_000L
    }

    /**
     * Si ha caducado, la cierra (también Gestión), lo anota y emite null en [operador]. Si sigue en tiempo pero quien
     * está ha quedado fuera de su vigencia (o ya no está activo), la cierra igual con [MotivoSalidaTablet.VENCIDO].
     */
    suspend fun comprobar() {
        val caducado = synchronized(cerrojo) {
            _operador.value?.takeIf { !vigente() }?.also {
                sesionGestion.cerrar()
                _operador.value = null
            }
        }
        if (caducado != null) {
            anotarSalida(caducado, MotivoSalidaTablet.INACTIVIDAD)
            return
        }
        val op = _operador.value ?: return
        if (empleados.empleado(op.empleadoId)?.puedeEntrarEn(jornada.hoy()) == true) return
        // Solo si sigue siendo el mismo: mientras se leía la ficha pudo entrar otro.
        val vencido = synchronized(cerrojo) {
            _operador.value?.takeIf { it == op }?.also {
                retenidos = 0
                sesionGestion.cerrar()
                _operador.value = null
            }
        } ?: return
        anotarSalida(vencido, MotivoSalidaTablet.VENCIDO)
    }

    /** Quien está, con el dispositivo de la tablet. Sin sesión (o caducada) no se opera. */
    override fun actor(): Actor = synchronized(cerrojo) {
        val op = _operador.value?.takeIf { vigente() } ?: throw ErrorCuenta.SinPermiso("operar")
        base.copy(empleadoId = op.empleadoId)
    }

    /** Con el cerrojo tomado. Retenida, no caduca sola; ver [tocar]. */
    private fun vigente(): Boolean = _operador.value != null && (retenidos > 0 || enTiempo())

    /** Con el cerrojo tomado: no han pasado los minutos desde el último toque. */
    private fun enTiempo(): Boolean = reloj.ahora() - ultimoToque < duracionMs

    private suspend fun anotarSalida(op: Operador, motivo: String) = anotar(TipoEvento.TABLET_SALIDA, op, mapOf("motivo" to motivo))

    private suspend fun anotar(tipo: String, op: Operador, datos: Map<String, String>) {
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), base.copy(empleadoId = op.empleadoId), tipo, TipoEntidad.EMPLEADO, op.empleadoId,
                mapOf("nombre" to op.nombre) + datos),
        )
    }

    companion object {
        /** El `Actor` base de la tablet: solo da el dispositivo `"core"`. */
        const val ACTOR_CORE = "core"
        const val MINUTOS_POR_DEFECTO = 10

        /** El ajuste guardado como minutos; sin valor o con uno fuera de la lista, los de partida. */
        fun minutosDe(valor: String?): Int =
            valor?.toIntOrNull()?.takeIf { it in SesionEncargado.MINUTOS_POSIBLES } ?: MINUTOS_POR_DEFECTO
    }
}
