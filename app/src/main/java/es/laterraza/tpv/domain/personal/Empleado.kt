package es.laterraza.tpv.domain.personal

import es.laterraza.tpv.domain.carta.ErrorCampo
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Los dos roles de la fase 3; los permisos finos llegan en la fase 4. */
enum class RolEmpleado { ENCARGADO, CAMARERO }

/** La ficha genérica «Camarero», que no es una persona: no ficha ni tiene vigencia. */
const val CAMARERO_GENERICO_ID = "emp-camarero"

/**
 * Quien trabaja en el bar. El PIN no está aquí: solo si tiene uno. La vigencia se cuenta por jornada de negocio:
 * [validoHasta] es la última jornada en la que trabaja (vacío = indefinido).
 */
data class Empleado(
    val id: String,
    val nombre: String,
    val rol: RolEmpleado,
    val activo: Boolean = true,
    val tienePin: Boolean = false,
    val validoDesde: LocalDate = LocalDate.MIN,
    val validoHasta: LocalDate? = null,
)

private val DIA_MES = DateTimeFormatter.ofPattern("dd/MM")

/** Puede entrar, fichar y salir en listas en [jornada]: activo, no genérico y dentro de su vigencia. */
fun Empleado.vigenteEn(jornada: LocalDate): Boolean =
    activo && id != CAMARERO_GENERICO_ID && jornada >= validoDesde && (validoHasta == null || jornada <= validoHasta)

/** Texto de estado para Personal: «Indefinido», «Hasta el 08/11», «Vencido el 01/11», «Desde el 10/11». */
fun Empleado.estadoVigencia(jornada: LocalDate): String = when {
    jornada < validoDesde -> "Desde el ${validoDesde.format(DIA_MES)}"
    validoHasta == null -> "Indefinido"
    jornada > validoHasta -> "Vencido el ${validoHasta.format(DIA_MES)}"
    else -> "Hasta el ${validoHasta.format(DIA_MES)}"
}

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
