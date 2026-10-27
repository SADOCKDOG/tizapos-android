package es.laterraza.tpv.data.lan.cliente

/** Lo que puede salir mal hablando con el Core. El mensaje es el que ve el camarero. */
enum class TipoErrorComandera { SIN_CONEXION, CAJA_DISTINTA, REVOCADO, SESION, RECHAZO }

class ErrorComandera(val tipo: TipoErrorComandera, mensaje: String) : Exception(mensaje)
