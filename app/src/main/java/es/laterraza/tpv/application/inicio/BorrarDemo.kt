package es.laterraza.tpv.application.inicio

import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.esDemo
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.esEncargado
import javax.inject.Inject

internal const val NO_ES_DEMO = "Solo se puede borrar el bar de ejemplo."

/** Los ficheros de la base del ejemplo. */
interface BaseDemo {
    /**
     * Vuelve a comprobar en la propia base que es la del ejemplo y, solo entonces, deja la orden de borrarla y reinicia
     * la app, que la borra al arrancar. Si no es la del ejemplo lanza y no toca nada.
     */
    suspend fun borrarYReiniciar()
}

/**
 * Borra el bar de ejemplo para empezar de verdad: la caja queda sin estrenar. Es lo único de la app que elimina una
 * base, así que solo vale para la que nació con la marca de ejemplo; la de un bar de verdad no se puede borrar.
 */
class BorrarDemo @Inject constructor(
    private val ajustes: AjustesRepository,
    private val quien: QuienOpera,
    private val pin: AlmacenPin,
    private val base: BaseDemo,
) {
    suspend operator fun invoke() {
        if (!esEncargado(quien.actor().empleadoId)) throw ErrorCuenta.SinPermiso("borrar la demostración")
        if (!ajustes.esDemo()) throw ErrorCuenta.TransicionInvalida(NO_ES_DEMO)
        // Antes que la base: cortado aquí queda un ejemplo sin PIN, que se repone al arrancar. Al revés, quedaría una caja nueva con el PIN del ejemplo.
        pin.olvidar()
        base.borrarYReiniciar()
    }
}
