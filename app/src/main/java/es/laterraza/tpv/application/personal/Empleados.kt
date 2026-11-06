package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.gestion.validarNuevo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.erroresNombreEmpleado
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val QUE = "cambiar el personal"

/** El genérico «Camarero» firma lo que se hace en la tablet sin PIN: no es una persona. */
private fun Empleado.visible() = id != SesionEncargado.CAMARERO_ID

private val ORDEN = compareByDescending<Empleado> { it.activo }.thenBy { it.nombre.lowercase() }

/** Lo que se pone en el papel o en la pantalla en lugar del nombre de quien ya no tiene ficha. */
const val SIN_FICHA = "Sin ficha"

/**
 * El nombre de un empleado a partir de su id, para el papel y para Gestión: el de su ficha en [fichas], aunque esté
 * de baja. Sin ficha, «Encargado» o «Camarero» para los dos de partida y [SIN_FICHA] para cualquier otro.
 */
fun nombresParaPapel(fichas: List<Empleado>): (String) -> String {
    val nombres = fichas.associate { it.id to it.nombre }
    return { id ->
        nombres[id] ?: when (id) {
            SesionEncargado.ENCARGADO_ID -> "Encargado"
            SesionEncargado.CAMARERO_ID -> "Camarero"
            else -> SIN_FICHA
        }
    }
}

class ConsultarEmpleados @Inject constructor(private val empleados: EmpleadosRepository) {
    operator fun invoke(): Flow<List<Empleado>> = empleados.observar().map { l -> l.filter { it.visible() }.sortedWith(ORDEN) }

    /** Los que pueden entrar en una comandera. */
    suspend fun activos(): List<Empleado> = empleados.todos().filter { it.visible() && it.activo }.sortedWith(ORDEN)
}

/** Alta de un camarero con su PIN. Devuelve el id. */
class AltaEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val codificador: CodificadorPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(nombre: String, pin: String, repetido: String): String = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val errores = erroresNombreEmpleado(nombre, empleados.todos().filter { it.visible() && it.activo })
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        validarNuevo(pin, repetido)
        val nuevo = Empleado(ids.nuevo(), nombre.trim(), RolEmpleado.CAMARERO, activo = true, tienePin = true)
        empleados.insertar(nuevo, codificador.codificar(pin))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_CREADO, TipoEntidad.EMPLEADO, nuevo.id, mapOf("nombre" to nuevo.nombre)))
        nuevo.id
    }
}

class CambiarPinEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val codificador: CodificadorPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, pin: String, repetido: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        if (id == SesionEncargado.ENCARGADO_ID) throw ErrorCuenta.TransicionInvalida("El PIN del encargado se cambia en Permisos")
        val e = empleados.empleado(id)?.takeIf { it.visible() } ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        validarNuevo(pin, repetido)
        empleados.cambiarPin(id, codificador.codificar(pin))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_PIN_CAMBIADO, TipoEntidad.EMPLEADO, id, mapOf("nombre" to e.nombre)))
    }
}

/**
 * Nunca se borra: lo que hizo sigue firmado con su id. Sus sesiones del móvil caen en la siguiente
 * petición; la de la tablet, en el momento.
 */
class BajaEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val sesion: SesionEncargado,
    private val tablet: SesionTablet,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String) {
        tx.ejecutar {
            exigirEncargado(sesion, QUE)
            if (id == SesionEncargado.ENCARGADO_ID) throw ErrorCuenta.TransicionInvalida("El encargado no se puede dar de baja")
            val e = empleados.empleado(id)?.takeIf { it.visible() } ?: throw ErrorCuenta.NoEncontrado("ese empleado")
            if (!e.activo) return@ejecutar
            empleados.actualizar(e.copy(activo = false))
            auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_BAJA, TipoEntidad.EMPLEADO, id, mapOf("nombre" to e.nombre)))
        }
        // Tras la transacción: si no llega a guardarse la baja, sigue dentro.
        tablet.expulsar(id)
    }
}

class RecuperarEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val e = empleados.empleado(id)?.takeIf { it.visible() } ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        if (e.activo) return@ejecutar
        if (empleados.todos().any { it.activo && it.visible() && it.nombre.equals(e.nombre, ignoreCase = true) }) {
            throw ErrorCuenta.TransicionInvalida("Ya hay un empleado activo llamado ${e.nombre}")
        }
        empleados.actualizar(e.copy(activo = true))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_RECUPERADO, TipoEntidad.EMPLEADO, id, mapOf("nombre" to e.nombre)))
    }
}

/** Lo que usa Gestión › Personal. */
class CasosPersonal @Inject constructor(
    val consultar: ConsultarEmpleados,
    val alta: AltaEmpleado,
    val cambiarPin: CambiarPinEmpleado,
    val baja: BajaEmpleado,
    val recuperar: RecuperarEmpleado,
)
