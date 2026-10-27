package es.laterraza.tpv.domain.personal

import es.laterraza.tpv.domain.carta.ErrorCampo

/** Los dos roles de la fase 3; los permisos finos llegan en la fase 4. */
enum class RolEmpleado { ENCARGADO, CAMARERO }

/** Quien trabaja en el bar. El PIN no está aquí: solo si tiene uno. */
data class Empleado(
    val id: String,
    val nombre: String,
    val rol: RolEmpleado,
    val activo: Boolean = true,
    val tienePin: Boolean = false,
)

const val NOMBRE_EMPLEADO_MAXIMO = 40

/** El nombre es obligatorio, corto y único entre los activos (spec §4.2). */
fun erroresNombreEmpleado(nombre: String, otrosActivos: List<Empleado>): List<ErrorCampo> {
    val n = nombre.trim()
    val texto = when {
        n.isEmpty() -> "Escribe el nombre"
        n.length > NOMBRE_EMPLEADO_MAXIMO -> "Como mucho 40 letras"
        otrosActivos.any { it.nombre.equals(n, ignoreCase = true) } -> "Ya hay un empleado activo con ese nombre"
        else -> return emptyList()
    }
    return listOf(ErrorCampo("nombre", texto))
}
