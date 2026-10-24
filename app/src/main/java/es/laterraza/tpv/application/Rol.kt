package es.laterraza.tpv.application

/** Una sola app con dos papeles (ADR 0002). Se elige una vez y no se cambia desde la app. */
enum class Rol { CORE, COMANDERA }

/** Una instalación que ya tiene base de datos es el Core: la tablet del bar nunca pregunta (spec §7.1). */
fun rolInicial(guardado: Rol?, hayBase: Boolean): Rol? = guardado ?: if (hayBase) Rol.CORE else null

/** Solo el Core abre la base y levanta el servidor, la cola de impresión y `ServicioCore`; una comandera no. */
fun arrancaElCore(rol: Rol?): Boolean = rol == Rol.CORE
