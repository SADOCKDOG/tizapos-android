package es.laterraza.tpv.data.lan.cliente

/** Lo que puede salir mal hablando con el Core. El mensaje es el que ve el camarero. */
enum class TipoErrorComandera { SIN_CONEXION, CAJA_DISTINTA, REVOCADO, SESION, RECHAZO, MESA_OCUPADA, CUENTA_CERRADA, NO_DISPONIBLE }

/** [ref] es el id de la cuenta abierta (`MESA_OCUPADA`) o de la línea rechazada (`NO_DISPONIBLE`). */
class ErrorComandera(val tipo: TipoErrorComandera, mensaje: String, val ref: String? = null) : Exception(mensaje)
