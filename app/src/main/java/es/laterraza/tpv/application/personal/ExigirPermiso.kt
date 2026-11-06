package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.AjustesPermisos
import es.laterraza.tpv.domain.personal.Decision
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.decidir
import javax.inject.Inject

/**
 * La tabla de permisos (spec §5) aplicada a quien lo pide: el operador de la tablet o el camarero del móvil.
 * El rol sale de su ficha en Personal; quien no está en ella cuenta como camarero. Los interruptores se leen
 * en cada llamada, así que un cambio en Gestión vale para lo siguiente que se pida.
 */
class ExigirPermiso @Inject constructor(
    private val autorizar: AutorizarEncargado,
    private val ajustes: AjustesRepository,
    private val empleados: EmpleadosRepository,
) {
    /**
     * Devuelve quién autoriza: el propio operador si es encargado o tiene permiso; el encargado si hizo falta
     * su PIN. Lanza [ErrorCuenta.PinNecesario] si hace falta PIN y no llega, y [ErrorCuenta.SinPermiso] si es
     * «No» (sin mirar el PIN: no se gasta un intento). Un PIN malo cuenta como fallo a nombre de [quien].
     */
    suspend operator fun invoke(quien: Actor, permiso: Permiso, pin: String?): String = when (decision(quien, permiso)) {
        Decision.SI -> quien.empleadoId
        Decision.CON_PIN -> autorizar(pin?.takeIf { it.isNotEmpty() } ?: throw ErrorCuenta.PinNecesario(), quien)
        Decision.NO -> throw ErrorCuenta.SinPermiso(queEs(permiso))
    }

    suspend fun decision(quien: Actor, permiso: Permiso): Decision = decidir(rolDe(quien), permiso, ajustes())

    /** El id de [quien] si puede hacerlo sin PIN; null si le hace falta el del encargado (o no puede). */
    suspend fun sinPin(quien: Actor, permiso: Permiso): String? =
        quien.empleadoId.takeIf { decision(quien, permiso) == Decision.SI }

    /** Comprueba el PIN del encargado a petición de [quien], aunque esta vez no hiciera falta. */
    suspend fun conPin(quien: Actor, pin: String): String = autorizar(pin, quien)

    private suspend fun rolDe(quien: Actor): RolEmpleado =
        if (quien.empleadoId == SesionEncargado.ENCARGADO_ID) RolEmpleado.ENCARGADO
        else empleados.empleado(quien.empleadoId)?.rol ?: RolEmpleado.CAMARERO

    private suspend fun ajustes() = AjustesPermisos(
        camarerosCobran = ajustes.valor(Ajuste.CAMAREROS_COBRAN) != NO,
        camarerosAbrenCajon = ajustes.valor(Ajuste.CAMAREROS_ABREN_CAJON) != NO,
    )

    private companion object {
        /** Los interruptores se guardan como "1" o "0"; sin valor, encendidos. */
        const val NO = "0"
    }
}

/** Lo que no tiene permiso para hacer, tras «No tienes permiso para…». */
private fun queEs(permiso: Permiso): String = when (permiso) {
    Permiso.INFORME_X -> "sacar el informe X"
    Permiso.CERRAR_CAJA -> "cerrar la caja"
    Permiso.REIMPRIMIR_Z -> "reimprimir un cierre"
    Permiso.ENTRAR_GESTION -> "entrar en Gestión"
    Permiso.VENTAS_POR_CAMARERO -> "ver las ventas por camarero"
    else -> "hacer esto"
}
