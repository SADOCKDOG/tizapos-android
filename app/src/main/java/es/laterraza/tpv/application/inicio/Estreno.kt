package es.laterraza.tpv.application.inicio

import es.laterraza.tpv.application.AlmacenPin
import javax.inject.Inject

/**
 * La base no tiene nada de un bar: ni carta, ni sala, ni ventas, ni un solo apunte en el Registro. Los datos del bar, los
 * empleados, el inventario o una copia restaurada siempre dejan uno, así que con cualquiera de ellos ya no está vacía.
 */
fun interface CajaSinDatos {
    suspend operator fun invoke(): Boolean
}

/**
 * La caja está sin estrenar: sin PIN del encargado y sin ningún dato. Se calcula cada vez, no se guarda: si se cierra
 * la app a medias, vuelve a preguntar cómo empezar. Un PIN olvidado en una caja en uso no la hace nueva.
 */
class SinEstrenar @Inject constructor(private val pin: AlmacenPin, private val sinDatos: CajaSinDatos) {
    suspend operator fun invoke(): Boolean = !pin.hayPin() && sinDatos()
}
