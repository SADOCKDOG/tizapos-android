package es.laterraza.tpv.application

/** Una sola app con dos papeles (ADR 0002). Se elige una vez y no se cambia desde la app. */
enum class Rol { CORE, COMANDERA }

/** Una instalación que ya tiene base de datos es el Core: la tablet del bar nunca pregunta (spec §7.1). */
fun rolInicial(guardado: Rol?, hayBase: Boolean): Rol? = guardado ?: if (hayBase) Rol.CORE else null

/** Solo el Core abre la base y levanta el servidor, la cola de impresión y `ServicioCore`; una comandera no. */
fun arrancaElCore(rol: Rol?): Boolean = rol == Rol.CORE

/**
 * Guarda el rol deducido la primera vez. Si el guardado falla no se tumba el arranque: el rol sigue
 * en memoria y se vuelve a deducir de la base en el siguiente. Devuelve si se ha guardado.
 */
fun guardarRolSiFalta(guardado: Rol?, rol: Rol?, guardar: (Rol) -> Unit, alFallar: (Throwable) -> Unit): Boolean {
    if (rol == null || guardado != null) return false
    return try {
        guardar(rol)
        true
    } catch (e: Throwable) {
        if (e is kotlin.coroutines.cancellation.CancellationException) throw e
        alFallar(e)
        false
    }
}
