package es.laterraza.tpv.application.personal

import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.domain.personal.Empleado
import kotlinx.coroutines.flow.Flow

/** Los empleados, en la tabla `employees`. Nunca se borran. */
interface EmpleadosRepository {
    /** Los activos primero; dentro, por nombre. */
    fun observar(): Flow<List<Empleado>>
    suspend fun todos(): List<Empleado>
    suspend fun empleado(id: String): Empleado?
    suspend fun insertar(e: Empleado, pinHash: String)

    /** Nombre, rol, activo y vigencia; el PIN se cambia con [cambiarPin]. */
    suspend fun actualizar(e: Empleado)
    suspend fun cambiarPin(id: String, pinHash: String)
    suspend fun pinHash(id: String): String?
}

/** Hash del PIN con sal (PBKDF2). Nunca se guarda ni se registra el PIN en claro. */
interface CodificadorPin {
    fun codificar(pin: String): String
    fun comprueba(pin: String, guardado: String): Boolean
}

/** Las comanderas emparejadas, en la tabla `devices`. Nunca se borran: se revocan. */
interface DispositivosRepository {
    /** Las activas primero; dentro, por fecha de alta. */
    fun observar(): Flow<List<Dispositivo>>
    suspend fun dispositivo(id: String): Dispositivo?
    suspend fun porTokenHash(hash: String): Dispositivo?
    suspend fun insertar(d: Dispositivo, tokenHash: String)

    /** Nombre, empleado por defecto y revocación. */
    suspend fun actualizar(d: Dispositivo)
    suspend fun tocar(id: String, ts: Long)
}
