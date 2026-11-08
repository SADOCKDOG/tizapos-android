package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.AjustesPermisos
import es.laterraza.tpv.domain.personal.Decision
import es.laterraza.tpv.domain.personal.Permiso
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.domain.personal.decidir
import es.laterraza.tpv.domain.personal.rolDe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/**
 * La tabla de permisos (spec §5) aplicada a quien lo pide: el operador de la tablet o el camarero del móvil.
 * El rol sale del id ([rolDe]): el encargado es [ENCARGADO_ID] y todos los demás, camareros. Los interruptores
 * se leen en cada llamada, así que un cambio en Gestión vale para lo siguiente que se pida.
 */
class ExigirPermiso @Inject constructor(
    private val autorizar: AutorizarEncargado,
    private val ajustes: AjustesRepository,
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

    suspend fun decision(quien: Actor, permiso: Permiso): Decision = decidir(rolDe(quien.empleadoId), permiso, ajustes.ajustesPermisos())

    /** El id de [quien] si puede hacerlo sin PIN; null si le hace falta el del encargado (o no puede). */
    suspend fun sinPin(quien: Actor, permiso: Permiso): String? =
        quien.empleadoId.takeIf { decision(quien, permiso) == Decision.SI }

    /** Comprueba el PIN del encargado a petición de [quien], aunque esta vez no hiciera falta. */
    suspend fun conPin(quien: Actor, pin: String): String = autorizar(pin, quien)

}

/** Los interruptores de Gestión › Permisos, leídos ahora. La misma lectura que [observarAjustesPermisos]. */
suspend fun AjustesRepository.ajustesPermisos(): AjustesPermisos =
    AjustesPermisos.deGuardados(valor(Ajuste.CAMAREROS_COBRAN), valor(Ajuste.CAMAREROS_ABREN_CAJON))

/** Los interruptores de Gestión › Permisos según cambian, para la pantalla. */
fun AjustesRepository.observarAjustesPermisos(): Flow<AjustesPermisos> =
    combine(observar(Ajuste.CAMAREROS_COBRAN), observar(Ajuste.CAMAREROS_ABREN_CAJON), AjustesPermisos::deGuardados)

/** Lo que no tiene permiso para hacer, tras «No tienes permiso para…». */
private fun queEs(permiso: Permiso): String = when (permiso) {
    Permiso.INFORME_X -> "sacar el informe X"
    Permiso.CERRAR_CAJA -> "cerrar la caja"
    Permiso.REIMPRIMIR_Z -> "reimprimir un cierre"
    Permiso.ENTRAR_GESTION -> "entrar en Gestión"
    Permiso.VENTAS_POR_CAMARERO -> "ver las ventas por camarero"
    else -> "hacer esto"
}
