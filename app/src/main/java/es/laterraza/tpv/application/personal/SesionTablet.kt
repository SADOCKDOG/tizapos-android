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
    const val SALIDA = "salida"
    const val CAMBIO = "cambio"
    const val INACTIVIDAD = "inactividad"
    const val BAJA = "baja"
}

/**
 * Comprueba el PIN de un empleado activo: el encargado, con el de Gestión › Permisos ([AutorizarEncargado]
 * cuenta sus fallos); los camareros, con el de su ficha. Los fallos de un camarero se cuentan por empleado
 * en [SesionesLan], así que el bloqueo es el mismo en la tablet y en el móvil. El genérico «Camarero» no entra.
 */
class ComprobarPinEmpleado @Inject constructor(
    private val empleados: EmpleadosRepository,
    private val codificador: CodificadorPin,
    private val autorizarEncargado: AutorizarEncargado,
    private val sesiones: SesionesLan,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(empleadoId: String, pin: String, dispositivoId: String): Operador {
        val e = empleados.empleado(empleadoId)?.takeIf { it.activo && it.id != SesionEncargado.CAMARERO_ID }
            ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        if (e.id == SesionEncargado.ENCARGADO_ID) {
            autorizarEncargado(pin)
        } else {
            comprobarCamarero(dispositivoId, e.id, e.nombre, pin)
        }
        return Operador(e.id, e.nombre, e.rol)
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
 * se hace en la caja. El encargado abre a la vez la sesión de Gestión. Se cierra tras unos minutos sin
 * tocar nada (10 de partida), pero no mientras haya un cobro o un diálogo abierto ([retener]). Solo en
 * memoria: al reiniciar la app se vuelve a pedir. La entrada, la salida y el cambio de persona van al Registro.
 *
 * Las órdenes del móvil no pasan por aquí: llevan su propio camarero (`por`).
 */
@Singleton
class SesionTablet @Inject constructor(
    private val comprobar: ComprobarPinEmpleado,
    private val sesionGestion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    @Named(ACTOR_CORE) private val base: Actor,
) : QuienOpera {

    // Un cerrojo para el operador, el último toque y las retenciones: tocar no resucita una sesión recién cerrada.
    private val cerrojo = Any()
    private var ultimoToque = 0L
    private var retenidos = 0

    /** PROVISIONAL hasta la tarea 4: la entrada automática del encargado no caduca. */
    private var sinCaducidad = false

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
            sinCaducidad = false
            _operador.value = op
            previo
        }
        if (op.rol == RolEmpleado.ENCARGADO) sesionGestion.abrir() else sesionGestion.cerrar()
        anterior?.let { (quien, seguia) -> anotarSalida(quien, if (seguia) MotivoSalidaTablet.CAMBIO else MotivoSalidaTablet.INACTIVIDAD) }
        anotar(TipoEvento.TABLET_ENTRADA, op, emptyMap())
        return op
    }

    /** «Cambiar de persona»: cierra la sesión de la tablet y la de Gestión. */
    suspend fun salir() {
        val op = synchronized(cerrojo) {
            sinCaducidad = false
            _operador.value.also { _operador.value = null }
        }
        sesionGestion.cerrar()
        op?.let { anotarSalida(it, MotivoSalidaTablet.SALIDA) }
    }

    /** Un empleado dado de baja pierde la sesión si es quien está en la tablet. */
    suspend fun expulsar(empleadoId: String) {
        val op = synchronized(cerrojo) {
            _operador.value?.takeIf { it.empleadoId == empleadoId }?.also { _operador.value = null }
        } ?: return
        anotarSalida(op, MotivoSalidaTablet.BAJA)
    }

    /** Cuenta desde el último toque. Una sesión ya caducada no se alarga. */
    fun tocar() {
        synchronized(cerrojo) { if (vigente()) ultimoToque = reloj.ahora() }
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

    /** Si ha caducado, la cierra (también Gestión), lo anota y emite null en [operador]. */
    suspend fun comprobar() {
        val caducado = synchronized(cerrojo) {
            _operador.value?.takeIf { !vigente() }?.also { _operador.value = null }
        } ?: return
        sesionGestion.cerrar()
        anotarSalida(caducado, MotivoSalidaTablet.INACTIVIDAD)
    }

    /** Quien está, con el dispositivo de la tablet. Sin sesión (o caducada) no se opera. */
    override fun actor(): Actor = synchronized(cerrojo) {
        val op = _operador.value?.takeIf { vigente() } ?: throw ErrorCuenta.SinPermiso("operar")
        base.copy(empleadoId = op.empleadoId)
    }

    /**
     * PROVISIONAL hasta la tarea 4 («¿Quién eres?»): la tablet entra sola como encargado al arrancar, sin
     * PIN, sin abrir Gestión, sin caducar y sin anotarlo, para que todo siga firmando como hoy. Se llama
     * solo desde `MainActivity.ArranqueCore`; al quitarlo, borrar esta función, [sinCaducidad] y esa llamada.
     */
    fun entrarComoEncargadoAlArrancar() {
        synchronized(cerrojo) {
            if (_operador.value != null) return
            ultimoToque = reloj.ahora()
            sinCaducidad = true
            _operador.value = Operador(SesionEncargado.ENCARGADO_ID, "Encargado", RolEmpleado.ENCARGADO)
        }
    }

    /** Con el cerrojo tomado. */
    private fun vigente(): Boolean =
        _operador.value != null && (sinCaducidad || retenidos > 0 || reloj.ahora() - ultimoToque < duracionMs)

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
