package es.laterraza.tpv.application.personal

import es.laterraza.tpv.domain.personal.Empleado
import kotlinx.coroutines.flow.Flow

/** Los empleados, en la tabla `employees`. Nunca se borran. */
interface EmpleadosRepository {
    /** Los activos primero; dentro, por nombre. */
    fun observar(): Flow<List<Empleado>>
    suspend fun todos(): List<Empleado>
    suspend fun empleado(id: String): Empleado?
    suspend fun insertar(e: Empleado, pinHash: String)

    /** Nombre, rol y activo; el PIN se cambia con [cambiarPin]. */
    suspend fun actualizar(e: Empleado)
    suspend fun cambiarPin(id: String, pinHash: String)
    suspend fun pinHash(id: String): String?
}

/** Hash del PIN con sal (PBKDF2). Nunca se guarda ni se registra el PIN en claro. */
interface CodificadorPin {
    fun codificar(pin: String): String
    fun comprueba(pin: String, guardado: String): Boolean
}
