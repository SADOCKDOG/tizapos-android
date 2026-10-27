package es.laterraza.tpv.application.lan

/** Errores propios de la red local. El mensaje es el que ve el camarero en el móvil. */
sealed class ErrorLan(mensaje: String) : Exception(mensaje) {
    class DispositivoRevocado : ErrorLan("Este móvil se ha dado de baja: hay que emparejarlo otra vez")
    class SesionCaducada : ErrorLan("La sesión ha caducado: vuelve a meter el PIN")
    class CodigoCaducado : ErrorLan("El código ha caducado: genera otro en la caja")
}
