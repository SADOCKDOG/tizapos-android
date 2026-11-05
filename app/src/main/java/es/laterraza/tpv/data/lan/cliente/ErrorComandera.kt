package es.laterraza.tpv.data.lan.cliente

/** Lo que puede salir mal hablando con el Core. El mensaje es el que ve el camarero. */
enum class TipoErrorComandera {
    SIN_CONEXION, CAJA_DISTINTA, REVOCADO, SESION, RECHAZO, MESA_OCUPADA, CUENTA_CERRADA, NO_DISPONIBLE,
    CUENTA_CAMBIADA, PIN, PIN_NECESARIO, BLOQUEADO, PIN_SIN_CREAR, SIN_PERMISO, NO_ENCONTRADO,
    OCUPADA,
}

/** [ref]: cuenta abierta (`MESA_OCUPADA`) o línea rechazada (`NO_DISPONIBLE`). [esperaMs]: solo con `BLOQUEADO`. */
class ErrorComandera(val tipo: TipoErrorComandera, mensaje: String, val ref: String? = null, val esperaMs: Long? = null) : Exception(mensaje)
